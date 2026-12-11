package org.rsreu.map.desktop;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener.ChangeEvent;
import com.badlogic.gdx.utils.ScreenUtils;
import org.rsreu.map.application.usecase.FindRoomsUseCase;
import org.rsreu.map.content.InMemoryCampusRepository;
import org.rsreu.map.controller.MapController;
import org.rsreu.map.domain.campus.*;
import org.rsreu.map.domain.model.*;
import org.rsreu.map.schedule.*;
import org.rsreu.map.ui.SchedulePanel;
import org.rsreu.map.ui.UiTheme;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/** Асинхронные гонки, сохранение режима группы и переход к аудиториям через настоящие виджеты. */
public final class GroupSchedulePanelTest {
    public static void main(String[] args) {
        var failure = new AtomicReference<Throwable>();
        var config = new Lwjgl3ApplicationConfiguration();
        config.setWindowedMode(640, 720);
        config.setInitialVisible(false);
        new Lwjgl3Application(new ApplicationAdapter() {
            @Override public void create() {
                try { checkPanel(); System.out.println("GroupSchedulePanelTest: all checks passed"); }
                catch (Throwable error) { failure.set(error); }
                finally { Gdx.app.exit(); }
            }
        }, config);
        if (failure.get() != null) throw new AssertionError(failure.get());
    }

    private static void checkPanel() {
        var theme = new UiTheme();
        var stage = new Stage();
        try {
            Space room = new Space(new RoomId("main_room_210"), "а.210", new FloorId("2"), SpaceType.ROOM,
                "main_room_210_hitbox", null, null, null, null, List.of(), Map.of(), true);
            BuildingId building = new BuildingId("main");
            var campus = new Campus(List.of(new Building(building, "Главный", List.of(new Floor(new FloorId("2"), building, 2, 0, List.of(room))))));
            var repository = new InMemoryCampusRepository(campus);
            var controller = new MapController(new FindRoomsUseCase(repository), repository);
            var focus = new ArrayList<String>();
            controller.setMapActions(new MapController.MapActions() {
                public void focusRoom(String hitbox) { focus.add(hitbox); }
                public void focusCategory(List<String> hitboxes) { }
                public void clearFocus() { }
            });
            var source = new FakeSource();
            var panel = new SchedulePanel(theme, source);
            var resolver = new ScheduleRoomResolver();
            panel.setRoomSelectionHandler(reference -> {
                var match = resolver.find(controller.campus(), reference);
                match.ifPresent(controller::selectObject);
                return match.isPresent();
            });
            controller.addStateListener(state -> panel.showForRoom(controller.findSpaceById(state.selectedRoomId()).orElse(null)));
            Table root = new Table();
            root.setFillParent(true);
            root.add().grow();
            var panelCell = root.add(panel.getActor()).width(356).growY();
            stage.addActor(root);
            Group view = (Group) panel.getActor();
            TextButton groupTab = view.findActor("schedule-mode-group");
            groupTab.fire(new ChangeEvent());
            TextField field = view.findActor("schedule-group-number");
            TextButton load = view.findActor("schedule-load-group");
            field.setText("645");
            load.fire(new ChangeEvent());
            field.setText("546");
            load.fire(new ChangeEvent());
            source.groups.get(0).accept(result("Старый ответ"));
            check(view.findActor("lesson-row") == null, "stale group response cannot replace newer request");
            source.groups.get(1).accept(result("Программирование"));
            draw(stage);
            check(groupTab.isChecked() && text(view, "Группа 546 · текущая неделя"), "group result matches the requested number");
            TextButton main = view.findActor("schedule-room:C:210");
            Group mainCard = main.getParent().getParent();
            click(mainCard, stage);
            check(controller.selectedSpaces().equals(List.of(room)) && focus.equals(List.of(room.modelNodeName())),
                "clicking the lesson selects and focuses its known main-campus room");
            check(groupTab.isChecked() && view.findActor("lesson-row") != null && source.rooms.isEmpty(),
                "room selection leaves group schedule open without a classroom refetch");
            int calls = focus.size();
            click(view.findActor("schedule-room:L:210"), stage);
            check(textStarting(view, "Этой аудитории ещё нет на карте :(") && textContains(view, "Лабораторный корпус"),
                "lab-campus lesson shows the unavailable-room message");
            check(focus.size() == calls && controller.selectedSpaces().equals(List.of(room)), "foreign room does not select same-number main room");
            click(view.findActor("schedule-room:B:103"), stage);
            check(textContains(view, "Бизнес-инкубатор") && focus.size() == calls, "business-incubator lesson reports the missing campus");
            click(view.findActor("schedule-room:C:999"), stage);
            check(textContains(view, "999 · Главный корпус") && focus.size() == calls, "unknown main-campus room is handled too");

            for (int width : new int[]{356, 280}) {
                panelCell.width(width);
                root.invalidateHierarchy();
                draw(stage);
                draw(stage);
                checkBounds(view, view);
                var pixmap = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
                try { PixmapIO.writePNG(Gdx.files.local("target/group-schedule-" + width + ".png"), pixmap, -1, true); }
                finally { pixmap.dispose(); }
            }
            TextButton classroomTab = view.findActor("schedule-mode-classroom");
            classroomTab.fire(new ChangeEvent());
            check(source.rooms.size() == 1, "classroom tab fetches the last selected room");
            groupTab.fire(new ChangeEvent());
            source.rooms.get(0).accept(result("Поздний ответ аудитории"));
            check(groupTab.isChecked() && !text(view, "Поздний ответ аудитории"), "stale classroom response cannot overwrite group view");
            check(source.groups.size() == 2, "returning to group tab reuses the loaded schedule");
            field.setText("");
            load.fire(new ChangeEvent());
            check(text(view, "Выберите группу из списка") && source.groups.size() == 2, "empty group input has a local validation message");
        } finally { stage.dispose(); theme.dispose(); }
    }

    private static ScheduleResult result(String subject) {
        return ScheduleResult.ok(List.of(
            lesson(subject, "Лаб.", new ScheduleRoom("210", "C")),
            lesson("Высшая математика", "Лек.", new ScheduleRoom("210", "L")),
            lesson("Экономика", "Упр.", new ScheduleRoom("103", "B")),
            lesson("Физика", "Лаб.", new ScheduleRoom("999", "C")),
            lesson("Самостоятельная работа", "", null)), "https://rasp.rsreu.ru/schedule-frame/group?group=1");
    }

    private static ScheduleLesson lesson(String subject, String type, ScheduleRoom room) {
        return new ScheduleLesson("9 декабря", "Среда", "08:10–09:45", type, subject, "п.г. 1 · доц. Иванов И.И.",
            room == null ? List.of() : List.of(room));
    }

    private static void click(Actor actor, Stage stage) {
        Vector2 point = actor.localToStageCoordinates(new Vector2(actor.getWidth() / 2, actor.getHeight() / 2));
        for (InputEvent.Type type : new InputEvent.Type[]{InputEvent.Type.touchDown, InputEvent.Type.touchUp}) {
            InputEvent event = new InputEvent();
            event.setType(type); event.setStage(stage); event.setStageX(point.x); event.setStageY(point.y);
            event.setButton(Input.Buttons.LEFT); event.setPointer(0);
            actor.fire(event);
        }
    }

    private static void draw(Stage stage) {
        Gdx.gl.glClearColor(0.09f, 0.1f, 0.14f, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        stage.act(0.016f);
        stage.draw();
    }

    private static boolean text(Group group, String text) { return labels(group).stream().anyMatch(label -> label.getText().toString().equals(text)); }
    private static boolean textStarting(Group group, String text) { return labels(group).stream().anyMatch(label -> label.getText().toString().startsWith(text)); }
    private static boolean textContains(Group group, String text) { return labels(group).stream().anyMatch(label -> label.getText().toString().contains(text)); }
    private static List<Label> labels(Group group) {
        List<Label> result = new ArrayList<>();
        for (Actor actor : group.getChildren()) {
            if (actor instanceof Label label) result.add(label);
            if (actor instanceof Group nested) result.addAll(labels(nested));
        }
        return result;
    }

    private static void checkBounds(Group group, Group panel) {
        for (Actor actor : group.getChildren()) {
            if (actor instanceof TextButton || actor instanceof TextField) {
                float x = actor.localToAscendantCoordinates(panel, new Vector2()).x;
                check(x >= 0 && x + actor.getWidth() <= panel.getWidth() + 1, "group control stays within minimum dock width");
            }
            if (actor instanceof Group nested) checkBounds(nested, panel);
        }
    }

    private static final class FakeSource implements ScheduleSource {
        final List<Consumer<ScheduleResult>> groups = new ArrayList<>(), rooms = new ArrayList<>();
        public void fetchAsync(String building, String room, Consumer<ScheduleResult> callback) { rooms.add(callback); }
        public void fetchGroupAsync(String group, Consumer<ScheduleResult> callback) { groups.add(callback); }
        public void fetchDirectoryAsync(ScheduleDirectory directory, Consumer<ScheduleDirectoryResult> callback) {
            callback.accept(ScheduleDirectoryResult.ok(List.of(new ScheduleOption(1, "645"), new ScheduleOption(2, "546"))));
        }
        public void fetchSelectionAsync(ScheduleDirectory directory, ScheduleOption option, Consumer<ScheduleResult> callback) { groups.add(callback); }
        public String browserUrl(String building) { return "https://rasp.rsreu.ru/schedule-frame/classroom?building=" + building; }
        public String groupBrowserUrl() { return "https://rasp.rsreu.ru/schedule-frame/group"; }
        public String lecturerBrowserUrl() { return "https://rasp.rsreu.ru/schedule-frame/lecturer"; }
    }

    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}

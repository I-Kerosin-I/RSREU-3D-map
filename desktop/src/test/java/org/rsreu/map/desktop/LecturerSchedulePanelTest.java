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
import org.rsreu.map.schedule.*;
import org.rsreu.map.ui.SchedulePanel;
import org.rsreu.map.ui.UiTheme;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Ввод в поисковом списке, захват ввода всплывающим списком и запросы преподавателей / групп по идентификаторам.
 */
public final class LecturerSchedulePanelTest {
    public static void main(String[] args) {
        var failure = new AtomicReference<Throwable>();
        var config = new Lwjgl3ApplicationConfiguration();
        config.setWindowedMode(640, 720);
        config.setInitialVisible(false);
        new Lwjgl3Application(new ApplicationAdapter() {
            @Override public void create() {
                try { checkPanel(); System.out.println("LecturerSchedulePanelTest: all checks passed"); }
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
            var source = new FakeSource();
            var panel = new SchedulePanel(theme, source);
            var root = new Table();
            root.setFillParent(true);
            root.add().grow();
            var panelCell = root.add(panel.getActor()).width(356).growY();
            stage.addActor(root);
            Group view = (Group) panel.getActor();
            TextButton lecturerTab = view.findActor("schedule-mode-lecturer");
            lecturerTab.fire(new ChangeEvent());
            draw(stage);
            TextField lecturer = view.findActor("schedule-lecturer-name");
            stage.setKeyboardFocus(lecturer);
            check(popup(stage, lecturer) != null, "focusing field opens dropdown before directory finishes");
            ScheduleOption efimov = new ScheduleOption(1294, "Ефимов Алексей Игоревич");
            ScheduleOption other = new ScheduleOption(2000, "Ефимов Андрей Петрович");
            source.directories.get(ScheduleDirectory.LECTURER).get(0).accept(ScheduleDirectoryResult.ok(List.of(
                efimov, other, new ScheduleOption(3, "Петров Пётр Иванович"))));
            lecturer.setText("ЕФИ");
            draw(stage);
            check(options(stage, lecturer).getItems().size == 2, "typing filters lecturer list without case sensitivity");
            lecturer.setText("алекс иг");
            check(options(stage, lecturer).getItems().size == 1, "separate partial name words narrow the results");
            lecturer.setText("Неизвестный");
            Label empty = stage.getRoot().findActor(lecturer.getName() + "-status");
            check(empty != null && empty.getText().toString().equals("Ничего не найдено"), "no-match search displays empty results");
            lecturer.setText("ефи");
            key(lecturer, Input.Keys.DOWN);
            key(lecturer, Input.Keys.ENTER);
            check(source.requests.size() == 1 && source.requests.get(0).option.id() == other.id(), "keyboard chooses highlighted lecturer ID");
            check(popup(stage, lecturer) == null, "Enter closes dropdown after selection");
            source.requests.get(0).callback.accept(result());
            var navigated = new ArrayList<ScheduleRoom>();
            panel.setRoomSelectionHandler(room -> { navigated.add(room); return room.building().equals("C"); });
            draw(stage);
            click(view.findActor("schedule-room:C:210"), stage);
            check(navigated.equals(List.of(new ScheduleRoom("210", "C"))) && lecturerTab.isChecked(), "lecturer lesson navigates without leaving tab");
            click(view.findActor("schedule-room:L:210"), stage);
            Label status = view.findActor("schedule-status");
            check(status.getText().toString().contains("Этой аудитории ещё нет на карте"), "unsupported lecturer classroom displays missing-room message");

            lecturer.setText("ефи");
            stage.setKeyboardFocus(lecturer);
            draw(stage);
            var list = options(stage, lecturer);
            Vector2 point = list.localToStageCoordinates(new Vector2(16, list.getHeight() - list.getItemHeight() / 2));
            stage.touchDown(Math.round(point.x), Math.round(stage.getHeight() - point.y), 0, Input.Buttons.LEFT);
            stage.touchUp(Math.round(point.x), Math.round(stage.getHeight() - point.y), 0, Input.Buttons.LEFT);
            check(source.requests.size() == 2 && source.requests.get(1).option.id() == efimov.id(), "mouse selects the clicked directory entry even if already highlighted");
            source.requests.get(1).callback.accept(result());
            check(popup(stage, lecturer) == null, "mouse selection closes popup without reopening on focus restore");
            key(lecturer, Input.Keys.DOWN);
            check(options(stage, lecturer).getItems().size == 1, "reopened list matches the selected full name in the field");
            key(lecturer, Input.Keys.ESCAPE);

            lecturer.setText("ефи");
            stage.setKeyboardFocus(lecturer);
            draw(stage);
            key(lecturer, Input.Keys.ESCAPE);
            check(popup(stage, lecturer) == null, "Escape closes just the directory popup");
            key(lecturer, Input.Keys.DOWN);
            draw(stage);
            stage.touchDown(20, 200, 0, Input.Buttons.LEFT);
            stage.touchUp(20, 200, 0, Input.Buttons.LEFT);
            check(popup(stage, lecturer) == null, "outside click closes dropdown");

            TextButton groupTab = view.findActor("schedule-mode-group");
            groupTab.fire(new ChangeEvent());
            source.directories.get(ScheduleDirectory.GROUP).get(0).accept(ScheduleDirectoryResult.ok(List.of(
                new ScheduleOption(2258, "645"), new ScheduleOption(2245, "640"), new ScheduleOption(3000, "546"))));
            draw(stage);
            TextField group = view.findActor("schedule-group-number");
            stage.setKeyboardFocus(group);
            group.setText("64");
            draw(stage);
            check(options(stage, group).getItems().size == 2, "group field filters its dropdown too");
            key(group, Input.Keys.ENTER);
            check(source.requests.get(2).directory == ScheduleDirectory.GROUP && source.requests.get(2).option.id() == 2258,
                "group choice uses stable site ID");
            source.requests.get(2).callback.accept(result());
            lecturerTab.fire(new ChangeEvent());
            check(view.findActor("lesson-row") != null && source.requests.size() == 3, "lecturer result is restored from its own cache");

            for (int width : new int[]{356, 280}) {
                panelCell.width(width);
                root.invalidateHierarchy();
                draw(stage);
                lecturer.setText("ефи");
                stage.setKeyboardFocus(lecturer);
                key(lecturer, Input.Keys.DOWN);
                draw(stage);
                Actor popup = popup(stage, lecturer);
                Vector2 bottom = lecturer.localToStageCoordinates(new Vector2());
                check(popup != null && popup.getY() + popup.getHeight() <= bottom.y - 3,
                    "dropdown stays directly below field at both panel widths");
                check(popup.getX() >= 0 && popup.getX() + popup.getWidth() <= stage.getWidth(), "popup remains within viewport");
                check(stage.getScrollFocus() != null && stage.getScrollFocus().isDescendantOf(popup), "popup owns wheel instead of lessons behind it");
                var pixmap = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
                try { PixmapIO.writePNG(Gdx.files.local("target/lecturer-dropdown-" + width + ".png"), pixmap, -1, true); }
                finally { pixmap.dispose(); }
            }
            panel.setVisible(false);
            check(popup(stage, lecturer) == null, "closing schedule or switching to editor removes detached popup");
            check(stage.getKeyboardFocus() == null, "hidden schedule releases text-field keyboard focus");
        } finally { stage.dispose(); theme.dispose(); }
    }

    private static ScheduleResult result() {
        return ScheduleResult.ok(List.of(new ScheduleLesson("9 декабря", "Среда", "08:10–09:45", "Лек.", "Техническое документирование", "гр. 645",
            List.of(new ScheduleRoom("210", "C"))), new ScheduleLesson("9 декабря", "Среда", "09:55–11:30", "Упр.", "Программирование", "гр. 546",
            List.of(new ScheduleRoom("210", "L")))), "https://rasp.rsreu.ru/schedule-frame/lecturer?lecturer=1294");
    }

    private static Actor popup(Stage stage, TextField field) { return stage.getRoot().findActor(field.getName() + "-popup"); }
    private static com.badlogic.gdx.scenes.scene2d.ui.List<ScheduleOption> options(Stage stage, TextField field) {
        return stage.getRoot().findActor(field.getName() + "-options");
    }
    private static void key(Actor actor, int code) {
        InputEvent event = new InputEvent(); event.setType(InputEvent.Type.keyDown); event.setKeyCode(code); actor.fire(event);
    }
    private static void click(Actor actor, Stage stage) {
        Vector2 point = actor.localToStageCoordinates(new Vector2(actor.getWidth() / 2, actor.getHeight() / 2));
        for (InputEvent.Type type : new InputEvent.Type[]{InputEvent.Type.touchDown, InputEvent.Type.touchUp}) {
            InputEvent event = new InputEvent(); event.setType(type); event.setStage(stage); event.setStageX(point.x); event.setStageY(point.y);
            event.setButton(Input.Buttons.LEFT); event.setPointer(0); actor.fire(event);
        }
    }
    private static void draw(Stage stage) {
        Gdx.gl.glClearColor(0.09f, 0.1f, 0.14f, 1); Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        stage.act(0.016f); stage.draw();
    }
    private record Request(ScheduleDirectory directory, ScheduleOption option, Consumer<ScheduleResult> callback) { }
    private static final class FakeSource implements ScheduleSource {
        final EnumMap<ScheduleDirectory, List<Consumer<ScheduleDirectoryResult>>> directories = new EnumMap<>(ScheduleDirectory.class);
        final List<Request> requests = new ArrayList<>();
        public void fetchDirectoryAsync(ScheduleDirectory kind, Consumer<ScheduleDirectoryResult> callback) {
            directories.computeIfAbsent(kind, key -> new ArrayList<>()).add(callback);
        }
        public void fetchSelectionAsync(ScheduleDirectory kind, ScheduleOption option, Consumer<ScheduleResult> callback) { requests.add(new Request(kind, option, callback)); }
        public void fetchAsync(String building, String room, Consumer<ScheduleResult> callback) { }
        public void fetchGroupAsync(String group, Consumer<ScheduleResult> callback) { throw new AssertionError("selection must use directory ID"); }
        public String browserUrl(String building) { return "https://rasp.rsreu.ru/schedule-frame/classroom"; }
        public String groupBrowserUrl() { return "https://rasp.rsreu.ru/schedule-frame/group"; }
        public String lecturerBrowserUrl() { return "https://rasp.rsreu.ru/schedule-frame/lecturer"; }
    }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}

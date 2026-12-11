package org.rsreu.map.desktop;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.ScreenUtils;
import org.rsreu.map.domain.campus.Space;
import org.rsreu.map.domain.campus.ObjectAttribute;
import org.rsreu.map.domain.campus.ObjectType;
import org.rsreu.map.domain.model.FloorId;
import org.rsreu.map.domain.model.RoomId;
import org.rsreu.map.schedule.RsreuScheduleService;
import org.rsreu.map.schedule.ScheduleLesson;
import org.rsreu.map.schedule.ScheduleResult;
import org.rsreu.map.ui.SchedulePanel;
import org.rsreu.map.ui.UiTheme;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/** Границы столбца времени, капсулы видов занятий и отступы прокрутки при реальной ширине панели. */
public final class SchedulePanelTest {
    public static void main(String[] args) {
        var failure = new AtomicReference<Throwable>();
        var config = new Lwjgl3ApplicationConfiguration();
        config.setWindowedMode(640, 720);
        config.setInitialVisible(false);
        new Lwjgl3Application(new ApplicationAdapter() {
            @Override public void create() {
                try { checkPanel(); System.out.println("SchedulePanelTest: all checks passed"); }
                catch (Throwable error) { failure.set(error); }
                finally { Gdx.app.exit(); }
            }
        }, config);
        if (failure.get() != null) throw new AssertionError(failure.get());
    }

    private static void checkPanel() throws Exception {
        var theme = new UiTheme();
        var stage = new Stage();
        try {
            var panel = new SchedulePanel(theme, new RsreuScheduleService());
            checkInfoCard(panel);
            var root = new Table();
            root.setFillParent(true);
            root.add().grow();
            var panelCell = root.add(panel.getActor()).width(356).growY();
            stage.addActor(root);
            List<ScheduleLesson> lessons = new ArrayList<>();
            for (int i = 0; i < 12; i++) lessons.add(new ScheduleLesson("09.12", "Среда", "08:10–09:45",
                new String[]{"Лек.", "Лаб.", "Упр."}[i % 3], "Основы алгоритмизации и объектно-ориентированное программирование",
                "гр. 645 · доц. Иванов И.И."));
            var render = SchedulePanel.class.getDeclaredMethod("render", Space.class, ScheduleResult.class);
            render.setAccessible(true);
            render.invoke(panel, null, ScheduleResult.ok(lessons, "https://rasp.rsreu.ru"));
            for (int width : new int[]{356, 280}) {
                panelCell.width(width);
                root.invalidateHierarchy();
                Gdx.gl.glClearColor(0.09f, 0.1f, 0.14f, 1);
                Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
                stage.act(0.016f);
                stage.draw();
                checkButtons((Group) panel.getActor(), (Group) panel.getActor());
                List<Actor> rows = new ArrayList<>();
                collect((Group) panel.getActor(), "lesson-row", rows);
                check(rows.size() == 12, "every scheduled lesson has a row");
                for (Actor actor : rows) {
                    Group row = (Group) actor;
                    Actor time = row.findActor("lesson-time"), card = row.findActor("lesson-card");
                    check(time.getParent() == card.getParent() && !time.isDescendantOf(card), "time is outside the lesson card");
                    check(time.getX() + time.getWidth() + 7 <= card.getX(), "time has a gap before card");
                    check(card.getWidth() >= 190, "subject retains a readable column at minimum dock width");
                    Actor badge = ((Group) card).findActor("lesson-type");
                    check(badge != null && badge.getWidth() > 25 && badge.getHeight() >= 20, "lesson type is a padded capsule");
                }
                Label first = (Label) ((Group) ((Group) rows.get(0)).findActor("lesson-type")).getChildren().first();
                Label second = (Label) ((Group) ((Group) rows.get(1)).findActor("lesson-type")).getChildren().first();
                Label third = (Label) ((Group) ((Group) rows.get(2)).findActor("lesson-type")).getChildren().first();
                check(!first.getStyle().fontColor.equals(second.getStyle().fontColor)
                    && !second.getStyle().fontColor.equals(third.getStyle().fontColor), "lecture, lab and practice use distinct colors");
                var scroll = findScroll((Group) panel.getActor());
                float scrollLeft = scroll.localToStageCoordinates(new Vector2()).x;
                float timeLeft = ((Group) rows.get(0)).findActor("lesson-time").localToStageCoordinates(new Vector2()).x;
                check(timeLeft >= scrollLeft + scroll.getStyle().vScrollKnob.getMinWidth() + UiTheme.SPACE_S - 1,
                    "scrollbar is separated from timeline content");
                var pixmap = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
                try { PixmapIO.writePNG(Gdx.files.local("target/schedule-" + width + ".png"), pixmap, -1, true); }
                finally { pixmap.dispose(); }
            }
        } finally { stage.dispose(); theme.dispose(); }
    }

    private static void checkInfoCard(SchedulePanel panel) throws Exception {
        var space = new Space(new RoomId("main_room_210"), "210", new FloorId("2"),
            "main_room_210_hitbox", "Описание аудитории", true,
            ObjectType.named("Аудитория").withGrouping("Кафедра"), List.of(
                new ObjectAttribute("Количество мест", ObjectAttribute.Kind.INTEGER, 30),
                new ObjectAttribute("Компьютеры", ObjectAttribute.Kind.INTEGER, 0),
                new ObjectAttribute("Проектор", ObjectAttribute.Kind.BOOLEAN, true),
                new ObjectAttribute("Кондиционер", ObjectAttribute.Kind.BOOLEAN, false),
                new ObjectAttribute("Кафедра", ObjectAttribute.Kind.ENUM, "ВМ")));
        var fillInfoCard = SchedulePanel.class.getDeclaredMethod("fillInfoCard", Space.class);
        fillInfoCard.setAccessible(true);
        fillInfoCard.invoke(panel, space);
        Label attributes = ((Group) panel.getActor()).findActor("room-attributes");
        check(attributes.getText().toString().equals("Этаж 2\nКоличество мест: 30\nКомпьютеры: 0\nПроектор: Да\nКондиционер: Нет\nКафедра: ВМ"),
            "карточка показывает все виды атрибутов, включая ноль и отрицательные логические значения");
        fillInfoCard.invoke(panel, space.withObjectDetails("210", "", ObjectType.named("Аудитория").withGrouping("Кафедра"), List.of()));
        check(attributes.getText().toString().equals("Этаж 2"), "после смены аудитории прежние атрибуты не остаются");
        fillInfoCard.invoke(panel, new Object[]{null});
    }

    private static com.badlogic.gdx.scenes.scene2d.ui.ScrollPane findScroll(Group group) {
        for (Actor actor : group.getChildren()) {
            if (actor instanceof com.badlogic.gdx.scenes.scene2d.ui.ScrollPane pane) return pane;
            if (actor instanceof Group nested) {
                var pane = findScroll(nested);
                if (pane != null) return pane;
            }
        }
        return null;
    }

    private static void collect(Group group, String name, List<Actor> result) {
        for (Actor actor : group.getChildren()) {
            if (name.equals(actor.getName())) result.add(actor);
            if (actor instanceof Group nested) collect(nested, name, result);
        }
    }

    private static void checkButtons(Group group, Group panel) {
        for (Actor actor : group.getChildren()) {
            if (actor instanceof com.badlogic.gdx.scenes.scene2d.ui.TextButton button) {
                float x = button.localToAscendantCoordinates(panel, new Vector2()).x;
                check(x >= 0 && x + button.getWidth() <= panel.getWidth() + 1,
                    "schedule action remains within the dock: " + button.getText() + " (" + x + ", " + button.getWidth() + ", " + panel.getWidth() + ")");
            }
            if (actor instanceof Group nested) checkButtons(nested, panel);
        }
    }

    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}

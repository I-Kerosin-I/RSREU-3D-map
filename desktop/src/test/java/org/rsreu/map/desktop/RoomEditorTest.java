package org.rsreu.map.desktop;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener.ChangeEvent;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import org.rsreu.map.domain.campus.Campus;
import org.rsreu.map.domain.campus.ObjectAttribute;
import org.rsreu.map.domain.campus.ObjectCatalog;
import org.rsreu.map.domain.campus.ObjectType;
import org.rsreu.map.domain.campus.Space;
import org.rsreu.map.domain.campus.SpaceType;
import org.rsreu.map.domain.model.FloorId;
import org.rsreu.map.domain.model.RoomId;
import org.rsreu.map.ui.RoomEditorPanel;
import org.rsreu.map.ui.UiTheme;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

/** Самостоятельная регрессионная проверка редактора Scene2D при малой высоте области вывода. */
public final class RoomEditorTest {

    public static void main(String[] args) {
        var failure = new AtomicReference<Throwable>();
        var config = new Lwjgl3ApplicationConfiguration();
        config.setWindowedMode(640, 345);
        config.setInitialVisible(false);
        new Lwjgl3Application(new ApplicationAdapter() {
            @Override public void create() {
                try {
                    checkEditor();
                    System.out.println("RoomEditorTest: all checks passed");
                } catch (Throwable error) {
                    failure.set(error);
                } finally {
                    Gdx.app.exit();
                }
            }
        }, config);
        if (failure.get() != null) throw new AssertionError(failure.get());
    }

    private static void checkEditor() {
        var stage = new Stage(new ScreenViewport());
        var theme = new UiTheme();
        try {
            var saved = new AtomicReference<List<Space>>();
            var original = object("101", 20, true, "ЭВМ");
            var second = object("102", 30, false, "Математика");
            var editor = new RoomEditorPanel(theme, saved::set);
            Table root = new Table();
            root.setFillParent(true);
            root.add().grow();
            root.add(editor.getActor()).width(356).growY();
            stage.addActor(root);
            ObjectCatalog catalog = ObjectCatalog.from(campus(original, second));
            editor.showSelection(List.of(original), catalog);
            stage.act();
            stage.draw();
            Group form = (Group) editor.getActor();
            check(stage.hit(40, 100, true) != editor.getActor(), "editor does not cover the 3D workspace");
            check(field(form, "Идентификатор объекта").isDisabled(), "identity is read-only");
            field(form, "Название объекта").setText("Новая аудитория");
            // Обновление поиска с тем же выбором не должно сбрасывать черновик.
            editor.showSelection(List.of(original), catalog);
            check(field(form, "Название объекта").getText().equals("Новая аудитория"), "same selection keeps draft");
            TextButton save = find(form, TextButton.class, button -> button.getText().toString().equals("Сохранить"));
            Vector2 center = save.localToStageCoordinates(new Vector2(save.getWidth() / 2, save.getHeight() / 2));
            check(center.y > 0 && center.y < stage.getHeight(), "save remains reachable on a short panel");
            press(form, "Сохранить");
            check(saved.get().get(0).displayName().equals("Новая аудитория"), "single edit saves");
            check(editor.getActor().getStage() == stage, "saving keeps docked editor open");

            editor.showSelection(List.of(original, second), catalog);
            stage.act();
            stage.draw();
            field(form, "Целое число, например 20").setText("40");
            field(form, "Целое число, например 20").fire(new ChangeEvent());
            press(form, "Сохранить");
            List<Space> batch = saved.get();
            check(batch.size() == 2, "one save submits the whole selection");
            check(batch.get(0).displayName().equals(original.displayName()) && batch.get(1).displayName().equals(second.displayName()),
                "bulk preserves distinct names");
            check(value(batch.get(0), ObjectAttribute.SEATS).equals(40) && value(batch.get(1), ObjectAttribute.SEATS).equals(40),
                "changed mixed integer applies to all");
            check(value(batch.get(0), "Проектор").equals(true) && value(batch.get(1), "Проектор").equals(false),
                "untouched mixed booleans survive");
            check(value(batch.get(0), ObjectAttribute.DEPARTMENT).equals("ЭВМ")
                && value(batch.get(1), ObjectAttribute.DEPARTMENT).equals("Математика"), "untouched mixed enums survive");
            check(batch.get(1).description().equals(second.description()), "untouched descriptions survive");

            editor.showSelection(batch, catalog);
            stage.act();
            Label projector = find(form, Label.class, label -> label.getText().toString().equals("Проектор"));
            press(projector.getParent(), "Убрать у всех");
            press(form, "Сохранить");
            check(saved.get().stream().allMatch(space -> space.objectAttributes().stream().noneMatch(a -> a.name().equals("Проектор"))),
                "explicit removal deletes only that attribute across selection");

            var laboratory = second.withObjectDetails(second.displayName(), second.description(), ObjectType.named("Лаборатория"), second.objectAttributes());
            editor.showSelection(List.of(original, laboratory), ObjectCatalog.from(campus(original, laboratory)));
            stage.act();
            find(form, com.badlogic.gdx.scenes.scene2d.ui.TextArea.class, area -> true).setText("Общее описание");
            find(form, com.badlogic.gdx.scenes.scene2d.ui.TextArea.class, area -> true).fire(new ChangeEvent());
            press(form, "Сохранить");
            check(saved.get().get(0).objectType().equals(original.objectType()) && saved.get().get(1).objectType().equals(laboratory.objectType()),
                "description-only edit preserves mixed types");
            check(saved.get().stream().allMatch(space -> space.description().equals("Общее описание")), "description applies explicitly");

            editor.showSelection(List.of(), catalog);
            stage.act();
            check(findOrNull(form, TextButton.class, button -> button.getText().toString().equals("Сохранить")) == null,
                "cleared selection shows an empty inspector");

            var failing = new RoomEditorPanel(theme, spaces -> { throw new IOException("Тестовая ошибка"); });
            root.clearChildren();
            root.add(failing.getActor()).grow();
            failing.showSelection(List.of(original), catalog);
            stage.act();
            press((Group) failing.getActor(), "Сохранить");
            find((Group) failing.getActor(), Label.class, label -> label.getText().toString().equals("Тестовая ошибка"));
            check(failing.getActor().getStage() == stage, "failed save keeps the draft open");
        } finally {
            stage.dispose();
            theme.dispose();
        }
    }

    private static Object value(Space space, String name) {
        return space.objectAttributes().stream().filter(a -> a.name().equals(name)).findFirst().orElseThrow().value();
    }

    private static Campus campus(Space... spaces) {
        return new Campus(List.of(new org.rsreu.map.domain.campus.Building(new org.rsreu.map.domain.model.BuildingId("main"), "Главный",
            List.of(new org.rsreu.map.domain.campus.Floor(new FloorId("1"), new org.rsreu.map.domain.model.BuildingId("main"), 1, 0, List.of(spaces))))));
    }

    private static Space object(String id, int seats, boolean projector, String department) {
        return new Space(new RoomId("main_room_" + id), "а." + id, new FloorId("1"), SpaceType.ROOM,
            "main_room_" + id + "_hitbox", "Описание " + id, null, null, null, List.of(), Map.of(), true,
            ObjectType.ROOM, List.of(new ObjectAttribute(ObjectAttribute.SEATS, ObjectAttribute.Kind.INTEGER, seats),
                new ObjectAttribute("Проектор", ObjectAttribute.Kind.BOOLEAN, projector),
                new ObjectAttribute(ObjectAttribute.DEPARTMENT, ObjectAttribute.Kind.ENUM, department)));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void choose(Group form, String text) {
        SelectBox list = find(form, SelectBox.class, box -> {
            for (Object item : box.getItems()) if (item.toString().equals(text)) return true;
            return false;
        });
        for (Object item : list.getItems()) {
            if (item.toString().equals(text)) {
                list.getSelection().choose(item);
                return;
            }
        }
    }

    private static TextField field(Group form, String hint) {
        return find(form, TextField.class, field -> hint.equals(field.getMessageText()));
    }

    private static void press(Group form, String text) {
        find(form, TextButton.class, button -> button.getText().toString().equals(text)).fire(new ChangeEvent());
    }

    private static <T extends Actor> T find(Group root, Class<T> type, Predicate<T> predicate) {
        T actor = findOrNull(root, type, predicate);
        if (actor == null) throw new AssertionError("Missing widget: " + type.getSimpleName());
        return actor;
    }

    private static <T extends Actor> T findOrNull(Actor actor, Class<T> type, Predicate<T> predicate) {
        if (type.isInstance(actor) && predicate.test(type.cast(actor))) return type.cast(actor);
        if (actor instanceof Group group) {
            for (Actor child : group.getChildren()) {
                T found = findOrNull(child, type, predicate);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}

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
import com.badlogic.gdx.scenes.scene2d.ui.Window;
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
import org.rsreu.map.ui.RoomEditorDialog;
import org.rsreu.map.ui.UiTheme;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

/** Standalone Scene2D regression for the editor on a short viewport. */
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
            Actor anchor = new Actor();
            stage.addActor(anchor);
            var saved = new AtomicReference<Space>();
            var original = new Space(new RoomId("main_room_101"), "а.101", new FloorId("1"), SpaceType.ROOM,
                "main_room_101_hitbox", null, null, null, null, List.of(), Map.of(), true)
                .withObjectDetails("а.101", "", ObjectType.ROOM,
                    List.of(new ObjectAttribute(ObjectAttribute.DEPARTMENT, ObjectAttribute.Kind.ENUM, "ЭВМ")));
            ObjectCatalog empty = ObjectCatalog.from(new Campus(List.of()));
            var editor = new RoomEditorDialog(theme, (space, floor) -> saved.set(space));
            editor.show(anchor, original, empty, original.modelNodeName(), "1");
            Group form = (Window) stage.getActors().peek();
            choose(form, "Добавить тип…");
            field(form, "Название типа").setText("Учебная студия");
            press(form, "Добавить");
            find(form, Label.class, label -> label.getText().toString().contains("Кафедра»"));
            choose(form, "Создать атрибут…");
            field(form, "Название атрибута").setText("Количество мест");
            choose(form, "Целое число");
            press(form, "Добавить");
            field(form, "Целое число, например 20").setText("0");
            choose(form, "Создать атрибут…");
            field(form, "Название атрибута").setText("Проектор");
            choose(form, "Да / Нет");
            press(form, "Добавить");
            choose(form, "Нет");
            choose(form, "Создать атрибут…");
            field(form, "Название атрибута").setText("Назначение");
            choose(form, "Строковый список");
            press(form, "Добавить");
            field(form, "Новое значение").setText("Практика");
            choose(form, "Аудитория");
            choose(form, "Учебная студия");
            check(field(form, "Целое число, например 20").getText().equals("0"), "draft survives type switching");
            stage.act(0f);
            stage.draw();
            TextButton save = find(form, TextButton.class, button -> button.getText().toString().equals("Сохранить"));
            Vector2 center = save.localToStageCoordinates(new Vector2(save.getWidth() / 2, save.getHeight() / 2));
            Actor hit = stage.hit(center.x, center.y, true);
            check(center.y > 0 && center.y < stage.getHeight() && hit != null && hit.isDescendantOf(save), "save is reachable in short window");
            press(form, "Сохранить");
            Space result = saved.get();
            check(result != null && result.objectType().name().equals("Учебная студия"), "new type is sent to save");
            check(result.id().equals(original.id()) && result.modelNodeName().equals(original.modelNodeName()), "identity unchanged");
            check(result.objectAttributes().equals(List.of(
                    new ObjectAttribute(ObjectAttribute.SEATS, ObjectAttribute.Kind.INTEGER, 0),
                    new ObjectAttribute("Проектор", ObjectAttribute.Kind.BOOLEAN, false),
                    new ObjectAttribute("Назначение", ObjectAttribute.Kind.ENUM, "Практика"))),
                "all three value kinds survive and old attributes are not carried to a new type");
            check(form.getStage() == null, "successful save closes editor");

            var failingEditor = new RoomEditorDialog(theme, (space, floor) -> { throw new IOException("Тестовая ошибка"); });
            failingEditor.show(anchor, original, empty, original.modelNodeName(), "1");
            Group failingForm = (Window) stage.getActors().peek();
            press(failingForm, "Сохранить");
            find(failingForm, Label.class, label -> label.getText().toString().equals("Тестовая ошибка"));
            check(failingForm.getStage() == stage, "failed save keeps dialog open");
            press(failingForm, "Отмена");
            check(failingForm.getStage() == null, "cancel closes without saving");
        } finally {
            stage.dispose();
            theme.dispose();
        }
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

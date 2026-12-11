package org.rsreu.map.desktop;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener.ChangeEvent;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import org.rsreu.map.application.usecase.FindRoomsUseCase;
import org.rsreu.map.content.InMemoryCampusRepository;
import org.rsreu.map.content.ManifestStore;
import org.rsreu.map.controller.MapController;
import org.rsreu.map.domain.campus.Campus;
import org.rsreu.map.domain.campus.CategoryTaxonomy;
import org.rsreu.map.ui.MapHud;
import org.rsreu.map.ui.PanelResizeHandle;
import org.rsreu.map.input.WorkArea;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.Input;
import org.rsreu.map.ui.PanelToggleButton;
import org.rsreu.map.ui.UiTheme;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** Самостоятельные регрессионные проверки компоновки с настоящими шрифтами и виджетами настольного приложения. */
public final class UiLayoutTest {

    public static void main(String[] args) {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("UI layout regression");
        config.setWindowedMode(1280, 720);
        config.setInitialVisible(false);
        new Lwjgl3Application(new ApplicationAdapter() {
            @Override
            public void create() {
                try {
                    checkLayout();
                    System.out.println("UiLayoutTest: all checks passed");
                } catch (Throwable error) {
                    failure.set(error);
                } finally {
                    Gdx.app.exit();
                }
            }
        }, config);
        if (failure.get() != null) throw new AssertionError(failure.get());
    }

    private static void checkLayout() {
        UiTheme theme = new UiTheme();
        InMemoryCampusRepository repository = new InMemoryCampusRepository(new Campus(List.of()));
        MapController controller = new MapController(new FindRoomsUseCase(repository), repository);
        MapHud hud = new MapHud(theme, controller, CategoryTaxonomy.EMPTY, new ManifestStore(), name -> "1");
        try {
            Stage stage = hud.getStage();
            layout(stage);
            checkMenuLabels(stage.getRoot());
            WorkArea area = new WorkArea();
            hud.updateWorkArea(area);
            require(area.x == 304, "left dock excluded from the viewport before drawing");
            require(area.width == 1280 - 304, "collapsed right panel reserves no viewport width");

            List<PanelToggleButton> buttons = new ArrayList<>();
            collect(stage.getRoot(), buttons);
            require(buttons.size() == 2, "exactly two panel controls");
            PanelToggleButton left = buttons.get(0);
            PanelToggleButton right = buttons.get(1);
            if (position(left).x > position(right).x) {
                PanelToggleButton swap = left;
                left = right;
                right = swap;
            }
            Vector2 openLeft = position(left);
            Vector2 rightHeader = null;
            checkSize(left);
            checkSize(right);
            Drawable leftArrow = arrowOf(left);
            Drawable rightArrow = arrowOf(right);

            for (int i = 0; i < 5; i++) {
                // Сворачиваем панель объектов: та же кнопка прижимается к левому краю,
                // разворачивает стрелку и остаётся интерактивной.
                left.fire(new ChangeEvent());
                layout(stage);
                checkSize(left);
                require(left.isVisible(), "collapsed left control is visible");
                require(close(position(left).x, 12), "collapsed left control inset from the window edge");
                require(close(position(left).y, openLeft.y), "collapsed left control keeps its expanded height");
                require(hitTest(stage, left), "collapsed left control is hitable");
                require(arrowOf(left) != leftArrow, "left arrow reverses when collapsed");
                // Сворачиваем панель расписания: кнопка занимает место в её заголовке
                // (отступ панели 12 пикселей), разворачивает стрелку и реагирует на нажатия.
                right.fire(new ChangeEvent());
                layout(stage);
                checkSize(right);
                require(right.isVisible(), "toggled right control is visible");
                require(close(position(right).x, stage.getWidth() - 8 - PanelToggleButton.WIDTH),
                    "right control in its compact header spot: " + position(right).x);
                rightHeader = position(right);
                require(hitTest(stage, right), "toggled right control is hitable");
                System.out.println("right collapsed: pointsRight=" + right.isPointsRight() + " sameArrow=" + (arrowOf(right) == rightArrow));
                require(arrowOf(right) != rightArrow, "right arrow reverses when collapsed");
                // Разворачиваем обе панели: кнопки возвращаются на исходные места.
                left.fire(new ChangeEvent());
                right.fire(new ChangeEvent());
                layout(stage);
                checkSize(left);
                checkSize(right);
                require(left.isVisible() && right.isVisible(), "expanded controls are visible");
                Vector2 restored = position(left);
                require(close(restored.x, openLeft.x), "left control restores its search-row spot horizontally");
                require(close(restored.y, openLeft.y, 8), "left control restores its search-row spot vertically");
                require(hitTest(stage, left) && hitTest(stage, right), "expanded controls are hitable");
                require(arrowOf(left) == leftArrow && arrowOf(right) == rightArrow, "arrows restore");
                require(close(position(right).y, rightHeader.y),
                    "collapsed right control keeps its header height");
                left.fire(new ChangeEvent());
                hud.updateWorkArea(area);
                require(area.x == 0 && area.width == stage.getWidth(),
                    "both collapsed panels expose the full viewport width");
                require(hitTest(stage, left) && hitTest(stage, right), "floating toggles remain interactive");
                left.fire(new ChangeEvent());
                hud.layoutWorkspace();
            }
            hud.resize(960, 600);
            layout(stage);
            checkSize(left);
            checkSize(right);
            require(close(position(right).x, 960 - 12 - PanelToggleButton.WIDTH),
                "right control follows resize");
            checkDockResize(hud, left, right);
            System.out.println("UiLayoutTest: dock resize and central bounds passed");
        } finally {
            hud.dispose();
            theme.dispose();
        }
    }

    private static void checkDockResize(MapHud hud, PanelToggleButton left, PanelToggleButton right) {
        Stage stage = hud.getStage();
        hud.resize(1280, 720);
        right.fire(new ChangeEvent());
        WorkArea area = new WorkArea();
        hud.updateWorkArea(area);
        require(area.x == 304 && area.width == 620, "both expanded docks reserve exact viewport bounds");
        List<PanelResizeHandle> handles = new ArrayList<>();
        collectHandles(stage.getRoot(), handles);
        require(handles.size() == 2, "two dock resize handles");
        handles.sort(java.util.Comparator.comparingDouble(handle -> position(handle).x));
        dragHandle(handles.get(0), 80);
        hud.updateWorkArea(area);
        require(area.x == 384 && area.width == 540,
            "left splitter increases left dock width: " + area.x + "," + area.width);
        dragHandle(handles.get(1), -50);
        hud.updateWorkArea(area);
        require(area.x == 384 && area.width == 490, "right splitter expands toward the left");
        float toggleY = position(left).y;
        left.fire(new ChangeEvent());
        hud.updateWorkArea(area);
        require(area.x == 0, "collapsed left panel reserves no viewport width");
        require(close(position(left).y, toggleY), "resized left panel collapses without vertical jump");
        left.fire(new ChangeEvent());
        hud.updateWorkArea(area);
        require(area.x == 384, "left width restored after expansion");
        dragHandle(handles.get(0), 10000);
        hud.updateWorkArea(area);
        require(area.width >= 400, "dragging cannot consume the central workspace");
        dragHandle(handles.get(0), -10000);
        hud.updateWorkArea(area);
        require(area.x == 240, "left minimum width respected");
        require(hitTest(stage, handles.get(0)), "left grip remains accessible at minimum width");
        dragHandle(handles.get(0), 20);
        hud.updateWorkArea(area);
        require(area.x == 260, "minimum-width grip can be grabbed again");
        dragHandle(handles.get(0), -20);
        dragHandle(handles.get(1), 10000);
        hud.updateWorkArea(area);
        require(1280 - area.x - area.width == 280, "right minimum width respected");
        require(hitTest(stage, handles.get(1)), "right grip remains accessible at minimum width");
        dragHandle(handles.get(1), -20);
        hud.updateWorkArea(area);
        require(1280 - area.x - area.width == 300, "right grip can be grabbed again");
        hud.resize(700, 500);
        hud.updateWorkArea(area);
        require(area.x >= 240 && 700 - area.x - area.width >= 280,
            "small window preserves readable panel minima before shrinking center");
        require(area.width > 0 && area.x + area.width <= 700, "small window has valid central bounds");
        hud.resize(1280, 720);
        hud.updateWorkArea(area);
        require(area.x == 240, "preferred width survives window resize");
        int screenY = Gdx.graphics.getHeight() - (area.y + area.height / 2);
        require(hud.isPointerOverUi(100, screenY), "empty dock surface blocks the map");
        require(!hud.isPointerOverUi(area.x + area.width / 2, screenY), "central workspace is click-through");
        hud.resize(400, 400);
        hud.updateWorkArea(area);
        require(area.width > 0 && area.x + area.width <= 400, "very small window keeps a bounded viewport");
        require(!right.isPointsRight(), "tiny window collapses right panel instead of crushing controls");
        int tinyY = Gdx.graphics.getHeight() - (area.y + area.height / 2);
        require(!hud.isPointerOverUi(area.x + area.width / 2, tinyY), "clipped docks cannot cover tiny workspace");
        hud.resize(900, 600);
        hud.updateWorkArea(area);
        float beforeDrag = area.x;
        dragHandle(handles.get(0), 8);
        hud.updateWorkArea(area);
        require(area.x >= beforeDrag, "constrained splitter never moves opposite to pointer");
        hud.resize(1280, 720);
    }

    private static void collectHandles(Group group, List<PanelResizeHandle> result) {
        for (Actor actor : group.getChildren()) {
            if (actor instanceof PanelResizeHandle handle) result.add(handle);
            else if (actor instanceof Group child) collectHandles(child, result);
        }
    }

    private static void dragHandle(PanelResizeHandle handle, float delta) {
        Vector2 start = position(handle).add(handle.getWidth() / 2, handle.getHeight() / 2);
        firePointer(handle, InputEvent.Type.touchDown, start.x, start.y);
        firePointer(handle, InputEvent.Type.touchDragged, start.x + delta, start.y);
        firePointer(handle, InputEvent.Type.touchUp, start.x + delta, start.y);
    }

    private static void firePointer(Actor actor, InputEvent.Type type, float x, float y) {
        InputEvent event = new InputEvent();
        event.setType(type);
        event.setStage(actor.getStage());
        event.setStageX(x);
        event.setStageY(y);
        event.setPointer(0);
        event.setButton(Input.Buttons.LEFT);
        actor.fire(event);
    }

    /** Подписи меню должны находиться по центру своих областей подсветки. */
    private static void checkMenuLabels(Group group) {
        for (Actor actor : group.getChildren()) {
            if (actor instanceof TextButton button
                && List.of("Файл", "Режим", "Вид", "Сохранить").contains(button.getText().toString())) {
                Actor label = button.getLabel();
                require(close(label.getX(), button.getWidth() - label.getX() - label.getWidth()),
                    "menu label centered horizontally: " + button.getText());
                require(close(label.getY(), button.getHeight() - label.getY() - label.getHeight()),
                    "menu label centered vertically: " + button.getText());
            } else if (actor instanceof Group child) {
                checkMenuLabels(child);
            }
        }
    }

    private static void checkSize(PanelToggleButton button) {
        require(close(button.getWidth(), PanelToggleButton.WIDTH), "panel button width stays 28");
        require(close(button.getHeight(), PanelToggleButton.HEIGHT), "panel button height stays 36");
    }

    private static Drawable arrowOf(PanelToggleButton button) {
        return ((com.badlogic.gdx.scenes.scene2d.ui.Image) button.getChildren().first()).getDrawable();
    }

    private static boolean hitTest(Stage stage, Actor target) {
        Vector2 center = position(target).add(target.getWidth() / 2, target.getHeight() / 2);
        Actor hit = stage.hit(center.x, center.y, true);
        return hit != null && hit.isDescendantOf(target);
    }

    private static Vector2 position(Actor actor) {
        return actor.localToStageCoordinates(new Vector2());
    }

    private static void layout(Stage stage) {
        stage.act(0);
        for (Actor actor : stage.getActors()) {
            if (actor instanceof Table table) table.validate();
        }
        stage.getViewport().apply();
        stage.draw();
    }

    private static void collect(Group group, List<PanelToggleButton> result) {
        for (Actor actor : group.getChildren()) {
            if (actor instanceof PanelToggleButton button) result.add(button);
            else if (actor instanceof Group child) collect(child, result);
        }
    }

    private static boolean close(float actual, float expected) {
        return close(actual, expected, 0.5f);
    }

    private static boolean close(float actual, float expected, float epsilon) {
        return Math.abs(actual - expected) < epsilon;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}

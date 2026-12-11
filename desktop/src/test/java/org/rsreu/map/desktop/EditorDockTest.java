package org.rsreu.map.desktop;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener.ChangeEvent;
import com.badlogic.gdx.utils.ScreenUtils;
import org.rsreu.map.application.usecase.FindRoomsUseCase;
import org.rsreu.map.content.InMemoryCampusRepository;
import org.rsreu.map.content.ManifestStore;
import org.rsreu.map.controller.MapController;
import org.rsreu.map.domain.campus.*;
import org.rsreu.map.domain.model.*;
import org.rsreu.map.input.WorkArea;
import org.rsreu.map.ui.MapHud;
import org.rsreu.map.ui.PanelToggleButton;
import org.rsreu.map.ui.UiTheme;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Проверки переключения режимов настоящего HUD, привязки выбора и снимки панелей без изменения данных
 * пользователя.
 */
public final class EditorDockTest {
    public static void main(String[] args) {
        var failure = new AtomicReference<Throwable>();
        var config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("Editor dock regression");
        config.setWindowedMode(1280, 720);
        config.setInitialVisible(false);
        new Lwjgl3Application(new ApplicationAdapter() {
            @Override public void create() {
                try { checkDock(); System.out.println("EditorDockTest: all checks passed"); }
                catch (Throwable error) { failure.set(error); }
                finally { Gdx.app.exit(); }
            }
        }, config);
        if (failure.get() != null) throw new AssertionError(failure.get());
    }

    private static void checkDock() {
        var theme = new UiTheme();
        var store = new ManifestStore(Path.of("assets/manifest.json"));
        store.load();
        Space a = store.campus().getAllSpaces().stream().filter(s -> s.id().value().equals("main_room_101")).findFirst().orElseThrow();
        Space b = store.campus().getAllSpaces().stream().filter(s -> s.id().value().equals("main_room_102k")).findFirst().orElseThrow();
        var repository = new InMemoryCampusRepository(store.campus());
        var controller = new MapController(new FindRoomsUseCase(repository), repository);
        var hud = new MapHud(theme, controller, store.taxonomy(), store, node -> "1");
        try {
            draw(hud);
            com.badlogic.gdx.scenes.scene2d.ui.TextButton floor2 = hud.getStage().getRoot().findActor("floor:2");
            floor2.fire(new ChangeEvent());
            draw(hud);
            check(floor2.isChecked() && "2".equals(controller.getState().selectedFloorId()), "floor switch selects and checks floor");
            check(visibleLabel(hud.getStage().getRoot(), "Этаж 2 · Аудитория не выбрана"), "status retains explicit floor");
            controller.selectObject(a);
            controller.setHoveredHitboxSupplier(b::modelNodeName);
            hud.draw();
            check(visibleLabel(hud.getStage().getRoot(), "Этаж 1 · " + a.displayName()), "hover does not replace selected room status");
            com.badlogic.gdx.scenes.scene2d.ui.TextButton floor1 = hud.getStage().getRoot().findActor("floor:1");
            check(floor1.isChecked() && !floor2.isChecked(), "room selection updates floor switches");
            controller.clearSelection();
            controller.setHoveredHitboxSupplier(null);
            hud.draw();
            draw(hud);
            var toggles = new ArrayList<PanelToggleButton>();
            collectToggles(hud.getStage().getRoot(), toggles);
            PanelToggleButton right = toggles.stream().max(java.util.Comparator.comparingDouble(actor ->
                actor.localToStageCoordinates(new com.badlogic.gdx.math.Vector2()).x)).orElseThrow();
            right.fire(new ChangeEvent());
            draw(hud);
            check(visibleLabel(hud.getStage().getRoot(), "Расписание"), "view mode shows schedule");
            controller.setEditMode(true);
            draw(hud);
            check(visibleLabel(hud.getStage().getRoot(), "Редактор") && !visibleLabel(hud.getStage().getRoot(), "Расписание"),
                "editor replaces schedule in edit mode");
            check(visibleLabel(hud.getStage().getRoot(), "Режим: редактор"), "status bar switches modes immediately");
            controller.selectObject(a);
            draw(hud);
            saveImage("target/editor-single.png");
            controller.selectObject(b, true);
            draw(hud);
            check(controller.selectedSpaces().equals(List.of(a, b)), "HUD shares the controller selection");
            check(visibleLabelStarting(hud.getStage().getRoot(), "Выбрано объектов: 2"), "batch form follows selection without context menu");
            WorkArea area = new WorkArea();
            hud.updateWorkArea(area);
            check(area.width == 620 && area.x == 304, "editor reserves the same right dock as schedule");
            saveImage("target/editor-bulk.png");
            controller.clearSelection();
            draw(hud);
            check(visibleLabelStarting(hud.getStage().getRoot(), "Выберите объект в дереве"), "empty selection clears editor");
            controller.setEditMode(false);
            draw(hud);
            check(visibleLabel(hud.getStage().getRoot(), "Расписание") && !visibleLabel(hud.getStage().getRoot(), "Редактор"),
                "view mode restores schedule and its previous visibility");
        } finally { hud.dispose(); theme.dispose(); }
    }

    private static void draw(MapHud hud) {
        Gdx.gl.glClearColor(0.09f, 0.1f, 0.14f, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        hud.act(0.016f);
        hud.getStage().draw();
    }

    private static void saveImage(String path) {
        var pixmap = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try { PixmapIO.writePNG(Gdx.files.local(path), pixmap, -1, true); }
        finally { pixmap.dispose(); }
    }

    private static void collectToggles(Group group, List<PanelToggleButton> result) {
        for (Actor child : group.getChildren()) {
            if (child instanceof PanelToggleButton toggle) result.add(toggle);
            if (child instanceof Group nested) collectToggles(nested, result);
        }
    }

    private static boolean visibleLabel(Group group, String text) { return visibleLabelStarting(group, text, true); }
    private static boolean visibleLabelStarting(Group group, String text) { return visibleLabelStarting(group, text, false); }
    private static boolean visibleLabelStarting(Group group, String text, boolean exact) {
        if (!group.isVisible()) return false;
        for (Actor child : group.getChildren()) {
            if (!child.isVisible()) continue;
            if (child instanceof Label label && (exact ? label.getText().toString().equals(text) : label.getText().toString().startsWith(text))) return true;
            if (child instanceof Group nested && visibleLabelStarting(nested, text, exact)) return true;
        }
        return false;
    }

    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}

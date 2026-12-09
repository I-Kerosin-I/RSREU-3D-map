package org.rsreu.map.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Stack;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.viewport.ScreenViewport;

import org.rsreu.map.controller.MapController;
import org.rsreu.map.content.ManifestStore;
import org.rsreu.map.domain.campus.CategoryTaxonomy;
import org.rsreu.map.domain.campus.Space;
import org.rsreu.map.input.WorkArea;
import org.rsreu.map.schedule.RsreuScheduleService;
import org.rsreu.map.schedule.ScheduleRoomResolver;

import java.io.IOException;
import java.util.function.Function;

/**
 * The root UI container: owns the Scene2D {@link Stage}, composes the classic
 * chrome (top menu bar, bottom status bar) and the docked side panels (search
 * + category tree on the left, the room inspector with the schedule on the
 * right), the hover tooltip and the room editor mode pieces, and forwards
 * application state to the components. Widgets communicate only with the
 * {@link MapController}, never with the 3D scene.
 * <p>
 * The chrome occupies dedicated top and bottom bands outside the 3D work area:
 * the game's render loop reads {@link #topChromeHeight()} and
 * {@link #bottomChromeHeight()} to keep the GL viewport and the camera inside
 * the rectangle between the bands. The side panels dock against the edges of
 * that work area and are separated from the 3D scene by a hairline border.
 */
public final class MapHud implements Disposable {

    private static final float PANEL_WIDTH = 304f;
    private static final float SCHEDULE_WIDTH = 356f;
    private static final float MIN_OBJECTS_WIDTH = 240f;
    private static final float MIN_SCHEDULE_WIDTH = 280f;
    private static final float MIN_WORK_WIDTH = 400f;
    private static final float MIN_COMPACT_WORK_WIDTH = 120f;

    private final Stage stage;
    private final Table root;
    private final Table contentRegion;
    private final Table workRegion;
    private final Table objectsDock;
    private final Table scheduleDock;
    private final Vector2 coordinates = new Vector2();
    private float objectsWidth = PANEL_WIDTH;
    private float scheduleWidth = SCHEDULE_WIDTH;
    private float displayedObjectsWidth = PANEL_WIDTH;
    private float displayedScheduleWidth = SCHEDULE_WIDTH;
    private final MapController controller;
    private final ManifestStore manifestStore;

    private final SearchBar searchBar;
    private final SearchResultsPanel resultsPanel;
    private final ObjectBrowserPanel browserPanel;
    private final SchedulePanel schedulePanel;
    private final RoomTooltip tooltip;
    private final FloorSelector floorSelector;
    private final TopBar topBar;
    private final StatusBar statusBar;
    private final ContextMenu contextMenu;
    private final RoomEditorPanel editorPanel;
    private final Cell<Actor> rightContentCell;
    private boolean rightPanelVisible;
    private boolean showingEditor;
    private boolean viewScheduleVisible;
    private java.util.List<String> editorSelection = java.util.List.of();

    private final Table objectsPanel;
    private final Table searchRow;
    private final PanelToggleButton objectsToggle;
    private final PanelToggleButton scheduleToggle;
    private final Cell<Actor> objectsCell;
    private final Cell<Actor> scheduleCell;
    private final Cell<Actor> searchToggleCell;
    private final ScrollPane resultsScroll;
    private final ScrollPane browserScroll;


    // Retains the existing launcher signature; the browser uses the campus, not the legacy taxonomy.
    public MapHud(UiTheme theme, MapController controller, CategoryTaxonomy taxonomy,
                  ManifestStore manifestStore, Function<String, String> floorIdResolver) {
        this.controller = controller;
        this.manifestStore = manifestStore;

        stage = new Stage(new ScreenViewport());

        searchBar = new SearchBar(theme, controller);
        resultsPanel = new SearchResultsPanel(theme, controller);
        browserPanel = new ObjectBrowserPanel(theme, controller);
        schedulePanel = new SchedulePanel(theme, new RsreuScheduleService());
        ScheduleRoomResolver roomResolver = new ScheduleRoomResolver();
        schedulePanel.setRoomSelectionHandler(room -> {
            var space = roomResolver.find(controller.campus(), room);
            space.ifPresent(controller::selectObject);
            return space.isPresent();
        });
        tooltip = new RoomTooltip(theme, stage);
        contextMenu = new ContextMenu(theme);
        editorPanel = new RoomEditorPanel(theme, this::onRoomsSaved);
        editorPanel.setVisible(false);
        // Right-click on a room row of the hierarchy: the same context menu as
        // on a 3D room, but only in the editor mode.
        browserPanel.setRoomContextMenuHandler((space, stageX, stageY) -> {
            if (isEditMode()) {
                showRoomContextMenu(space, stageX, stageY);
            }
        });

        topBar = new TopBar(theme, contextMenu);
        topBar.setListener(new TopBar.Listener() {
            @Override
            public void onEditModeChanged(boolean editMode) {
                controller.setEditMode(editMode);
                statusBar.setTransient(editMode
                    ? "Режим редактора: выберите объекты; Ctrl+клик — добавить или убрать"
                    : "Обычный режим");
            }

            @Override
            public void onObjectsPanelToggled(boolean visible) {
                setObjectsPanelVisible(visible);
            }

            @Override
            public void onSchedulePanelToggled(boolean visible) {
                setSchedulePanelVisible(visible);
            }

            @Override
            public void onSaveManifest() {
                saveManifest();
            }

            @Override
            public void onExit() {
                Gdx.app.exit();
            }
        });
        statusBar = new StatusBar(theme);
        // Initialize the mode menu before the first state change.
        topBar.setEditMode(controller.getState().editMode());

        root = new Table();
        root.setFillParent(true);
        // Only the central work region is click-through; docked panels are UI.
        root.setTouchable(Touchable.childrenOnly);
        stage.addActor(root);

        contentRegion = new Table();
        contentRegion.setTouchable(Touchable.childrenOnly);

        objectsPanel = new Table();
        objectsPanel.setBackground(theme.leftPanelBackground());
        objectsPanel.pad(UiTheme.SPACE_M, UiTheme.SPACE_S, UiTheme.SPACE_M, UiTheme.SPACE_S);
        objectsToggle = new PanelToggleButton(theme, false,
            () -> setObjectsPanelVisible(!objectsPanel.isVisible()));
        scheduleToggle = new PanelToggleButton(theme, false,
            () -> setSchedulePanelVisible(!rightPanelVisible));
        // The collapse toggle lives inside the inspector header, next to the
        // refresh action; collapsing swaps the whole panel for the bare button.
        schedulePanel.setCollapseButton(scheduleToggle);

        searchRow = new Table();
        searchRow.add(searchBar.getActor()).growX().height(PanelToggleButton.HEIGHT);
        searchToggleCell = searchRow.add((Actor) objectsToggle)
            .size(PanelToggleButton.WIDTH, PanelToggleButton.HEIGHT).fill().padLeft(UiTheme.SPACE_S);

        objectsPanel.add(searchRow).growX().padBottom(UiTheme.SPACE_S);
        objectsPanel.row();

        // Search results and the tree share the same bounded panel.
        Stack stack = new Stack();
        browserScroll = browserPanel.getActor();
        resultsScroll = new ContentScrollPane(resultsPanel.getActor(), theme.skin(), false);
        resultsScroll.setFadeScrollBars(false);
        stack.add(browserScroll);
        stack.add(resultsScroll);
        resultsScroll.setVisible(false);
        objectsPanel.add(stack).grow();

        objectsDock = new Table();
        objectsDock.setClip(true);
        objectsDock.add(objectsPanel).minWidth(0f).grow();
        objectsDock.add(new PanelResizeHandle(theme, true, () -> displayedObjectsWidth,
            value -> resizePanel(true, (float) value))).width(PanelResizeHandle.WIDTH).growY();
        scheduleDock = new Table();
        scheduleDock.setClip(true);
        scheduleDock.add(new PanelResizeHandle(theme, false, () -> displayedScheduleWidth,
            value -> resizePanel(false, (float) value))).width(PanelResizeHandle.WIDTH).growY();
        rightContentCell = scheduleDock.add(schedulePanel.getActor()).minWidth(0f).grow();

        workRegion = new Table();
        workRegion.setTouchable(Touchable.childrenOnly);
        floorSelector = new FloorSelector(theme, controller);
        workRegion.top().left();
        workRegion.add(floorSelector.getActor()).top().left().expandX().pad(UiTheme.SPACE_M);
        workRegion.row();
        workRegion.add().grow();
        objectsCell = contentRegion.add((Actor) objectsDock).width(PANEL_WIDTH).growY()
            .align(Align.topLeft);
        contentRegion.add(workRegion).grow();
        scheduleCell = contentRegion.add((Actor) scheduleDock).width(SCHEDULE_WIDTH)
            .growY().align(Align.topRight);

        root.add(topBar.getActor()).growX();
        root.row();
        root.add(contentRegion).grow();
        root.row();
        root.add(statusBar.getActor()).growX();

        stage.addActor(tooltip.getActor());
        setSchedulePanelVisible(false);

        controller.addStateListener(state -> {
            resultsPanel.update(state.searchResults());
            refreshSearchMode();
            topBar.setEditMode(state.editMode());
            statusBar.setMode(state.editMode() ? "Режим: редактор" : "Режим: обычный");
            updateSelectionStatus();
            updateRightPanel();
        });

        // Escape unfocuses text entry; the
        // camera controller still receives the unconsumed event afterwards and
        // clears the selection.
        stage.addListener(new InputListener() {
            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                if (keycode == Input.Keys.ESCAPE) {
                    contextMenu.hide();
                    stage.setKeyboardFocus(null);
                }
                return false;
            }

            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                // Clicking anywhere but the search field leaves it, so WASD
                // returns to the camera. The event is not consumed: the click
                // keeps working wherever it landed.
                if (stage.getKeyboardFocus() instanceof TextField) {
                    Actor hit = stage.hit(x, y, true);
                    if (!(hit instanceof TextField)) {
                        stage.setKeyboardFocus(null);
                    }
                }
                return contextMenu.touchDown(x, y, button);
            }

        });
        updateRightPanel();
        updateSelectionStatus();
    }

    /** Whether the selection-based room editor is active. */
    public boolean isEditMode() {
        return controller.getState().editMode();
    }

    /** Collapsed controls float over the scene without reserving a dock column. */
    private void setObjectsPanelVisible(boolean visible) {
        if (visible) {
            objectsCell.setActor(objectsDock).width(displayedObjectsWidth).height(0f).pad(0f);
            searchToggleCell.setActor(objectsToggle);
        } else {
            searchToggleCell.clearActor();
            objectsCell.clearActor().width(0f).height(0f).pad(0f);
            stage.addActor(objectsToggle);
        }
        objectsPanel.setVisible(visible);
        objectsPanel.setTouchable(visible ? Touchable.enabled : Touchable.disabled);
        objectsToggle.setPointsRight(!visible);
        topBar.setObjectsVisible(visible);
        layoutWorkspace();
    }

    private void setSchedulePanelVisible(boolean visible) {
        rightPanelVisible = visible;
        if (visible) {
            scheduleCell.setActor(scheduleDock).width(displayedScheduleWidth).height(0f).pad(0f);
            if (showingEditor) editorPanel.setCollapseButton(scheduleToggle);
            else schedulePanel.setCollapseButton(scheduleToggle);
        } else {
            scheduleCell.clearActor().width(0f).height(0f).pad(0f);
            stage.addActor(scheduleToggle);
        }
        schedulePanel.setVisible(visible && !showingEditor);
        editorPanel.setVisible(visible && showingEditor);
        scheduleToggle.setPointsRight(visible);
        topBar.setScheduleVisible(visible);
        layoutWorkspace();
        if (visible && !showingEditor) {
            schedulePanel.showForRoom(controller.findSpaceById(
                controller.getState().selectedRoomId()).orElse(null));
        }
    }

    private void updateRightPanel() {
        var state = controller.getState();
        boolean changedMode = showingEditor != state.editMode();
        boolean changedSelection = !editorSelection.equals(state.selectedRoomIds());
        if (changedMode) {
            if (state.editMode()) viewScheduleVisible = rightPanelVisible;
            showingEditor = state.editMode();
            contextMenu.hide();
            rightContentCell.setActor(showingEditor ? editorPanel.getActor() : schedulePanel.getActor());
            setSchedulePanelVisible(showingEditor || viewScheduleVisible);
        }
        if (showingEditor) {
            editorPanel.showSelection(controller.selectedSpaces(), manifestStore.catalog());
            if (changedSelection && !state.selectedRoomIds().isEmpty()) setSchedulePanelVisible(true);
        } else if (rightPanelVisible) {
            schedulePanel.showForRoom(controller.findSpaceById(state.selectedRoomId()).orElse(null));
        }
        editorSelection = state.selectedRoomIds();
    }

    /** Right-click remains a clipboard action; editing follows the selection. */
    public void showRoomContextMenu(int screenX, int screenY) {
        String hitbox = controller.hoveredHitbox();
        if (hitbox == null) return;
        Space space = controller.findSpaceByHitbox(hitbox).orElse(null);
        contextMenu.show(stage, screenX, screenY, java.util.List.of(new ContextMenu.Item("Копировать ID", () ->
            Gdx.app.getClipboard().setContents(space == null ? hitbox : space.id().value()))));
    }

    private void showRoomContextMenu(Space space, float stageX, float stageY) {
        contextMenu.show(stage, stageX, stageY, java.util.List.of(new ContextMenu.Item("Копировать ID", () ->
            Gdx.app.getClipboard().setContents(space.id().value()))));
    }

    private void onRoomsSaved(java.util.List<Space> spaces) throws IOException {
        String path = manifestStore.upsertAndSaveAll(spaces);
        controller.replaceCampus(manifestStore.campus());
        statusBar.setTransient("Сохранено объектов: " + spaces.size() + " · " + path);
    }

    private void saveManifest() {
        try {
            String path = manifestStore.save();
            statusBar.setTransient("Сохранено: " + path);
        } catch (Exception e) {
            Gdx.app.error("MapHud", "Failed to save manifest: " + e.getMessage(), e);
            statusBar.setTransient("Ошибка сохранения: " + e.getMessage());
        }
    }

    public Stage getStage() {
        return stage;
    }

    /** Whether a text field currently owns the keyboard (blocks camera WASD). */
    public boolean isTextFieldFocused() {
        return stage.getKeyboardFocus() instanceof TextField;
    }

    private void resizePanel(boolean objects, float requestedWidth) {
        float opposite = objects
            ? (rightPanelVisible ? displayedScheduleWidth : 0f)
            : (objectsPanel.isVisible() ? displayedObjectsWidth : 0f);
        float maximum = Math.max(0f, stage.getWidth() - opposite - reservedWorkWidth());
        float minimum = objects ? MIN_OBJECTS_WIDTH : MIN_SCHEDULE_WIDTH;
        float width = Math.max(minimum, Math.min(requestedWidth, maximum));
        // Start from both currently displayed widths, not the other dock's
        // unconstrained preference: dragging must follow the pointer on small windows.
        if (objects) {
            objectsWidth = width;
            if (rightPanelVisible) scheduleWidth = displayedScheduleWidth;
        } else {
            scheduleWidth = width;
            if (objectsPanel.isVisible()) objectsWidth = displayedObjectsWidth;
        }
        layoutWorkspace();
    }

    private float reservedWorkWidth() {
        float minimumDocks = (objectsPanel.isVisible() ? MIN_OBJECTS_WIDTH : 0f)
            + (rightPanelVisible ? MIN_SCHEDULE_WIDTH : 0f);
        return Math.min(MIN_WORK_WIDTH, Math.max(MIN_COMPACT_WORK_WIDTH, stage.getWidth() - minimumDocks));
    }

    /** Resolves dock widths before camera projection or input reads the layout. */
    public void layoutWorkspace() {
        float width = stage.getWidth();
        boolean objectsOpen = objectsPanel.isVisible();
        boolean scheduleOpen = rightPanelVisible;
        // A tiny window hides docks rather than crushing their controls or grips.
        if (objectsOpen && scheduleOpen && width < MIN_OBJECTS_WIDTH + MIN_SCHEDULE_WIDTH + MIN_COMPACT_WORK_WIDTH) {
            setSchedulePanelVisible(false);
            return;
        }
        if (objectsOpen && width < MIN_OBJECTS_WIDTH + MIN_COMPACT_WORK_WIDTH) {
            setObjectsPanelVisible(false);
            return;
        }
        if (scheduleOpen && width < MIN_SCHEDULE_WIDTH + MIN_COMPACT_WORK_WIDTH) {
            setSchedulePanelVisible(false);
            return;
        }
        float budget = Math.max(0f, width - reservedWorkWidth());
        float leftMin = objectsOpen ? MIN_OBJECTS_WIDTH : 0f;
        float rightMin = scheduleOpen ? MIN_SCHEDULE_WIDTH : 0f;
        float left = objectsOpen ? Math.max(leftMin, objectsWidth) : 0f;
        float right = scheduleOpen ? Math.max(rightMin, scheduleWidth) : 0f;
        if (left + right > budget) {
            float minima = leftMin + rightMin;
            float excess = left + right - minima;
            float scale = excess == 0f ? 0f : Math.max(0f, (budget - minima) / excess);
            left = leftMin + (left - leftMin) * scale;
            right = rightMin + (right - rightMin) * scale;
        }
        if (objectsOpen) objectsCell.width(left);
        if (scheduleOpen) scheduleCell.width(right);
        displayedObjectsWidth = left;
        displayedScheduleWidth = right;
        contentRegion.invalidateHierarchy();
        root.validate();
        contentRegion.validate();
        objectsDock.validate();
        objectsPanel.validate();
        searchRow.validate();
        scheduleDock.validate();
        ((Table) rightContentCell.getActor()).validate();
        float toggleY = stage.getHeight() - topChromeHeight() - UiTheme.SPACE_M - PanelToggleButton.HEIGHT;
        if (!objectsOpen) {
            objectsToggle.setBounds(UiTheme.SPACE_M, toggleY, PanelToggleButton.WIDTH, PanelToggleButton.HEIGHT);
        }
        if (!scheduleOpen) {
            scheduleToggle.setBounds(stage.getWidth() - UiTheme.SPACE_M - PanelToggleButton.WIDTH,
                toggleY, PanelToggleButton.WIDTH, PanelToggleButton.HEIGHT);
        }
    }

    /** Copies the central rectangle in logical GL coordinates (bottom-left origin). */
    public void updateWorkArea(WorkArea area) {
        layoutWorkspace();
        workRegion.localToStageCoordinates(coordinates.setZero());
        area.set(Math.round(coordinates.x), Math.round(coordinates.y),
            Math.max(1, Math.round(workRegion.getWidth())), Math.max(1, Math.round(workRegion.getHeight())));
    }

    /** UI overlays and docked regions must not receive 3D pointer interactions. */
    public boolean isPointerOverUi(int screenX, int screenY) {
        stage.screenToStageCoordinates(coordinates.set(screenX, screenY));
        return stage.hit(coordinates.x, coordinates.y, true) != null;
    }

    /** Advances UI once before deriving the scene viewport. */
    public void act(float delta) {
        layoutWorkspace();
        stage.act(delta);
        statusBar.act(delta);
    }

    /** Draws over the whole window after the central 3D pass. */
    public void draw() {
        updateHoverInfo();
        stage.getViewport().apply();
        stage.draw();
    }

    /**
     * Polls the hovered room once per frame: the floating tooltip next to the
     * cursor describes the hover. The status bar independently retains the selection.
     */
    private void updateHoverInfo() {
        String hitbox = controller.hoveredHitbox();
        Space space = controller.findSpaceByHitbox(hitbox).orElse(null);
        tooltip.update(hitbox, space);
    }

    private void updateSelectionStatus() {
        var selected = controller.selectedSpaces();
        var floors = selected.stream().map(space -> space.floorId().value()).distinct().sorted().toList();
        String floor = controller.getState().selectedFloorId();
        String floorText = floor != null ? "Этаж " + floor : floors.size() > 1
            ? "Этажи " + String.join(", ", floors) : "Все этажи";
        String roomText = selected.isEmpty() ? "Аудитория не выбрана" : selected.size() == 1
            ? selected.get(0).displayName() : "Выбрано объектов: " + selected.size();
        statusBar.setHint(floorText + " · " + roomText);
    }

    /** Height of the menu bar + toolbar band at the top of the window; the 3D
     *  work area starts right under it (read by the game's render loop). */
    public float topChromeHeight() {
        return topBar.getActor().getHeight();
    }

    /** Height of the status bar band at the bottom of the window. */
    public float bottomChromeHeight() {
        return statusBar.getActor().getHeight();
    }

    public void resize(int width, int height) {
        stage.getViewport().update(width, height, true);
        layoutWorkspace();
    }

    private void refreshSearchMode() {
        boolean searching = !searchBar.text().isBlank();
        resultsScroll.setVisible(searching);
        browserScroll.setVisible(!searching);
    }

    @Override
    public void dispose() {
        stage.dispose();
    }
}

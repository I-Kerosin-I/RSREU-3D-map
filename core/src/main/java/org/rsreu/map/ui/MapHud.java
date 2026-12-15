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

import org.rsreu.map.application.usecase.SaveRoomsUseCase;
import org.rsreu.map.controller.MapController;
import org.rsreu.map.content.ManifestStore;
import org.rsreu.map.domain.campus.Space;
import org.rsreu.map.input.WorkArea;
import org.rsreu.map.schedule.RsreuScheduleService;
import org.rsreu.map.schedule.ScheduleRoomResolver;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Корневой контейнер интерфейса: владеет {@link Stage} Scene2D, собирает стандартные
 * панели (верхнее меню, нижнюю строку состояния) и закреплённые боковые панели
 * (поиск и дерево категорий слева, сведения об аудитории с расписанием справа),
 * подсказку при наведении и элементы редактора аудиторий; передаёт состояние
 * приложения компонентам. Виджеты взаимодействуют только с {@link MapController},
 * не обращаясь к 3D-сцене.
 * <p>
 * Верхняя и нижняя полосы интерфейса находятся вне области 3D-сцены:
 * цикл отрисовки игры читает {@link #topChromeHeight()} и {@link #bottomChromeHeight()},
 * чтобы удерживать область вывода GL и камеру в прямоугольнике между ними.
 * Боковые панели закреплены у краёв этой области и отделены от 3D-сцены тонкой границей.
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
    private final SaveRoomsUseCase saveRooms;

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


    public MapHud(UiTheme theme, MapController controller,
                  ManifestStore manifestStore, ManifestFileDialog manifestFiles) {
        this.controller = controller;
        this.manifestStore = manifestStore;
        this.saveRooms = new SaveRoomsUseCase(manifestStore);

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
        // Щелчок правой кнопкой по строке аудитории в дереве: то же контекстное меню,
        // что и у 3D-аудитории, но только в режиме редактирования.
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
            public void onChooseManifest(ManifestFileDialog.Operation operation) {
                manifestFiles.choose(operation, file -> transferManifest(operation, file));
            }

            @Override
            public void onExit() {
                Gdx.app.exit();
            }
        });
        statusBar = new StatusBar(theme);
        // Инициализируем меню режима до первого изменения состояния.
        topBar.setEditMode(controller.getState().editMode());

        root = new Table();
        root.setFillParent(true);
        // Только центральная рабочая область пропускает щелчки; закреплённые панели относятся к интерфейсу.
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
        // Кнопка сворачивания находится в заголовке сведений рядом с обновлением;
        // при сворачивании вся панель заменяется отдельной кнопкой.
        schedulePanel.setCollapseButton(scheduleToggle);

        searchRow = new Table();
        searchRow.add(searchBar.getActor()).growX().height(PanelToggleButton.HEIGHT);
        searchToggleCell = searchRow.add((Actor) objectsToggle)
            .size(PanelToggleButton.WIDTH, PanelToggleButton.HEIGHT).fill().padLeft(UiTheme.SPACE_S);

        objectsPanel.add(searchRow).growX().padBottom(UiTheme.SPACE_S);
        objectsPanel.row();

        // Результаты поиска и дерево используют одну панель с ограниченными размерами.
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

        // Escape снимает фокус с поля ввода; затем контроллер камеры
        // получает непоглощённое событие и сбрасывает выбор.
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
                // Щелчок вне поля поиска снимает с него фокус, возвращая WASD камере.
                // Событие не поглощается: щелчок продолжает действовать в месте попадания.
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

    /** Активен ли редактор выбранных аудиторий. */
    public boolean isEditMode() {
        return controller.getState().editMode();
    }

    /** Свёрнутые элементы управления находятся поверх сцены, не занимая столбец панели. */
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

    /** Правая кнопка остаётся действием буфера обмена; редактирование следует за выбором. */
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

    private void onRoomsSaved(SaveRoomsUseCase.Request request) throws IOException {
        var result = saveRooms.execute(request);
        controller.replaceCampus(result.campus());
        statusBar.setTransient("Сохранено объектов: " + result.changedCount() + " · " + result.path());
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

    private void transferManifest(ManifestFileDialog.Operation operation, Path file) {
        boolean importing = operation == ManifestFileDialog.Operation.IMPORT;
        try {
            if (importing) manifestStore.importFrom(file);
            else manifestStore.exportTo(file);
        } catch (IOException | RuntimeException e) {
            Gdx.app.error("MapHud", "Manifest " + operation + " failed: " + file, e);
            statusBar.setTransient(importing
                ? "Не удалось импортировать манифест. Проверьте формат файла и права доступа."
                : "Не удалось экспортировать манифест. Проверьте права на запись.");
            return;
        }
        if (importing) controller.importCampus(manifestStore.campus());
        statusBar.setTransient((importing ? "Манифест импортирован: " : "Манифест экспортирован: ") + file.getFileName());
    }

    public Stage getStage() {
        return stage;
    }

    /** Захватило ли поле ввода клавиатуру (блокирует WASD камеры). */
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
        // Начинаем с текущей отображаемой ширины обеих панелей, а не свободно заданной
        // желаемой ширины соседней: на маленьких окнах перетаскивание должно следовать за указателем.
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

    /** Определяет ширины панелей до чтения компоновки проекцией камеры или обработчиком ввода. */
    public void layoutWorkspace() {
        float width = stage.getWidth();
        boolean objectsOpen = objectsPanel.isVisible();
        boolean scheduleOpen = rightPanelVisible;
        // В очень маленьком окне скрываем панели, чтобы не сжимать их элементы управления и ручки изменения размера.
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
        // При свёрнутой панели оставляем над этажами место для кнопки её раскрытия.
        workRegion.getCell(floorSelector.getActor()).padTop(UiTheme.SPACE_M
            + (objectsOpen ? 0f : PanelToggleButton.HEIGHT + UiTheme.SPACE_S));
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

    /** Копирует центральный прямоугольник в логических координатах GL (начало снизу слева). */
    public void updateWorkArea(WorkArea area) {
        layoutWorkspace();
        workRegion.localToStageCoordinates(coordinates.setZero());
        area.set(Math.round(coordinates.x), Math.round(coordinates.y),
            Math.max(1, Math.round(workRegion.getWidth())), Math.max(1, Math.round(workRegion.getHeight())));
    }

    /** Наложения интерфейса и закреплённые области не должны получать взаимодействия указателя с 3D-сценой. */
    public boolean isPointerOverUi(int screenX, int screenY) {
        stage.screenToStageCoordinates(coordinates.set(screenX, screenY));
        return stage.hit(coordinates.x, coordinates.y, true) != null;
    }

    /** Обновляет интерфейс один раз до вычисления области вывода сцены. */
    public void act(float delta) {
        layoutWorkspace();
        stage.act(delta);
        statusBar.act(delta);
    }

    /** Рисует поверх всего окна после центрального 3D-прохода. */
    public void draw() {
        updateHoverInfo();
        stage.getViewport().apply();
        stage.draw();
    }

    /**
     * Опрашивает аудиторию под курсором раз за кадр: всплывающая подсказка рядом
     * с курсором описывает наведение. Строка состояния независимо сохраняет выбор.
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

    /**
     * Высота полосы меню и инструментов сверху окна; область 3D-сцены
     * начинается сразу под ней (читается циклом отрисовки игры).
     */
    public float topChromeHeight() {
        return topBar.getActor().getHeight();
    }

    /** Высота полосы состояния внизу окна. */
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

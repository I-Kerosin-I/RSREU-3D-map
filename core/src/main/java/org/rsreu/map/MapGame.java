package org.rsreu.map;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.BufferUtils;
import net.mgsx.gltf.scene3d.scene.Scene;
import org.rsreu.map.application.usecase.FindRoomsUseCase;
import org.rsreu.map.controller.MapController;
import org.rsreu.map.content.InMemoryCampusRepository;
import org.rsreu.map.content.ManifestStore;
import org.rsreu.map.domain.campus.Campus;
import org.rsreu.map.input.CameraInputController;
import org.rsreu.map.input.RoomPicker;
import org.rsreu.map.input.TouchMapInput;
import org.rsreu.map.input.WorkArea;
import org.rsreu.map.render.BuildingRenderableSorter;
import org.rsreu.map.render.BuildingSceneManager;
import org.rsreu.map.render.EdgeHighlighter;
import org.rsreu.map.render.RoomHighlighter;
import org.rsreu.map.render.RoomMaterialManager;
import org.rsreu.map.render.SceneLoader;
import org.rsreu.map.ui.MapHud;
import org.rsreu.map.ui.UiTheme;

import java.nio.IntBuffer;
import java.util.List;

/**
 * Основное приложение libGDX
 */
public class MapGame extends ApplicationAdapter {

    /** Платформенный интерфейс принимает команды карты в потоке libGDX. */
    public interface TouchUi {
        void attach(MapController controller, Runnable overview);
    }

    private final TouchUi touchUi;
    private TouchMapInput touchInput;
    private final BoundingBox sceneBounds = new BoundingBox();

    public MapGame() {
        this(null);
    }

    public MapGame(TouchUi touchUi) {
        this.touchUi = touchUi;
    }

    private static final String MODEL_PATH = "models/MainCampus.glb";

    /** Цвет каркаса рёбер, наложенного на поверхность здания. */
    private static final Color EDGE_ACCENT_COLOR = new Color(0x2f6db2);

    /**
     * Смещение глубины заполненной геометрии. Каркас рёбер точно компланарен
     * поверхности здания, поэтому оба дают одинаковую глубину и конкурируют
     * за буфер глубины. Полигональное смещение действует только на заполненные
     * треугольники, но не на линии, поэтому положительное смещение отодвигает стены
     * и позволяет отрисовать рёбра поверх них.
     * <p>
     * Коэффициент factor намеренно равен нулю: он масштабируется с наклоном глубины
     * треугольника, что для крупных треугольников здания, видимых почти с ребра,
     * слишком сильно отодвинуло бы стены и позволило каркасу просвечивать сквозь них.
     * Постоянного смещения units достаточно для разрешения точного совпадения глубин.
     * <p>
     * К линиям полигональное смещение не применяется, поэтому оставшееся субпиксельное
     * расхождение глубин устраняется в {@link org.rsreu.map.render.BuildingShaderProvider}:
     * только вершинный шейдер линий немного сдвигает clip-Z к камере в заданных пределах.
     */
    private static final float POLYGON_OFFSET_FACTOR = 0f;
    private static final float POLYGON_OFFSET_UNITS = 2f;

    private PerspectiveCamera camera;
    private CameraInputController cameraController;
    private BuildingSceneManager sceneManager;

    /**
     * Область 3D-сцены внутри окна (координаты GL): окно без стандартных полос
     * интерфейса. Совместно используется кодом выбора и пересчитывается каждый кадр.
     */
    private final WorkArea workArea = new WorkArea();
    /** Порядок наложения прозрачных групп здания. */
    private BuildingRenderableSorter renderSorter;

    private SceneLoader sceneLoader;
    private Array<Scene> loadedScenes;

    /** Анимирует переходы непрозрачности этажей и аудиторий загруженной сцены. */
    private RoomMaterialManager roomMaterials;

    /** Выбор хитбоксов загруженной сцены лучом; передаёт результат контроллеру подсветки. */
    private RoomPicker roomPicker;
    /** Отслеживает аудиторию под курсором и зафиксированный (выбранный) этаж. */
    private RoomHighlighter roomHighlighter;

    /** Посредник состояния приложения для команд интерфейса и 3D-сцены. */
    private MapController mapController;

    /** Хранит исходное дерево манифеста; редактор аудиторий сохраняет изменения через него. */
    private ManifestStore manifestStore;

    /** Наложение Scene2D: боковая панель, поиск, дерево категорий, подсказка при наведении. */
    private UiTheme uiTheme;
    private MapHud hud;

    /** Расстояние до центра вращения, устанавливаемое при перелёте к выбранной аудитории. */
    private static final float FLY_ORBIT_DISTANCE = 4f;

    @Override
    public void create() {
        Gdx.app.log("MapGame", "Creating RSREU 3D Map application");

        // Настраиваем камеру.
        camera = new PerspectiveCamera(60f, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        camera.position.set(0f, 0.6f, 5f);
        camera.lookAt(0f, 0f, 0f);
        camera.near = 0.1f;
        camera.far = 1000f;

        // Настраиваем контроллер камеры для перетаскивания мышью и WASD.
        cameraController = new CameraInputController(workArea);
        cameraController.setCamera(camera);

        // PBR-отрисовка с отдельным проходом глубины ближайшей поверхности оболочки.
        renderSorter = new BuildingRenderableSorter();
        sceneManager = new BuildingSceneManager(renderSorter);
        sceneManager.setCamera(camera);

        // Задаём фоновое освещение.
        sceneManager.setAmbientLight(0.8f);

        // Добавляем направленный свет.
        sceneManager.environment.add(new com.badlogic.gdx.graphics.g3d.environment.DirectionalLight()
            .set(Color.WHITE, -1f, -1f, -1f));

        loadedScenes = new Array<>();

        logFramebuffer();

        // Инициализируем загрузчик сцены.
        sceneLoader = new SceneLoader();

        // Загружаем модель кампуса.
        loadScene(MODEL_PATH);

        // Данные приложения и посредник между интерфейсом и 3D-сценой.
        InMemoryCampusRepository repository = new InMemoryCampusRepository(loadCampus());
        mapController = new MapController(new FindRoomsUseCase(repository), repository);
        mapController.setMapActions(new MapController.MapActions() {
            @Override
            public void focusRoom(String hitboxNodeName) {
                if (roomHighlighter != null) {
                    roomHighlighter.selectRoom(hitboxNodeName);
                }
                flyCameraTo(hitboxNodeName);
            }

            @Override
            public void focusCategory(List<String> hitboxNodeNames) {
                if (roomHighlighter != null) {
                    roomHighlighter.showCategory(hitboxNodeNames);
                }
            }

            @Override
            public void focusSelection(List<String> hitboxNodeNames) {
                if (roomHighlighter != null) roomHighlighter.selectRooms(hitboxNodeNames);
            }

            @Override
            public void focusFloor(String floorId) {
                if (roomHighlighter != null) roomHighlighter.selectFloor("floor" + floorId);
            }

            @Override
            public void clearFocus() {
                if (roomHighlighter != null) {
                    roomHighlighter.clearSelection();
                }
            }
        });
        mapController.setHoveredHitboxSupplier(
            () -> roomHighlighter == null ? null : roomHighlighter.hoveredHitbox());
        // Сброс выбора в сцене (Escape, щелчок) должен сбросить выбор в интерфейсе.
        if (roomHighlighter != null) {
            roomHighlighter.setSelectionClearedCallback(() -> mapController.sceneSelectionCleared());
            // Щелчок по аудитории в сцене выбирает её так же, как щелчок в дереве:
            // контроллер публикует состояние, которое выделяет аудиторию,
            // синхронизирует дерево объектов и перемещает камеру.
            roomHighlighter.setRoomClickedHandler((hitbox, additive) -> {
                var space = mapController.findSpaceByHitbox(hitbox);
                if (space.isPresent()) {
                    mapController.selectObject(space.get(), additive);
                    return true;
                }
                if (mapController.getState().editMode()) {
                    String floor = roomPicker.floorOf(hitbox);
                    mapController.selectUnregisteredObject(hitbox, floor == null ? null : floor.replaceFirst("floor", ""), additive);
                    return true;
                }
                String floor = roomPicker.floorOf(hitbox);
                if (floor != null) {
                    mapController.selectFloor(floor.replaceFirst("floor", ""));
                    return true;
                }
                return false;
            });
        }

        if (touchUi != null) {
            updateWorkAreaViewport();
            touchInput = new TouchMapInput(cameraController, Gdx.graphics.getDensity());
            Gdx.input.setInputProcessor(touchInput);
            showOverview();
            touchUi.attach(mapController, this::showOverview);
        } else {
            createDesktopHud();
        }
        Gdx.app.log("MapGame", "Application created successfully");
    }

    private void showOverview() {
        mapController.clearSelection();
        touchInput.reset();
        cameraController.frame(sceneBounds);
    }

    private void createDesktopHud() {
        // Наложение интерфейса; сцена Scene2D обрабатывает ввод раньше контроллера камеры.
        // Преобразователь идентификаторов этажей переводит имя узла хитбокса ("floor2")
        // в идентификатор этажа из манифеста ("2") для заполнения редактора аудиторий.
        uiTheme = new UiTheme();
        hud = new MapHud(uiTheme, mapController, manifestStore, hitboxNodeName -> {
            String floorNodeName = roomPicker == null ? null : roomPicker.floorOf(hitboxNodeName);
            return floorNodeName == null ? null : floorNodeName.replaceFirst("floor", "");
        });
        cameraController.setKeyboardBlockedSupplier(hud::isTextFieldFocused);
        cameraController.setEditModeSupplier(hud::isEditMode);
        cameraController.setPointerBlockedPredicate(hud::isPointerOverUi);
        Gdx.input.setInputProcessor(new InputMultiplexer(hud.getStage(), cameraController));
        updateWorkAreaViewport();
    }

    /**
     * Загружает манифест в {@link ManifestStore}: исходное дерево остаётся доступным
     * редактору аудиторий, а разобранный кампус используется интерфейсом. При отсутствии
     * или повреждении манифеста создаётся пустой кампус: карта продолжает отображаться,
     * но интерфейсу нечего показывать в качестве метаданных.
     */
    private Campus loadCampus() {
        try {
            manifestStore = new ManifestStore();
            manifestStore.load();
            return manifestStore.campus();
        } catch (Exception e) {
            Gdx.app.error("MapGame", "Manifest unavailable, continuing without room metadata: " + e.getMessage(), e);
            manifestStore = new ManifestStore();
            return new Campus(List.of());
        }
    }

    /** Наводит орбитальную камеру на центр хитбокса аудитории, если он известен. */
    private void flyCameraTo(String hitboxNodeName) {
        if (roomPicker == null || camera == null) {
            return;
        }
        BoundingBox bounds = roomPicker.boundsOf(hitboxNodeName);
        if (bounds == null) {
            return;
        }
        cameraController.flyTo(bounds.getCenter(new Vector3()), touchUi == null ? FLY_ORBIT_DISTANCE : 2.4f);
    }

    /**
     * Сообщает фактические параметры, предоставленные драйвером. Буфер кадра,
     * незаметно созданный без мультисэмплинга, внешне не отличается по настройкам
     * от ожидаемого, поэтому лучше запросить параметры, чем искать причину зубчатых краёв.
     */
private void logFramebuffer() {
        IntBuffer params = BufferUtils.newIntBuffer(1);

        Gdx.gl.glGetIntegerv(GL20.GL_SAMPLES, params);
        int samples = params.get(0);

        params.position(0);
        Gdx.gl.glGetIntegerv(GL20.GL_DEPTH_BITS, params);
        int depthBits = params.get(0);

        Gdx.app.log("MapGame", "Framebuffer: samples=" + samples + " depthBits=" + depthBits);
        if (samples < 2) {
            Gdx.app.error("MapGame", "No multisampling active, edges will be aliased");
        }
    }

    /** Удерживает проекцию, выбор и GL-отрисовку в пределах центральной рабочей области. */
    private void updateWorkAreaViewport() {
        if (hud != null) hud.updateWorkArea(workArea);
        else workArea.set(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        camera.viewportWidth = workArea.width;
        camera.viewportHeight = workArea.height;
        camera.update();
        com.badlogic.gdx.graphics.glutils.HdpiUtils.glViewport(
            workArea.x, workArea.y, workArea.width, workArea.height);
    }

    private void loadScene(String modelPath) {
        try {
            Scene scene = sceneLoader.loadScene(modelPath);

            if (scene == null) {
                Gdx.app.error("MapGame", "Could not load model: " + modelPath);
                return;
            }

            // Добавляем сцену в SceneManager (её источники света автоматически добавляются в окружение).
            sceneManager.addScene(scene, true);
            loadedScenes.add(scene);
            Gdx.app.log("MapGame", "Successfully loaded and added scene: " + modelPath);

            styleEdges(scene);

            // Интерактивная изоляция этажей и подсветка аудиторий.
            roomMaterials = new RoomMaterialManager(scene.modelInstance, renderSorter);
            if (touchUi != null) scene.modelInstance.calculateBoundingBox(sceneBounds);
            sceneManager.setRenderPasses(roomMaterials.renderPasses());
            roomPicker = new RoomPicker(scene.modelInstance.nodes);
            roomHighlighter = new RoomHighlighter(camera, workArea, roomPicker, roomMaterials);
            cameraController.setRoomHighlighter(roomHighlighter);
        } catch (Exception e) {
            Gdx.app.error("MapGame", "Could not load " + modelPath + ": " + e.getMessage(), e);
        }
    }

    /**
     * Окрашивает линейные примитивы сцены, образующие каркас рёбер.
     */
    private void styleEdges(Scene scene) {
        if (scene.modelInstance == null) {
            Gdx.app.error("MapGame", "modelInstance is null, edges left unstyled");
            return;
        }

        int lineParts = EdgeHighlighter.countLineParts(scene.modelInstance);
        int recolored = EdgeHighlighter.applyAccentColor(scene.modelInstance, EDGE_ACCENT_COLOR);

        Gdx.app.log("MapGame", "Edge wireframe: " + lineParts + " line part(s), "
            + recolored + " recolored with " + EDGE_ACCENT_COLOR);
    }

    @Override
    public void render() {
        // Размещаем закреплённые панели до расчёта проекции и границ ввода.
        if (hud != null) hud.act(Gdx.graphics.getDeltaTime());
        updateWorkAreaViewport();

        // Обновляем камеру на основе ввода.
        cameraController.update();
        if (touchUi == null) cameraController.updatePointerState();

        // Обновляем анимацию непрозрачности этажей / аудиторий и подсветки.
        if (roomMaterials != null) {
            roomMaterials.update(Gdx.graphics.getDeltaTime());
        }

        // Очищаем экран (затем полосы по краям перекрывает непрозрачный интерфейс).
        // Цвет соответствует фону палитры интерфейса (UiTheme.APP_BG).
        Gdx.gl.glClearColor(0x17 / 255f, 0x1B / 255f, 0x24 / 255f, 1f);
        Gdx.gl.glColorMask(true, true, true, true);
        Gdx.gl.glDepthMask(true);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);

        // Обновляем камеру.
        camera.update();

        // Обновляем SceneManager (анимации, свет и т. д.).
        sceneManager.update(Gdx.graphics.getDeltaTime());

        // Отрисовываем всё (тени, отражения, цвета).
        Gdx.gl.glEnable(GL20.GL_POLYGON_OFFSET_FILL);
        Gdx.gl.glPolygonOffset(POLYGON_OFFSET_FACTOR, POLYGON_OFFSET_UNITS);

        try {
            sceneManager.render();
        } finally {
            Gdx.gl.glDisable(GL20.GL_POLYGON_OFFSET_FILL);
        }

        // Наложение интерфейса поверх 3D-сцены.
        if (hud != null) {
            hud.draw();
        }
    }

    @Override
    public void resize(int width, int height) {
        // Геометрия камеры и области вывода GL пересчитывается по высоте полос интерфейса
        // каждый кадр в render(); здесь пересчитывается только компоновка интерфейса.
        if (hud != null) hud.resize(width, height);
        if (camera != null) updateWorkAreaViewport();
        if (touchInput != null && mapController.getState().selectedRoomId() == null) {
            touchInput.reset();
            cameraController.frame(sceneBounds);
        }
    }

    @Override
    public void pause() {
        if (touchInput != null) touchInput.reset();
    }

    @Override
    public void dispose() {
        if (hud != null) {
            hud.dispose();
        }
        if (uiTheme != null) {
            uiTheme.dispose();
        }
        if (sceneManager != null) {
            sceneManager.dispose();
        }
        if (sceneLoader != null) {
            sceneLoader.dispose();
        }
    }
}

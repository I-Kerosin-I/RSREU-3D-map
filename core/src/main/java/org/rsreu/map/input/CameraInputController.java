package org.rsreu.map.input;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.TimeUtils;
import org.rsreu.map.render.RoomHighlighter;

import java.util.function.BooleanSupplier;
import java.util.function.BiPredicate;

/**
 * Контроллер орбитальной камеры.
 *
 * <p>Левая кнопка мыши перемещает камеру и центр вращения в горизонтальной
 * плоскости (XZ). Правая кнопка вращает камеру вокруг центра, расположенного
 * на расстоянии {@link #orbitDistance} перед камерой. Колесо мыши приближает
 * камеру к этому центру или отдаляет от него.
 *
 * <p>Ориентация камеры хранится в одном кватернионе. Каждый шаг вращения
 * состоит ровно из двух поворотов: вокруг мировой вертикали и вокруг собственной
 * правой оси камеры, которая всегда горизонтальна. Поворот вокруг оси взгляда
 * не применяется, поэтому крен не накапливается и камера всегда сохраняет
 * выравнивание относительно мировой вертикали.
 *
 * <p>Все движения обладают небольшой инерцией: после отпускания мыши вращение
 * и перемещение продолжаются с экспоненциально затухающей скоростью, колесо
 * задаёт целевое расстояние, к которому камера плавно приближается, а движение
 * WASD мягко ускоряется и тормозит. Нажатие любой кнопки мыши сразу останавливает инерцию.
 */
public class CameraInputController extends InputAdapter {

    private static final float ROTATION_SPEED = 0.3f;  // градусы на пиксель
    private static final float PAN_SPEED = 0.001f;     // доля расстояния до центра вращения на пиксель
    private static final float KEY_MOVE_SPEED = 5f;    // единицы в секунду
    private static final float ZOOM_STEP = 1.1f;       // множитель расстояния до центра вращения на шаг прокрутки
    private static final float MIN_PITCH = -85f;
    private static final float MAX_PITCH = 85f;

    private static final float MIN_ORBIT_DISTANCE = 1f;
    private static final float MAX_ORBIT_DISTANCE = 30f;

    /** Верхняя граница времени кадра для движения камеры; защищает от рывков при задержках. */
    private static final float MAX_FRAME_DELTA = 0.05f;
    /** Максимальный интервал между событиями перетаскивания для оценки скорости, в секундах. */
    private static final float MAX_EVENT_DELTA = 0.1f;
    /** Сглаживание оценки скорости перетаскивания, 1/с. */
    private static final float DRAG_VELOCITY_SMOOTHING = 20f;
    /** Экспоненциальное затухание инерции вращения и перемещения после отпускания мыши, 1/с. */
    private static final float ORBIT_DECAY = 4.5f;
    private static final float PAN_DECAY = 4.5f;
    /** Скорость приближения расстояния до центра вращения к целевому значению масштаба, 1/с. */
    private static final float ZOOM_RATE = 9f;
    /** Скорость приближения центра вращения к целевой точке перелёта, 1/с. */
    private static final float FLY_RATE = 5f;
    /** Скорость приближения скорости WASD к значению, заданному нажатыми клавишами, 1/с. */
    private static final float KEY_RATE = 9f;
    /** Порог простоя указателя перед отпусканием, после которого инерция не применяется, в секундах. */
    private static final float GLIDE_IDLE_MAX = 0.1f;
    /** Скорости ниже этих значений обнуляются. */
    private static final float ORBIT_VELOCITY_EPSILON = 1f;   // градусы в секунду
    private static final float PAN_VELOCITY_EPSILON = 0.05f;  // мировые единицы в секунду
    private static final float ZOOM_EPSILON = 0.005f;         // мировые единицы
    private static final float FLY_EPSILON = 0.01f;           // мировые единицы

    private static final float NANOS_TO_SECONDS = 1e-9f;

    /** Квадрат смещения при перетаскивании, ниже которого левый щелчок считается выбором. */
    private static final float CLICK_DIST_SQ = 9f;

    /** Расстояние от камеры до центра вращения в мировых единицах. */
    private float orbitDistance = 5f;

    /** Целевое расстояние масштаба, к которому плавно приближается камера. */
    private float targetOrbitDistance = 5f;

    /** Приближается ли центр вращения плавно к целевой точке перелёта. */
    private boolean flying;
    /** Точка в мировых координатах, к которой приближается центр вращения при {@link #flying}. */
    private final Vector3 flyTarget = new Vector3();

    private static final Vector3 LOCAL_FORWARD = new Vector3(0f, 0f, -1f);
    private static final Vector3 LOCAL_UP = new Vector3(0f, 1f, 0f);
    private static final Vector3 LOCAL_RIGHT = new Vector3(1f, 0f, 0f);

    private PerspectiveCamera camera;

    /** Область 3D-сцены внутри окна; относительно неё строятся лучи выбора. */
    private final WorkArea workArea;

    /** Контроллер взаимодействия с аудиториями, подключаемый игрой. */
    private RoomHighlighter roomHighlighter;

    /** Сообщает, захватил ли интерфейс клавиатуру (поле ввода в фокусе). */
    private BooleanSupplier keyboardBlocked = () -> false;
    private BiPredicate<Integer, Integer> pointerBlocked = (x, y) -> false;
    private int gesturePointer = -1;
    private int gestureButton = -1;

    /** Сообщает, могут ли щелчки с Ctrl расширять выбор в редакторе. */
    private BooleanSupplier editModeSupplier = () -> false;

    private float dragMovedSq;

    /** Ориентация камеры, по построению исключающая крен. */
    private final Quaternion orientation = new Quaternion();
    private final Quaternion yawStep = new Quaternion();
    private final Quaternion pitchStep = new Quaternion();
    private final Quaternion worldPitchStep = new Quaternion();
    private final Quaternion previous = new Quaternion();

    /** Точка вращения камеры в мировых координатах. */
    private final Vector3 pivot = new Vector3();

    private final Vector3 tmpDirection = new Vector3();
    private final Vector3 tmpRight = new Vector3();
    private final Vector3 tmpMove = new Vector3();

    private boolean panning;
    private boolean orbiting;
    private int lastX;
    private int lastY;

    /** Инерция вращения: угловая скорость в градусах в секунду. */
    private float yawVelocity;
    private float pitchVelocity;
    /** Инерция перемещения в горизонтальной плоскости, мировые единицы в секунду. */
    private final Vector3 panVelocity = new Vector3();
    /** Текущая скорость WASD в горизонтальной плоскости, мировые единицы в секунду. */
    private final Vector3 keyVelocity = new Vector3();
    /** Время последнего события перетаскивания для оценки скорости. */
    private long lastDragNanos;

    private boolean keyW;
    private boolean keyA;
    private boolean keyS;
    private boolean keyD;

    /**
     * @param workArea прямоугольная область 3D-сцены внутри окна; игра
     *                 синхронизирует её с панелями интерфейса каждый кадр
     */
    public CameraInputController(WorkArea workArea) {
        super();
        this.workArea = workArea;
    }

    public void setCamera(PerspectiveCamera camera) {
        this.camera = camera;
        readOrientationFromCamera();
    }

    /**
     * Подключает контроллер взаимодействия с аудиториями. Контроллер камеры передаёт ему
     * движения мыши, щелчки выбора и Escape.
     */
    public void setRoomHighlighter(RoomHighlighter roomHighlighter) {
        this.roomHighlighter = roomHighlighter;
    }

    /** Вписывает все восемь углов здания в портретную или альбомную проекцию. */
    public void frame(BoundingBox bounds) {
        if (!bounds.isValid() || camera.viewportWidth <= 0 || camera.viewportHeight <= 0) return;
        beginTouch();
        bounds.getCenter(pivot);
        if (camera.viewportHeight > camera.viewportWidth * 1.15f) {
            camera.direction.set(-1f, -2.05f, -0.18f).nor();
        } else {
            camera.direction.set(-0.25f, -0.85f, -1f).nor();
        }
        camera.up.set(Vector3.Y);
        camera.normalizeUp();
        readOrientationFromCamera();
        Vector3 right = new Vector3(camera.direction).crs(camera.up);
        float tanY = (float) Math.tan(Math.toRadians(camera.fieldOfView * 0.5));
        float tanX = tanY * camera.viewportWidth / camera.viewportHeight;
        float distance = MIN_ORBIT_DISTANCE;
        for (int i = 0; i < 8; i++) {
            Vector3 corner = tmpMove.set((i & 1) == 0 ? bounds.min.x : bounds.max.x,
                (i & 2) == 0 ? bounds.min.y : bounds.max.y, (i & 4) == 0 ? bounds.min.z : bounds.max.z).sub(pivot);
            float span = Math.max(Math.abs(corner.dot(right)) / tanX, Math.abs(corner.dot(camera.up)) / tanY);
            distance = Math.max(distance, span * 1.08f - corner.dot(camera.direction));
        }
        orbitDistance = targetOrbitDistance = distance;
        camera.position.set(pivot).mulAdd(camera.direction, -distance);
        camera.update();
    }

    void beginTouch() {
        cancelGesture();
        flying = false;
        readOrientationFromCamera();
        updatePivot();
    }

    void tap(int x, int y) {
        if (roomHighlighter != null) roomHighlighter.onClick(x, y);
    }

    void rotateTouch(float dx, float dy) {
        orbit(-dx * ROTATION_SPEED, -dy * ROTATION_SPEED);
    }

    void transformTouch(float dx, float dy, float distanceRatio) {
        float units = 2f * orbitDistance * (float) Math.tan(Math.toRadians(camera.fieldOfView * 0.5))
            / camera.viewportHeight;
        tmpRight.set(camera.direction).crs(camera.up).nor();
        moveCameraAndPivot(tmpMove.set(tmpRight).scl(-dx * units).mulAdd(camera.up, dy * units));
        targetOrbitDistance = clamp(targetOrbitDistance * distanceRatio, MIN_ORBIT_DISTANCE, MAX_ORBIT_DISTANCE);
    }

    /**
     * Подключает предикат, сообщающий, захвачен ли ввод с клавиатуры интерфейсом
     * (например, поисковое поле в фокусе). Пока он возвращает {@code true},
     * клавиши WASD не передаются для движения камеры.
     */
    public void setKeyboardBlockedSupplier(BooleanSupplier blocked) {
        this.keyboardBlocked = blocked == null ? () -> false : blocked;
    }

    public void setPointerBlockedPredicate(BiPredicate<Integer, Integer> blocked) {
        pointerBlocked = blocked == null ? (x, y) -> false : blocked;
    }

    private boolean acceptsPointer(int x, int y) {
        return workArea.containsScreen(x, y, Gdx.graphics.getHeight()) && !pointerBlocked.test(x, y);
    }

    private void cancelGesture() {
        gesturePointer = -1;
        gestureButton = -1;
        panning = false;
        orbiting = false;
        yawVelocity = 0f;
        pitchVelocity = 0f;
        panVelocity.setZero();
    }

    /** Уточняет наведение, даже если Scene2D поглотил движение или компоновка сдвинулась под указателем. */
    public void updatePointerState() {
        int x = Gdx.input.getX();
        int y = Gdx.input.getY();
        boolean allowed = acceptsPointer(x, y);
        if (!allowed) {
            if (roomHighlighter != null) roomHighlighter.clearHover();
            if (gesturePointer != -1) cancelGesture();
        } else if (roomHighlighter != null) {
            roomHighlighter.onMouseMoved(x, y);
        }
        if (gesturePointer == 0 && !Gdx.input.isButtonPressed(gestureButton)) cancelGesture();
    }

    /** Подключает флаг режима, разрешающий множественный выбор с Ctrl. */
    public void setEditModeSupplier(BooleanSupplier editModeSupplier) {
        this.editModeSupplier = editModeSupplier == null ? () -> false : editModeSupplier;
    }


    /**
     * Плавно перемещает центр вращения к целевой точке, например к центру аудитории,
     * выбранной через интерфейс, и приближает расстояние до центра к заданному значению.
     * Направление взгляда сохраняется. Любое нажатие мыши или движение WASD отменяет перелёт.
     *
     * @param worldTarget          точка в мировых координатах, на которую должна смотреть камера
     * @param desiredOrbitDistance итоговое расстояние до центра вращения, ограниченное пределами масштаба
     */
    public void flyTo(Vector3 worldTarget, float desiredOrbitDistance) {
        if (worldTarget == null) {
            return;
        }
        flyTarget.set(worldTarget);
        flying = true;
        targetOrbitDistance = clamp(desiredOrbitDistance, MIN_ORBIT_DISTANCE, MAX_ORBIT_DISTANCE);
    }

    /**
     * Восстанавливает кватернион ориентации по текущему направлению камеры,
     * чтобы контроллер всегда продолжал движение из фактического состояния камеры.
     */
    private void readOrientationFromCamera() {
        if (camera == null) {
            return;
        }
        tmpDirection.set(camera.direction).nor();
        float yaw = (float) Math.toDegrees(Math.atan2(-tmpDirection.x, -tmpDirection.z));
        float pitch = (float) Math.toDegrees(Math.asin(clamp(tmpDirection.y, -1f, 1f)));
        orientation.set(Vector3.Y, yaw).mul(pitchStep.set(LOCAL_RIGHT, pitch)).nor();
    }

    @Override
    public boolean touchDown(int screenX, int screenY, int pointer, int button) {
        if (camera == null || gesturePointer != -1 || !acceptsPointer(screenX, screenY)
            || (button != Input.Buttons.LEFT && button != Input.Buttons.RIGHT)) {
            return false;
        }
        gesturePointer = pointer;
        gestureButton = button;
        lastX = screenX;
        lastY = screenY;
        dragMovedSq = 0f;
        lastDragNanos = TimeUtils.nanoTime();
        // Нажатие мыши останавливает оставшееся инерционное движение камеры.
        yawVelocity = 0f;
        pitchVelocity = 0f;
        panVelocity.setZero();
        flying = false;

        if (camera == null) {
            return false;
        }
        if (button == Input.Buttons.LEFT) {
            panning = true;
            return true;
        }
        if (button == Input.Buttons.RIGHT) {
            orbiting = true;
            readOrientationFromCamera();
            updatePivot();
            return true;
        }
        return false;
    }

    @Override
    public boolean touchUp(int screenX, int screenY, int pointer, int button) {
        if (pointer != gesturePointer || button != gestureButton) return false;
        gesturePointer = -1;
        gestureButton = -1;
        boolean allowed = acceptsPointer(screenX, screenY);
        // Пауза перед отпусканием означает, что указатель уже остановился,
        // поэтому перетаскивание не должно продолжаться по инерции.
        float idleSeconds = (TimeUtils.nanoTime() - lastDragNanos) * NANOS_TO_SECONDS;

        if (button == Input.Buttons.LEFT) {
            boolean click = dragMovedSq <= CLICK_DIST_SQ;
            panning = false;
            if (idleSeconds > GLIDE_IDLE_MAX) {
                panVelocity.setZero();
            }
            if (click && allowed && roomHighlighter != null) {
                roomHighlighter.onClick(screenX, screenY, editModeSupplier.getAsBoolean()
                    && (Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT) || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT)));
            }
        } else if (button == Input.Buttons.RIGHT) {
            orbiting = false;
            if (idleSeconds > GLIDE_IDLE_MAX) {
                yawVelocity = 0f;
                pitchVelocity = 0f;
            }
        }
        if (!allowed) cancelGesture();
        return true;
    }

    @Override
    public boolean touchDragged(int screenX, int screenY, int pointer) {
        if (camera == null || pointer != gesturePointer) {
            return false;
        }
        if (!acceptsPointer(screenX, screenY)) {
            cancelGesture();
            if (roomHighlighter != null) roomHighlighter.clearHover();
            return true;
        }

        long now = TimeUtils.nanoTime();
        float eventDelta = clamp((now - lastDragNanos) * NANOS_TO_SECONDS, 0f, MAX_EVENT_DELTA);
        lastDragNanos = now;

        float deltaX = screenX - lastX;
        float deltaY = screenY - lastY;
        lastX = screenX;
        lastY = screenY;
        dragMovedSq += deltaX * deltaX + deltaY * deltaY;

        if (orbiting) {
            float yaw = -deltaX * ROTATION_SPEED;
            float pitch = -deltaY * ROTATION_SPEED;
            orbit(yaw, pitch);
            if (eventDelta > 0f) {
                float s = 1f - (float) Math.exp(-DRAG_VELOCITY_SMOOTHING * eventDelta);
                yawVelocity += (yaw / eventDelta - yawVelocity) * s;
                pitchVelocity += (pitch / eventDelta - pitchVelocity) * s;
            }
            return true;
        }
        if (panning) {
            pan(deltaX, deltaY, eventDelta);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseMoved(int screenX, int screenY) {
        if (roomHighlighter != null) {
            if (acceptsPointer(screenX, screenY)) roomHighlighter.onMouseMoved(screenX, screenY);
            else roomHighlighter.clearHover();
        }
        return false;
    }

    /**
     * Меняет масштаб колесом мыши. Центр вращения остаётся на месте, камера
     * движется к нему или от него вдоль луча взгляда.
     */
    @Override
    public boolean scrolled(float amountX, float amountY) {
        if (camera == null || amountY == 0f || !acceptsPointer(Gdx.input.getX(), Gdx.input.getY())) {
            return false;
        }
        zoom(amountY);
        return true;
    }

    /**
     * Задаёт целевой масштаб, сохраняя центр вращения перед камерой. Расстояние
     * до центра плавно приближается к цели в {@link #update()}.
     *
     * @param amount положительные значения приближают, отрицательные отдаляют
     */
    private void zoom(float amount) {
        // Центр вращения неподвижен, поэтому пересчитываем его по текущему расстоянию
        // до начала изменения этого расстояния.
        updatePivot();

        targetOrbitDistance = clamp(targetOrbitDistance * (float) Math.pow(ZOOM_STEP, amount),
            MIN_ORBIT_DISTANCE, MAX_ORBIT_DISTANCE);
    }

    /**
     * Вращает камеру вокруг центра. Положение и ориентация камеры
     * поворачиваются на один и тот же угол.
     *
     * @param yaw   поворот вокруг мировой вертикали, в градусах
     * @param pitch поворот вокруг правой оси камеры, в градусах
     */
    private void orbit(float yaw, float pitch) {

        // Не даём камере перевернуться при переходе через полюса.
        float currentPitch = pitchDegrees();
        pitch = clamp(currentPitch + pitch, MIN_PITCH, MAX_PITCH) - currentPitch;

        // Перемещаем камеру вокруг центра: сначала поворот вокруг собственной правой оси,
        // затем вокруг мировой вертикали. Порядок соответствует обновлению ориентации
        // ниже, поэтому центр вращения остаётся точно перед камерой.
        tmpRight.set(LOCAL_RIGHT).mul(orientation).nor();
        tmpMove.set(camera.position).sub(pivot);
        tmpMove.mul(worldPitchStep.set(tmpRight, pitch));
        tmpMove.mul(yawStep.set(Vector3.Y, yaw));
        camera.position.set(pivot).add(tmpMove);

        // Поворот по горизонтали применяется в мировых координатах, наклон — вокруг правой оси камеры.
        previous.set(orientation);
        orientation.set(yawStep).mul(previous).mul(pitchStep.set(LOCAL_RIGHT, pitch)).nor();

        applyOrientation();
        camera.update();
    }

    /**
     * Перемещает камеру и центр вращения в горизонтальной плоскости, сохраняя
     * направление взгляда и высоту камеры. Также отслеживает скорость перемещения
     * для инерции после отпускания мыши.
     */
    private void pan(float deltaX, float deltaY, float eventDelta) {
        horizontalForward(tmpDirection);
        tmpRight.set(tmpDirection).crs(Vector3.Y).nor();

        float scale = orbitDistance * PAN_SPEED;
        tmpMove.setZero()
            .mulAdd(tmpRight, -deltaX * scale)
            .mulAdd(tmpDirection, deltaY * scale);
        tmpMove.y = 0f;

        moveCameraAndPivot(tmpMove);

        if (eventDelta > 0f) {
            float s = 1f - (float) Math.exp(-DRAG_VELOCITY_SMOOTHING * eventDelta);
            panVelocity.x += (tmpMove.x / eventDelta - panVelocity.x) * s;
            panVelocity.z += (tmpMove.z / eventDelta - panVelocity.z) * s;
        }
    }

    /** Смещает камеру и центр вращения на один и тот же вектор. */
    private void moveCameraAndPivot(Vector3 offset) {
        camera.position.add(offset);
        pivot.add(offset);
        camera.update();
    }

    /**
     * Размещает центр вращения на фиксированном расстоянии перед камерой.
     */
    private void updatePivot() {
        tmpDirection.set(camera.direction).nor();
        pivot.set(camera.position).mulAdd(tmpDirection, orbitDistance);
    }

    /** Записывает кватернион ориентации в векторы направления и верха камеры. */
    private void applyOrientation() {
        camera.direction.set(LOCAL_FORWARD).mul(orientation).nor();
        camera.up.set(LOCAL_UP).mul(orientation).nor();
    }

    /** Текущий наклон камеры в градусах. */
    private float pitchDegrees() {
        tmpDirection.set(LOCAL_FORWARD).mul(orientation);
        return (float) Math.toDegrees(Math.asin(clamp(tmpDirection.y, -1f, 1f)));
    }

    /** Направление камеры, спроецированное на горизонтальную плоскость. */
    private void horizontalForward(Vector3 out) {
        out.set(camera.direction);
        out.y = 0f;
        out.nor();
    }

    @Override
    public boolean keyDown(int keycode) {
        switch (keycode) {
            case Input.Keys.ESCAPE:
                if (roomHighlighter != null) roomHighlighter.clearSelection();
                return true;
            case Input.Keys.W:
                if (keyboardBlocked.getAsBoolean()) return true;
                keyW = true;
                return true;
            case Input.Keys.A:
                if (keyboardBlocked.getAsBoolean()) return true;
                keyA = true;
                return true;
            case Input.Keys.S:
                if (keyboardBlocked.getAsBoolean()) return true;
                keyS = true;
                return true;
            case Input.Keys.D:
                if (keyboardBlocked.getAsBoolean()) return true;
                keyD = true;
                return true;
            default:
                return false;
        }
    }

    @Override
    public boolean keyUp(int keycode) {
        switch (keycode) {
            case Input.Keys.W:
                keyW = false;
                return true;
            case Input.Keys.A:
                keyA = false;
                return true;
            case Input.Keys.S:
                keyS = false;
                return true;
            case Input.Keys.D:
                keyD = false;
                return true;
            default:
                return false;
        }
    }

    /**
     * Движение камеры за кадр: WASD с плавным ускорением, инерция перетаскивания
     * и плавное изменение масштаба. Вызывается из цикла отрисовки.
     */
    public void update() {
        if (camera == null) return;
        float delta = clamp(Gdx.graphics.getDeltaTime(), 0f, MAX_FRAME_DELTA);
        if (delta <= 0f) return;
        if (keyW || keyA || keyS || keyD) flying = false;
        updateKeyboardMove(delta);
        updateInertia(delta);
        updateZoom(delta);
        updateFly(delta);
    }

    /**
     * Перемещает камеру и центр вращения к целевой точке перелёта, сохраняя
     * направление взгляда, пока центр не достигнет цели.
     */
    private void updateFly(float delta) {
        if (!flying) {
            return;
        }
        tmpMove.set(flyTarget).sub(pivot);
        if (tmpMove.len2() <= FLY_EPSILON * FLY_EPSILON) {
            flying = false;
        } else {
            tmpMove.scl(1f - (float) Math.exp(-FLY_RATE * delta));
        }
        moveCameraAndPivot(tmpMove);
    }

    /**
     * Применяет движение WASD в горизонтальной плоскости. Скорость плавно
     * приближается к значению, заданному нажатыми клавишами, обеспечивая мягкий старт и остановку.
     */
    private void updateKeyboardMove(float delta) {
        horizontalForward(tmpDirection);
        tmpRight.set(tmpDirection).crs(Vector3.Y).nor();
        tmpMove.setZero();

        if (keyW) tmpMove.add(tmpDirection);
        if (keyS) tmpMove.sub(tmpDirection);
        if (keyD) tmpMove.add(tmpRight);
        if (keyA) tmpMove.sub(tmpRight);

        // Применяем только горизонтальную составляющую движения.
        tmpMove.y = 0f;
        if (!tmpMove.isZero()) {
            tmpMove.nor().scl(KEY_MOVE_SPEED);
        }

        float s = 1f - (float) Math.exp(-KEY_RATE * delta);
        keyVelocity.x += (tmpMove.x - keyVelocity.x) * s;
        keyVelocity.z += (tmpMove.z - keyVelocity.z) * s;

        if (keyVelocity.len2() > 1e-8f) {
            moveCameraAndPivot(tmpMove.set(keyVelocity).scl(delta));
        }
    }

    /**
     * Продолжает вращение и перемещение после отпускания мыши; скорость
     * экспоненциально затухает, пока не станет пренебрежимо малой.
     */
    private void updateInertia(float delta) {
        if (!orbiting) {
            if (Math.abs(yawVelocity) > ORBIT_VELOCITY_EPSILON || Math.abs(pitchVelocity) > ORBIT_VELOCITY_EPSILON) {
                float currentPitch = pitchDegrees();
                // Достигнут предел наклона: останавливаем наклон, сохраняем поворот по горизонтали.
                if ((currentPitch >= MAX_PITCH && pitchVelocity > 0f) || (currentPitch <= MIN_PITCH && pitchVelocity < 0f))
                    pitchVelocity = 0f;
                orbit(yawVelocity * delta, pitchVelocity * delta);
                float decay = (float) Math.exp(-ORBIT_DECAY * delta);
                yawVelocity *= decay;
                pitchVelocity *= decay;
            } else {
                yawVelocity = 0f;
                pitchVelocity = 0f;
            }
        }
        if (!panning) {
            if (panVelocity.len2() > PAN_VELOCITY_EPSILON * PAN_VELOCITY_EPSILON) {
                moveCameraAndPivot(tmpMove.set(panVelocity).scl(delta));
                panVelocity.scl((float) Math.exp(-PAN_DECAY * delta));
            } else panVelocity.setZero();
        }
    }

    /**
     * Экспоненциально приближает расстояние до центра вращения к целевому масштабу,
     * сохраняя центр на месте.
     */
    private void updateZoom(float delta) {
        if (orbitDistance == targetOrbitDistance) return;

        orbitDistance += (targetOrbitDistance - orbitDistance) * (1f - (float) Math.exp(-ZOOM_RATE * delta));

        if (Math.abs(targetOrbitDistance - orbitDistance) < ZOOM_EPSILON) orbitDistance = targetOrbitDistance;
        tmpDirection.set(camera.direction).nor();
        camera.position.set(pivot).mulAdd(tmpDirection, -orbitDistance);
        camera.update();
    }

    public Ray getRay(int screenX, int screenY) {
        if (camera == null) return null;
        return Picking.getPickRay(camera, workArea, screenX, screenY);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}

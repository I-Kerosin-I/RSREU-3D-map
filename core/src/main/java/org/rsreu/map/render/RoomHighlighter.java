package org.rsreu.map.render;

import static java.util.stream.Collectors.toUnmodifiableList;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.collision.Ray;
import org.rsreu.map.input.Picking;
import org.rsreu.map.input.RoomPicker;
import org.rsreu.map.input.WorkArea;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Координирует интерактивную изоляцию этажей и подсветку аудиторий.
 * <p>
 * До выбора этажа щелчком этаж под курсором непрозрачен, а остальные этажи
 * и оболочка затемнены. После щелчка выбор фиксируется: виден только выбранный
 * этаж, а курсор управляет акцентной подсветкой хитбокса под ним. Аудитория,
 * выбранная через интерфейс ({@link #selectRoom}), остаётся подсвеченной до сброса
 * выбора независимо от положения курсора. {@link #showCategory} выделяет все
 * аудитории категории на фоне одинаково затемнённого здания на всех этажах.
 * {@link #clearSelection()} (Escape или щелчок по пустому месту) возвращает
 * обычное полностью непрозрачное состояние.
 */
public final class RoomHighlighter {

    private final PerspectiveCamera camera;
    private final WorkArea workArea;
    private final RoomPicker picker;
    private final RoomMaterialManager materials;

    private String lockedFloor;
    private String hoveredFloor;
    private String hoveredHitbox;
    /** Аудитория, выбранная через интерфейс; подсвечивается независимо от наведения. */
    private List<String> selectedHitboxes = List.of();
    /** Не null в режиме категории: все хитбоксы, которые должны оставаться подсвеченными. */
    private List<String> categoryHitboxes;

    /** Уведомляется, когда 3D-сцена сбрасывает выбор, сделанный через интерфейс (Escape, щелчок). */
    private Runnable selectionClearedCallback;

    /**
     * Уведомляется при щелчке по хитбоксу аудитории: игровой слой публикует
     * то же состояние приложения, что и при щелчке в дереве.
     */
    private java.util.function.BiPredicate<String, Boolean> roomClickedHandler;

    public RoomHighlighter(PerspectiveCamera camera, WorkArea workArea, RoomPicker picker,
                           RoomMaterialManager materials) {
        this.camera = camera;
        this.workArea = workArea;
        this.picker = picker;
        this.materials = materials;
    }

    /**
     * Подключает обработчик сброса сценой выбора, сделанного через интерфейс,
     * чтобы меню также могло снять визуальное выделение.
     */
    public void setSelectionClearedCallback(Runnable callback) {
        selectionClearedCallback = callback;
    }

    /**
     * Подключает обработчик щелчка по хитбоксу аудитории. Игровой слой находит
     * аудиторию в манифесте и публикует то же состояние, что и при щелчке в дереве
     * (подсветка, перелёт камеры, выбор в дереве).
     */
    public void setRoomClickedHandler(java.util.function.BiPredicate<String, Boolean> handler) {
        roomClickedHandler = handler;
    }

    /**
     * Имя узла хитбокса с текущей акцентной подсветкой при наведении или {@code null}.
     * Читается слоем интерфейса для показа всплывающей подсказки.
     */
    public String hoveredHitbox() {
        return hoveredHitbox;
    }

    /**
     * Имя узла зафиксированного (выбранного) этажа или {@code null}, если этаж не выбран.
     */
    public String lockedFloor() {
        return lockedFloor;
    }

    /**
     * Вызывается при движении мыши. Обновляет изоляцию этажей и акцентную подсветку
     * аудитории под курсором; после выбора этажа курсор управляет только подсветкой
     * наведения, а выбранная через интерфейс аудитория остаётся подсвеченной.
     */
    public void onMouseMoved(int screenX, int screenY) {
        if (!workArea.containsScreen(screenX, screenY, Gdx.graphics.getHeight())) {
            clearHover();
            return;
        }
        if (camera == null) {
            return;
        }
        camera.update();
        String hitbox = pickVisibleHitbox(Picking.getPickRay(camera, workArea, screenX, screenY));

        if (categoryHitboxes != null) {
            // Режим категории: изоляции этажей нет, наведение используется только для подсказки;
            // подсветка категории не зависит от курсора.
            hoveredHitbox = hitbox;
            return;
        }

        if (lockedFloor == null && selectedHitboxes.isEmpty()) {
            String floor = hitbox == null ? null : picker.floorOf(hitbox);
            if (!Objects.equals(floor, hoveredFloor)) {
                hoveredFloor = floor;
                materials.resetAll();
                if (floor != null) {
                    materials.applyHover(floor);
                }
            }
            // Акцентная подсветка следует за курсором и в обычном состоянии:
            // resetAll выше сбрасывал её при каждой смене этажа.
            if (!Objects.equals(hitbox, hoveredHitbox)) {
                if (hoveredHitbox != null) {
                    materials.setHitboxHighlighted(hoveredHitbox, false);
                }
                hoveredHitbox = hitbox;
                if (hitbox != null) {
                    materials.setHitboxHighlighted(hitbox, true);
                }
            }
        } else {
            if (!Objects.equals(hitbox, hoveredHitbox)) {
                // Аудитория, выбранная через интерфейс, остаётся подсвеченной при любом положении курсора.
                if (hoveredHitbox != null && !selectedHitboxes.contains(hoveredHitbox)) {
                    materials.setHitboxHighlighted(hoveredHitbox, false);
                }
                hoveredHitbox = hitbox;
                if (hitbox != null) {
                    materials.setHitboxHighlighted(hitbox, true);
                }
            }
        }
    }

    /** Сбрасывает отклик на указатель, не меняя выбор аудитории, этажа или категории. */
    public void clearHover() {
        if (categoryHitboxes == null) {
            if (hoveredHitbox != null && !selectedHitboxes.contains(hoveredHitbox)) {
                materials.setHitboxHighlighted(hoveredHitbox, false);
            }
            if (lockedFloor == null && selectedHitboxes.isEmpty() && hoveredFloor != null) {
                materials.resetAll();
            }
        }
        hoveredFloor = null;
        hoveredHitbox = null;
    }

    /**
     * Вызывается при щелчке. Щелчок по аудитории выбирает её так же, как в дереве
     * объектов: обработчик публикует состояние приложения, которое подсвечивает
     * аудиторию, фиксирует этаж и перемещает камеру. Для аудиторий без метаданных
     * манифеста этаж по-прежнему фиксируется. Щелчок по пустому месту сбрасывает выбор.
     */
    public void onClick(int screenX, int screenY) {
        onClick(screenX, screenY, false);
    }

    public void onClick(int screenX, int screenY, boolean additive) {
        if (camera == null || !workArea.containsScreen(screenX, screenY, Gdx.graphics.getHeight())) {
            return;
        }
        camera.update();
        String hitbox = pickVisibleHitbox(Picking.getPickRay(camera, workArea, screenX, screenY));

        if (hitbox != null) {
            if (roomClickedHandler != null && roomClickedHandler.test(hitbox, additive)) return;
            categoryHitboxes = null;
            if (lockedFloor == null) {
                // Обработчик не выбрал аудиторию (нет метаданных в манифесте или обработчик
                // не подключён): щелчок всё равно фиксирует этаж аудитории.
                String floor = picker.floorOf(hitbox);
                if (floor != null) {
                    materials.resetAll();
                    materials.selectFloor(floor);
                    lockedFloor = floor;
                    hoveredFloor = null;
                    hoveredHitbox = null;
                }
            }
        } else {
            clearSelection();
        }
    }

    /**
     * Программно выбирает аудиторию (из результатов поиска или дерева категорий):
     * фиксирует этаж и сохраняет акцентную подсветку аудитории до сброса выбора
     * независимо от перемещения курсора.
     *
     * @param hitboxNodeName имя узла хитбокса аудитории
     */
    public void selectRoom(String hitboxNodeName) {
        selectRooms(hitboxNodeName == null ? List.of() : List.of(hitboxNodeName));
    }

    /** Изолирует этаж, даже если на нём не выбрана аудитория. */
    public void selectFloor(String floorNodeName) {
        if (floorNodeName == null) {
            clearSelection();
            return;
        }
        categoryHitboxes = null;
        selectedHitboxes = List.of();
        lockedFloor = floorNodeName;
        hoveredFloor = null;
        hoveredHitbox = null;
        materials.resetAll();
        materials.selectFloor(floorNodeName);
    }

    /** Сохраняет подсветку всех выбранных аудиторий; по возможности изолирует общий этаж. */
    public void selectRooms(List<String> hitboxNodeNames) {
        List<String> valid = hitboxNodeNames.stream().filter(name -> picker.floorOf(name) != null).distinct().collect(toUnmodifiableList());
        if (valid.isEmpty()) {
            clearSelection();
            return;
        }
        String floor = picker.floorOf(valid.get(0));
        boolean sameFloor = valid.stream().allMatch(name -> Objects.equals(floor, picker.floorOf(name)));
        categoryHitboxes = null;
        selectedHitboxes = valid;
        lockedFloor = sameFloor ? floor : null;
        hoveredFloor = null;
        hoveredHitbox = null;
        materials.resetAll();
        if (sameFloor) materials.selectFloor(floor);
        else materials.dimAll();
        for (String hitbox : valid) materials.setHitboxHighlighted(hitbox, true);
    }

    /**
     * Включает режим категории: все перечисленные аудитории подсвечиваются акцентным
     * цветом как сквозные маркеры, а все этажи и оболочка одинаково затемняются,
     * поэтому аудитории разных этажей видны через всё здание. Режим действует
     * до щелчка в сцене (фиксирует этаж) или Escape, возвращающего обычное состояние.
     *
     * @param hitboxNodeNames непустой набор имён узлов хитбоксов категории
     */
    public void showCategory(List<String> hitboxNodeNames) {
        if (hitboxNodeNames == null || hitboxNodeNames.isEmpty()) {
            return;
        }
        selectedHitboxes = List.of();
        categoryHitboxes = new ArrayList<>(hitboxNodeNames);
        lockedFloor = null;
        hoveredFloor = null;
        hoveredHitbox = null;
        materials.resetAll();
        materials.dimAll();
        for (String hitboxNodeName : categoryHitboxes) {
            materials.setHitboxHighlighted(hitboxNodeName, true);
        }
    }

    /**
     * Выбирает хитбокс под лучом только среди видимых пользователю этажей:
     * пока один этаж зафиксирован, остальные скрыты, и хитбокс невидимой
     * аудитории не должен перехватывать выбор у видимой аудитории за ним.
     */
    private String pickVisibleHitbox(Ray ray) {
        return picker.pick(ray, lockedFloor);
    }

    /**
     * Возвращает обычное состояние: все этажи полностью непрозрачны, подсветки нет.
     */
    public void clearSelection() {
        boolean hadUiSelection = lockedFloor != null || !selectedHitboxes.isEmpty() || categoryHitboxes != null;
        lockedFloor = null;
        hoveredFloor = null;
        hoveredHitbox = null;
        selectedHitboxes = List.of();
        categoryHitboxes = null;
        materials.resetAll();
        if (hadUiSelection) {
            notifySelectionCleared();
        }
    }

    private void notifySelectionCleared() {
        if (selectionClearedCallback != null) {
            selectionClearedCallback.run();
        }
    }
}

package org.rsreu.map.input;

import com.badlogic.gdx.graphics.g3d.model.MeshPart;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.math.Intersector;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.ObjectMap;

import java.util.regex.Pattern;

/**
 * Выбирает аудитории корпуса лучом, проверяя пересечение с ограничивающими
 * параллелепипедами невидимых узлов модели {@code *_hitbox} в мировых координатах.
 * <p>
 * Узлы хитбоксов — дочерние элементы контейнеров этажей, поэтому пересечение
 * определяет и аудиторию (по имени хитбокса), и этаж (по родительскому узлу).
 * <p>
 * Мировые границы каждого хитбокса вычисляются один раз при создании из данных
 * сетки и преобразования узла. {@link Node#calculateBoundingBox} здесь использовать
 * нельзя: он пропускает части узлов со сброшенным флагом {@code enabled},
 * а менеджер материалов отключает части хитбоксов, исключая их из отрисовки.
 * Модель статична, поэтому кешированные границы остаются корректными всё время её существования.
 */
public final class RoomPicker {

    private static final String HITBOX_SUFFIX = "_hitbox";
    private static final Pattern FLOOR_PATTERN = Pattern.compile("floor\\d+");

    private final Array<Node> hitboxes = new Array<>();
    private final ObjectMap<String, String> parentFloor = new ObjectMap<>();
    private final ObjectMap<String, BoundingBox> worldBounds = new ObjectMap<>();

    private final BoundingBox meshBounds = new BoundingBox();
    private final Vector3 intersection = new Vector3();

    /**
     * @param rootNodes корневые узлы экземпляра модели
     */
    public RoomPicker(Array<Node> rootNodes) {
        collect(rootNodes, null);
    }

    /**
     * Возвращает имя ближайшего вдоль луча узла хитбокса или {@code null},
     * если луч не пересёк ни одного хитбокса.
     *
     * @param ray луч выбора в мировых координатах, может быть null
     */
    public String pick(Ray ray) {
        return pick(ray, null);
    }

    /**
     * Возвращает имя ближайшего вдоль луча узла хитбокса только на указанном этаже
     * или {@code null}, если пересечений нет. Пока этаж зафиксирован, остальные скрыты:
     * их хитбоксы не должны перехватывать луч, иначе невидимая аудитория сверху
     * перехватит выбор у видимой аудитории снизу.
     *
     * @param ray          луч выбора в мировых координатах, может быть null
     * @param allowedFloor этаж, хитбоксы которого участвуют в проверке, или {@code null} для всех этажей
     */
    public String pick(Ray ray, String allowedFloor) {
        if (ray == null) {
            return null;
        }
        String best = null;
        float bestDistance = Float.MAX_VALUE;
        for (Node hitbox : hitboxes) {
            if (allowedFloor != null
                && !allowedFloor.equals(parentFloor.get(hitbox.id))) {
                continue;
            }
            BoundingBox bounds = worldBounds.get(hitbox.id);
            if (bounds == null) {
                continue;
            }
            if (Intersector.intersectRayBounds(ray, bounds, intersection)) {
                float distance = ray.origin.dst2(intersection);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = hitbox.id;
                }
            }
        }
        return best;
    }

    /**
     * Узел-контейнер этажа, которому принадлежит хитбокс, например {@code "floor2"}
     * для {@code "main_room_210_hitbox"}.
     *
     * @param hitboxNodeName имя узла хитбокса
     */
    public String floorOf(String hitboxNodeName) {
        return hitboxNodeName == null ? null : parentFloor.get(hitboxNodeName);
    }

    /**
     * Границы хитбокса в мировых координатах, кешированные при создании,
     * или {@code null} для неизвестного имени узла. Используются для наведения
     * камеры на аудиторию, выбранную через интерфейс.
     *
     * @param hitboxNodeName имя узла хитбокса
     */
    public BoundingBox boundsOf(String hitboxNodeName) {
        return hitboxNodeName == null ? null : worldBounds.get(hitboxNodeName);
    }

    /**
     * Удаляет суффикс {@code _hitbox}, восстанавливая постоянный идентификатор аудитории,
     * например {@code "main_room_210"} из {@code "main_room_210_hitbox"}.
     *
     * @param hitboxNodeName имя узла хитбокса
     */
    public static String toRoomId(String hitboxNodeName) {
        if (hitboxNodeName == null || !hitboxNodeName.endsWith(HITBOX_SUFFIX)) {
            return null;
        }
        return hitboxNodeName.substring(0, hitboxNodeName.length() - HITBOX_SUFFIX.length());
    }

    private void collect(Iterable<Node> nodes, String currentFloor) {
        for (Node node : nodes) {
            String nodeFloor = isFloor(node.id) ? node.id : currentFloor;
            if (isHitbox(node.id)) {
                hitboxes.add(node);
                parentFloor.put(node.id, nodeFloor);
                worldBounds.put(node.id, computeWorldBounds(node));
            }
            if (node.hasChildren()) {
                collect(node.getChildren(), nodeFloor);
            }
        }
    }

    /**
     * Вычисляет мировые границы частей сетки узла непосредственно из данных сетки,
     * минуя {@link Node#extendBoundingBox}, который игнорирует части
     * со сброшенным флагом {@code enabled}.
     */
    private BoundingBox computeWorldBounds(Node node) {
        node.calculateWorldTransform();
        BoundingBox out = new BoundingBox().inf();
        for (NodePart part : node.parts) {
            MeshPart meshPart = part.meshPart;
            if (meshPart != null && meshPart.mesh != null) {
                meshPart.mesh.extendBoundingBox(out, meshPart.offset, meshPart.size,
                    node.globalTransform);
            }
        }
        return out;
    }

    private static boolean isFloor(String name) {
        return name != null && FLOOR_PATTERN.matcher(name).matches();
    }

    private static boolean isHitbox(String name) {
        return name != null && name.endsWith(HITBOX_SUFFIX);
    }
}

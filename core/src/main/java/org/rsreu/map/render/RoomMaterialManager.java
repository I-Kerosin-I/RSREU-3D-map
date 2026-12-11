package org.rsreu.map.render;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.attributes.BlendingAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.DepthTestAttribute;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.utils.Array;
import net.mgsx.gltf.scene3d.attributes.PBRColorAttribute;

import java.util.regex.Pattern;

/**
 * Применяет состояния непрозрачности / цвета к узлам модели здания.
 * <p>
 * Модель вложена в узлы-обёртки (например, {@code Scene Collection -> Main}),
 * поэтому контейнеры этажей (узлы с именами {@code floorN} в любом месте дерева)
 * находятся рекурсивно; каждая группа этажа владеет всем поддеревом контейнера,
 * кроме хитбоксов. Оставшаяся геометрия — внешняя оболочка, её каркас
 * и отдельные корневые части — образует единую группу оболочки.
 * Невидимые кубы {@code *_hitbox} для выбора лучом образуют собственные группы.
 * <p>
 * Состояния не переключаются мгновенно: каждая группа хранит текущие непрозрачность
 * и цвет, экспоненциально приближаясь к цели последнего состояния при вызове
 * {@link #update(float)} из цикла отрисовки. Затемнение, скрытие и подсветка плавно анимируются.
 * <p>
 * Взаимное перекрытие поверхностей внутри этажей и оболочки обрабатывается отдельно
 * в {@link BuildingRenderPasses} и {@link BuildingSceneManager}: независимые проходы
 * глубины ближайшей поверхности предшествуют цвету и каркасу каждой группы.
 * Только полностью непрозрачные заполнения этажей образуют общую базовую глубину
 * переднего плана. Полностью невидимая геометрия — неподсвеченные хитбоксы и скрытые
 * этажи — исключается из отрисовки сбросом {@link NodePart#enabled}, поскольку
 * материалы хитбоксов в GLB непрозрачны.
 * <p>
 * Материалы {@link ModelInstance} заменяются собственными копиями, поэтому
 * исходная модель и другие экземпляры не затрагиваются.
 */
public final class RoomMaterialManager {

    public static final String HITBOX_SUFFIX = "_hitbox";
    private static final Pattern FLOOR_PATTERN = Pattern.compile("floor\\d+");

    /** Имя группы всего, что не является этажом или хитбоксом. */
    private static final String SHELL_UNIT_NAME = "shell";

    /** Альфа этажа, затемнённого при наведении на другой этаж. */
    private static final float DIM_ALPHA = 0.15f;
    /** Множитель цвета затемнённого этажа. */
    private static final float DIM_FACTOR = 0.3f;
    /** Скрытый этаж полностью прозрачен. */
    private static final float HIDDEN_ALPHA = 0f;
    /** Альфа подсвеченного (выбранного / под курсором) хитбокса. */
    private static final float HIGHLIGHT_ALPHA = 0.6f;
    private static final Color HIGHLIGHT_COLOR = new Color(0x2f6db2);

    /** Скорость экспоненциального приближения анимированных непрозрачности и цвета, 1/с. */
    private static final float ANIMATION_RATE = 10f;
    /** Остаточная разница, ниже которой анимированное значение устанавливается равным целевому. */
    private static final float ANIMATION_EPSILON = 0.004f;

    private enum State {
        NORMAL, DIMMED, HIDDEN, HIGHLIGHTED
    }

    /**
     * Набор частей с общим визуальным состоянием. Состояние описывается тремя
     * анимированными скалярами: общей альфой, коэффициентом затемнения цвета
     * и долей цвета подсветки, смешиваемого с базовым цветом.
     */
    private static final class Unit {
        final String name;
        final boolean hitbox;
        final Array<NodePart> parts = new Array<>();
        final Array<Material> originals = new Array<>();
        final Array<Color> baseColors = new Array<>();
        /** Рабочие материалы с анимируемыми атрибутами, создаваемые при первом использовании. */
        final Array<Material> animated = new Array<>();

        float alpha;
        float dim = 1f;
        float highlight = 0f;
        float targetAlpha;
        float targetDim = 1f;
        float targetHighlight = 0f;
        boolean animating = false;

        Unit(String name, boolean hitbox) {
            this.name = name;
            this.hitbox = hitbox;
            // Неактивный хитбокс совсем не отрисовывается, поэтому его исходная альфа равна 0.
            alpha = hitbox ? HIDDEN_ALPHA : 1f;
            targetAlpha = alpha;
        }
    }

    private final Array<Unit> units = new Array<>();
    private final BuildingRenderPasses renderPasses;

    /** Сортировщик слоёв для регистрации рабочих материалов; может быть null. */
    private final BuildingRenderableSorter sorter;
    /** Группа геометрии внешней оболочки и её каркаса. */
    private Unit shellUnit;

    /**
     * Создаёт менеджер по корневым узлам экземпляра модели. Узлы разделяются
     * на группы этажей, группу оболочки и группы отдельных хитбоксов; части
     * хитбоксов изначально отключены и отрисовываются только при подсветке.
     *
     * @param instance модель здания, не null
     * @param sorter   сортировщик, в слоях оболочки / наложений которого регистрируются
     *                 рабочие материалы; может быть null
     */
    public RoomMaterialManager(ModelInstance instance, BuildingRenderableSorter sorter) {
        this.sorter = sorter;
        renderPasses = new BuildingRenderPasses(instance);
        collectUnits(instance.nodes);
    }

    public BuildingRenderPasses renderPasses() {
        return renderPasses;
    }

    /**
     * Восстанавливает исходный материал каждой управляемой части.
     */
    public void resetAll() {
        for (Unit unit : units) {
            setTarget(unit, State.NORMAL);
        }
    }

    /**
     * Изоляция этажа при наведении: этаж под курсором остаётся непрозрачным,
     * все остальные этажи и внешняя оболочка затемняются, хитбоксы остаются невидимыми.
     *
     * @param floorNodeName имя узла этажа под курсором, например {@code "floor2"}
     */
    public void applyHover(String floorNodeName) {
        for (Unit unit : units) {
            State state;
            if (unit.hitbox) {
                state = State.NORMAL;
            } else if (isFloor(unit.name)) {
                state = unit.name.equals(floorNodeName) ? State.NORMAL : State.DIMMED;
            } else {
                state = State.DIMMED; // оболочка / рёбра
            }
            setTarget(unit, state);
        }
    }

    /**
     * Одинаково затемняет все этажи и внешнюю оболочку, чтобы подсвеченные хитбоксы
     * были видны сквозь всё здание, например при выделении всех аудиторий категории
     * на разных этажах. Подсветка хитбоксов не меняется.
     */
    public void dimAll() {
        for (Unit unit : units) {
            setTarget(unit, unit.hitbox ? State.NORMAL : State.DIMMED);
        }
    }

    /**
     * Фиксирует выбор этажа: выбранный этаж остаётся непрозрачным, остальные этажи
     * и оболочка полностью скрываются, хитбоксы остаются невидимыми.
     *
     * @param floorNodeName имя узла выбранного этажа
     */
    public void selectFloor(String floorNodeName) {
        for (Unit unit : units) {
            State state;
            if (unit.hitbox) {
                state = State.NORMAL;
            } else if (isFloor(unit.name)) {
                state = unit.name.equals(floorNodeName) ? State.NORMAL : State.HIDDEN;
            } else {
                state = State.HIDDEN; // оболочка / рёбра
            }
            setTarget(unit, state);
        }
    }

    /**
     * Показывает или скрывает подсветку хитбокса. Визуально обозначает аудиторию
     * под курсором или выбранную аудиторию. Этаж хитбокса не затрагивается.
     *
     * @param hitboxNodeName имя узла хитбокса
     * @param highlighted     true для показа акцентной подсветки
     */
    public void setHitboxHighlighted(String hitboxNodeName, boolean highlighted) {
        for (Unit unit : units) {
            if (unit.hitbox && unit.name.equals(hitboxNodeName)) {
                setTarget(unit, highlighted ? State.HIGHLIGHTED : State.NORMAL);
            }
        }
    }

    /**
     * Обновляет анимацию непрозрачности / цвета всех групп, ещё не достигших
     * целевого состояния. Вызывать один раз за кадр перед отрисовкой.
     *
     * @param deltaTime секунды с предыдущего вызова
     */
    public void update(float deltaTime) {
        if (deltaTime <= 0f) {
            return;
        }
        float approach = 1f - (float) Math.exp(-ANIMATION_RATE * deltaTime);
        for (Unit unit : units) {
            if (!unit.animating) {
                continue;
            }
            unit.alpha += (unit.targetAlpha - unit.alpha) * approach;
            unit.dim += (unit.targetDim - unit.dim) * approach;
            unit.highlight += (unit.targetHighlight - unit.highlight) * approach;

            boolean settled = Math.abs(unit.targetAlpha - unit.alpha) < ANIMATION_EPSILON
                && Math.abs(unit.targetDim - unit.dim) < ANIMATION_EPSILON
                && Math.abs(unit.targetHighlight - unit.highlight) < ANIMATION_EPSILON;
            if (settled) {
                unit.alpha = unit.targetAlpha;
                unit.dim = unit.targetDim;
                unit.highlight = unit.targetHighlight;
                unit.animating = false;
                if (!unit.hitbox && isRestNormal(unit)) {
                    // Оболочка сохраняет предварительный проход глубины и после восстановления,
                    // поэтому смена материалов не меняет видимость поверхностей.
                    restoreOriginals(unit);
                    continue;
                }
            }
            writeAnimatedState(unit);
            if (!unit.animating && unit.targetAlpha <= 0f && unit.alpha <= 0f) {
                // Объект невидим и останется таким: исключаем его из отрисовки.
                setPartsEnabled(unit, false);
            }
        }
    }

    // --- сбор групп ----------------------------------------------------------

    private void collectUnits(Array<Node> roots) {
        collectFloorUnits(roots);
        collectShellUnit(roots);
        collectHitboxUnits(roots);
        // Хитбоксы используются для выбора аудиторий, но сами не должны отрисовываться:
        // их GLB-материалы могут быть непрозрачны, поэтому видимость задаёт флаг enabled.
        for (Unit unit : units) {
            if (unit.hitbox) {
                setPartsEnabled(unit, false);
            }
        }
    }

    /** Создаёт группу для каждого узла-контейнера этажа независимо от его положения в дереве. */
    private void collectFloorUnits(Iterable<Node> nodes) {
        for (Node node : nodes) {
            if (isFloor(node.id)) {
                Unit unit = new Unit(node.id, false);
                collectNodeParts(node, unit);
                units.add(unit);
                // Поддерево этажа принадлежит этой группе; дальше не спускаемся.
            } else if (node.hasChildren()) {
                collectFloorUnits(node.getChildren());
            }
        }
    }

    /** Группирует все части, не принадлежащие этажам или хитбоксам. */
    private void collectShellUnit(Iterable<Node> nodes) {
        Unit unit = new Unit(SHELL_UNIT_NAME, false);
        collectShellParts(nodes, unit);
        if (unit.parts.size > 0) {
            shellUnit = unit;
            units.add(unit);
        }
    }

    private void collectShellParts(Iterable<Node> nodes, Unit unit) {
        for (Node node : nodes) {
            if (isFloor(node.id)) {
                continue; // принадлежит группе этажа
            }
            if (!isHitbox(node.id)) {
                for (NodePart part : node.parts) {
                    takePart(node, part, unit);
                }
            }
            if (node.hasChildren()) {
                collectShellParts(node.getChildren(), unit);
            }
        }
    }

    private void collectHitboxUnits(Iterable<Node> nodes) {
        for (Node node : nodes) {
            if (isHitbox(node.id)) {
                Unit unit = new Unit(node.id, true);
                collectNodeParts(node, unit);
                units.add(unit);
            }
            if (node.hasChildren()) {
                collectHitboxUnits(node.getChildren());
            }
        }
    }

    /**
     * Добавляет все части поддерева узла в группу, пропуская поддеревья хитбоксов
     * (они принадлежат собственным группам).
     */
    private void collectNodeParts(Node node, Unit unit) {
        for (NodePart part : node.parts) {
            takePart(node, part, unit);
        }
        for (Node child : node.getChildren()) {
            if (isHitbox(child.id)) {
                continue;
            }
            collectNodeParts(child, unit);
        }
    }

    /**
     * Добавляет часть в группу и назначает ей собственную копию материала,
     * чтобы изменения состояния не затрагивали модель и другие экземпляры.
     */
    private void takePart(Node node, NodePart part, Unit unit) {
        if (part.material == null) {
            return;
        }
        part.material = new Material(part.material);
        if (isLine(part)) {
            // Каркас — акцентное наложение, он никогда не перекрывает объекты по глубине.
            part.material.set(new DepthTestAttribute(GL20.GL_LEQUAL, false));
        }
        unit.parts.add(part);
        renderPasses.add(node, part, unit.name, SHELL_UNIT_NAME.equals(unit.name), unit.hitbox);
        unit.originals.add(new Material(part.material));
        ColorAttribute colorAttribute = (ColorAttribute) part.material.get(PBRColorAttribute.BaseColorFactor);
        Color base = colorAttribute != null ? colorAttribute.color : null;
        unit.baseColors.add(base != null ? new Color(base) : new Color(1f, 1f, 1f, 1f));
    }

    // --- анимация состояний --------------------------------------------------

    /**
     * Задаёт целевые значения анимируемых параметров состояния
     * и запускает анимацию, если цель действительно изменилась.
     */
    private void setTarget(Unit unit, State state) {
        float alpha;
        float dim = 1f;
        float highlight = 0f;
        switch (state) {
            case NORMAL -> alpha = unit.hitbox ? HIDDEN_ALPHA : 1f;
            case DIMMED -> {
                alpha = DIM_ALPHA;
                dim = DIM_FACTOR;
            }
            case HIDDEN -> alpha = HIDDEN_ALPHA;
            case HIGHLIGHTED -> {
                alpha = HIGHLIGHT_ALPHA;
                highlight = 1f;
            }
            default -> alpha = 1f;
        }
        if (unit.targetAlpha == alpha && unit.targetDim == dim && unit.targetHighlight == highlight) {
            return;
        }
        unit.targetAlpha = alpha;
        unit.targetDim = dim;
        unit.targetHighlight = highlight;
        if (alpha > 0f || highlight > 0f) {
            // При видимой цели объект должен отрисовываться, пока анимация приближается к ней.
            setPartsEnabled(unit, true);
        }
        unit.animating = true;
    }

    /** True, когда группа находится в состоянии NORMAL и может отказаться от рабочего материала. */
    private boolean isRestNormal(Unit unit) {
        return unit.targetAlpha == (unit.hitbox ? HIDDEN_ALPHA : 1f)
            && unit.targetDim == 1f
            && unit.targetHighlight == 0f;
    }

    /**
     * Возвращает каждой части чистую копию исходного материала. Линии по-прежнему
     * проверяют глубину, но не записывают её, как и при анимированном наложении,
     * чтобы не перекрывать следующий компланарный примитив.
     */
    private void restoreOriginals(Unit unit) {
        for (int i = 0; i < unit.parts.size; i++) {
            NodePart part = unit.parts.get(i);
            Material material = new Material(unit.originals.get(i));
            if (isLine(part)) {
                material.set(new DepthTestAttribute(GL20.GL_LEQUAL, false));
            }
            part.material = material;
            part.enabled = true;
        }
    }

    /**
     * Записывает текущие анимированные значения в рабочие материалы,
     * создавая их при первом использовании.
     */
    private void writeAnimatedState(Unit unit) {
        for (int i = 0; i < unit.parts.size; i++) {
            Material material = animatedMaterial(unit, i);
            Color base = unit.baseColors.get(i);
            ColorAttribute color = (ColorAttribute) material.get(PBRColorAttribute.BaseColorFactor);
            color.color.set(
                lerp(base.r * unit.dim, HIGHLIGHT_COLOR.r, unit.highlight),
                lerp(base.g * unit.dim, HIGHLIGHT_COLOR.g, unit.highlight),
                lerp(base.b * unit.dim, HIGHLIGHT_COLOR.b, unit.highlight),
                1f);
            ((BlendingAttribute) material.get(BlendingAttribute.Type)).opacity = unit.alpha;
            // Прозрачные заполнения не должны записывать глубину; полностью непрозрачное
            // заполнение восстанавливает обычное перекрытие. Каркасы во всех состояниях
            // не перекрывают по глубине и явно упорядочиваются сортировщиком отрисовки.
            ((DepthTestAttribute) material.get(DepthTestAttribute.Type)).depthMask =
                unit.alpha >= 1f && !isLine(unit.parts.get(i));
        }
    }

    /**
     * Возвращает рабочий материал части и назначает его текущим; при первом
     * использовании создаёт рабочую копию из исходного снимка. Общие атрибуты
     * заменяются новыми экземплярами, поскольку рабочий материал изменяется на месте каждый кадр.
     * <p>
     * Материалы хитбоксов проверяют глубину с {@code GL_ALWAYS}: подсветка — сквозной
     * маркер, который должен оставаться видимым внутри непрозрачного этажа под курсором.
     * Материалы оболочки регистрируются в слое оболочки сортировщика для наложения
     * поверх внутренних частей, а материалы хитбоксов — в слое наложений,
     * чтобы маркер отрисовывался после всего остального.
     */
    private Material animatedMaterial(Unit unit, int index) {
        Material material;
        if (index < unit.animated.size) {
            material = unit.animated.get(index);
        } else {
            material = new Material(unit.originals.get(index));
            material.set(PBRColorAttribute.createBaseColorFactor(new Color(unit.baseColors.get(index))));
            material.set(new BlendingAttribute(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA, unit.alpha));
            material.set(new DepthTestAttribute(
                unit.hitbox ? GL20.GL_ALWAYS : GL20.GL_LEQUAL, false));
            unit.animated.add(material);
            if (sorter != null) {
                if (unit.hitbox) {
                    sorter.overlayMaterials().put(material, 2);
                } else if (unit == shellUnit) {
                    sorter.shellMaterials().put(material, 1);
                }
            }
        }
        unit.parts.get(index).material = material;
        return material;
    }

    private void setPartsEnabled(Unit unit, boolean enabled) {
        for (int i = 0; i < unit.parts.size; i++) {
            unit.parts.get(i).enabled = enabled;
        }
    }

    private static boolean isLine(NodePart part) {
        int primitiveType = part.meshPart.primitiveType;
        return primitiveType == GL20.GL_LINES
            || primitiveType == GL20.GL_LINE_LOOP
            || primitiveType == GL20.GL_LINE_STRIP;
    }

    private static float lerp(float from, float to, float t) {
        return from + (to - from) * t;
    }

    private static boolean isFloor(String name) {
        return name != null && FLOOR_PATTERN.matcher(name).matches();
    }

    private static boolean isHitbox(String name) {
        return name != null && name.endsWith(HITBOX_SUFFIX);
    }
}

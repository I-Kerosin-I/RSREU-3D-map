package org.rsreu.map.render;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.Renderable;
import com.badlogic.gdx.graphics.g3d.attributes.BlendingAttribute;
import com.badlogic.gdx.graphics.g3d.utils.RenderableSorter;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;

import java.util.Comparator;

/**
 * Упорядочивает заполнения, каркасы и прежние материалы оболочки / наложений
 * по фазам отрисовки. Сортировка целых сеток не устраняет перекрытие треугольников
 * оболочки друг другом; {@link BuildingSceneManager} решает это отдельными проходами глубины и цвета.
 * Карты материалов позволяют группировать отрисовываемые объекты без зависимости
 * от хешей изменяемых атрибутов цвета и непрозрачности.
 * <p>
 * Порядок фаз:
 * <ol>
 *   <li>непрозрачные заполнения (от ближних к дальним, с записью глубины);</li>
 *   <li>непрозрачные каркасы (после компланарных им заполнений);</li>
 *   <li>смешиваемые заполнения корпуса, затем их каркасы (от дальних к ближним);</li>
 *   <li>смешиваемые заполнения внешней оболочки, затем её каркасы (от дальних к ближним);</li>
 *   <li>хитбокс выделенной аудитории — сквозной маркер без проверки глубины.</li>
 * </ol>
 * <p>
 * Прозрачный внутренний каркас накладывается перед заполнением оболочки
 * и ослабляется им, а акцентные линии самой оболочки остаются поверх её поверхности.
 * Так порядок наложения линий не зависит от совпадающих центров сеток
 * или большого полигонального смещения.
 * Принадлежность слоям оболочки и наложений определяется идентичностью материалов:
 * {@link RoomMaterialManager} регистрирует каждый выданный им материал этих групп
 * в картах, возвращаемых {@link #shellMaterials()} и {@link #overlayMaterials()}.
 */
public final class BuildingRenderableSorter implements RenderableSorter, Comparator<Renderable> {

    private static final int OPAQUE_FILL = 0;
    private static final int OPAQUE_WIREFRAME = 1;
    private static final int BLENDED_BODY_FILL = 2;
    private static final int BLENDED_BODY_WIREFRAME = 3;
    private static final int BLENDED_SHELL_FILL = 4;
    private static final int BLENDED_SHELL_WIREFRAME = 5;
    private static final int HITBOX_OVERLAY = 6;

    /**
     * Слой для каждого рабочего материала; ключи сравниваются по идентичности объектов.
     * Метод {@code equals} у {@code Material} сравнивает значения атрибутов, которые менеджер
     * материалов меняет каждый кадр, поэтому множество на основе хешей здесь ненадёжно.
     */
    private final java.util.IdentityHashMap<Material, Integer> shellMaterials = new java.util.IdentityHashMap<>();
    private final java.util.IdentityHashMap<Material, Integer> overlayMaterials = new java.util.IdentityHashMap<>();

    private Camera camera;
    private final Vector3 tmpPosition = new Vector3();

    /** Материалы объектов внешней оболочки (рисуются последними поверх внутренних частей). */
    public java.util.IdentityHashMap<Material, Integer> shellMaterials() {
        return shellMaterials;
    }

    /** Материалы сквозных наложений (рисуются после всего остального). */
    public java.util.IdentityHashMap<Material, Integer> overlayMaterials() {
        return overlayMaterials;
    }

    @Override
    public void sort(Camera camera, Array<Renderable> renderables) {
        this.camera = camera;
        renderables.sort(this);
    }

    @Override
    public int compare(Renderable a, Renderable b) {
        int phaseA = phase(a);
        int phaseB = phase(b);
        if (phaseA != phaseB) {
            return Integer.compare(phaseA, phaseB);
        }
        if (phaseA == OPAQUE_FILL) {
            // Непрозрачные заполнения записывают глубину, поэтому порядок от ближних к дальним отсекает скрытые фрагменты.
            return Float.compare(distance2(a), distance2(b));
        }
        // Линии не записывают глубину, а прозрачные примитивы внутри слоя
        // должны накладываться от дальних к ближним.
        return Float.compare(distance2(b), distance2(a));
    }

    private int phase(Renderable renderable) {
        if (isOverlay(renderable)) {
            return HITBOX_OVERLAY;
        }
        boolean shell = isShell(renderable);
        boolean line = isLine(renderable);
        if (!isBlended(renderable)) {
            return line ? OPAQUE_WIREFRAME : OPAQUE_FILL;
        }
        if (shell) {
            return line ? BLENDED_SHELL_WIREFRAME : BLENDED_SHELL_FILL;
        }
        return line ? BLENDED_BODY_WIREFRAME : BLENDED_BODY_FILL;
    }

    private boolean isShell(Renderable renderable) {
        return renderable.material != null && shellMaterials.containsKey(renderable.material);
    }

    private boolean isOverlay(Renderable renderable) {
        return renderable.material != null && overlayMaterials.containsKey(renderable.material);
    }

    private static boolean isLine(Renderable renderable) {
        int primitiveType = renderable.meshPart.primitiveType;
        return primitiveType == GL20.GL_LINES
            || primitiveType == GL20.GL_LINE_LOOP
            || primitiveType == GL20.GL_LINE_STRIP;
    }

    private static boolean isBlended(Renderable renderable) {
        Material material = renderable.material;
        if (material == null || !material.has(BlendingAttribute.Type)) {
            return false;
        }
        return ((BlendingAttribute) material.get(BlendingAttribute.Type)).blended;
    }

    /** Квадрат расстояния от камеры до центра части сетки в мировых координатах. */
    private float distance2(Renderable renderable) {
        Vector3 center = renderable.meshPart.center;
        if (center.isZero()) {
            renderable.worldTransform.getTranslation(tmpPosition);
        } else {
            tmpPosition.set(center).mul(renderable.worldTransform);
        }
        return camera.position.dst2(tmpPosition);
    }
}

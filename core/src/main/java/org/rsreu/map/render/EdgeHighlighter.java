package org.rsreu.map.render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.ObjectSet;
import net.mgsx.gltf.scene3d.attributes.PBRColorAttribute;

/**
 * Окрашивает линейные примитивы сцены единым акцентным цветом.
 * <p>
 * Файл glTF может хранить поверхность здания и каркас рёбер в отдельных узлах:
 * одна сетка с треугольниками, другая с линиями. gdx-gltf сохраняет тип примитивов
 * каждой части сетки и рисует линии без освещения, поскольку у них нет нормалей,
 * поэтому акцентный цвет записывается в материал без изменений.
 */
public final class EdgeHighlighter {

    private static final String TAG = "EdgeHighlighter";

    private EdgeHighlighter() {
    }

    /**
     * Перекрашивает все линейные примитивы указанного экземпляра.
     * <p>
     * Материалы {@link ModelInstance} — собственные копии, поэтому исходная модель
     * и её другие экземпляры не затрагиваются. Вызывать нужно до отрисовки сцены,
     * поскольку шейдеры компилируются при первом использовании.
     *
     * @param instance сцена для изменения оформления, может быть null
     * @param accent   цвет линий, может быть null
     * @return количество перекрашенных частей узлов
     */
    public static int applyAccentColor(ModelInstance instance, Color accent) {
        if (instance == null || accent == null) {
            return 0;
        }

        Array<NodePart> lineParts = new Array<>();
        // Материалы сплошных частей должны сохранять вид, поэтому часть с линиями можно
        // перекрасить только тогда, когда тот же материал не используется сплошной частью.
        ObjectSet<Material> solidMaterials = new ObjectSet<>();

        collectParts(instance.nodes, lineParts, solidMaterials);

        int recolored = 0;
        for (NodePart part : lineParts) {
            if (part.material == null) {
                continue;
            }
            if (solidMaterials.contains(part.material)) {
                Gdx.app.error(TAG, "line part '" + part.meshPart.id
                    + "' shares its material with a solid part, skipping");
                continue;
            }
            part.material.set(PBRColorAttribute.createBaseColorFactor(accent));
            recolored++;
        }
        return recolored;
    }

    /**
     * Подсчитывает линейные примитивы указанного экземпляра.
     */
    public static int countLineParts(ModelInstance instance) {
        if (instance == null) {
            return 0;
        }
        int count = 0;
        for (Node node : instance.nodes) {
            count += countLineParts(node);
        }
        return count;
    }

    /**
     * Разделяет все части поддерева узла на линейные части и материалы сплошных частей.
     * Иерархия содержит сетки под узлами-обёртками, поэтому нужно обойти всё дерево.
     */
    private static void collectParts(Iterable<Node> nodes, Array<NodePart> lineParts,
                                     ObjectSet<Material> solidMaterials) {
        for (Node node : nodes) {
            for (NodePart part : node.parts) {
                if (part.meshPart == null) {
                    continue;
                }
                if (isLine(part.meshPart.primitiveType)) {
                    lineParts.add(part);
                } else {
                    solidMaterials.add(part.material);
                }
            }
            if (node.hasChildren()) {
                collectParts(node.getChildren(), lineParts, solidMaterials);
            }
        }
    }

    private static int countLineParts(Node node) {
        int count = 0;
        for (NodePart part : node.parts) {
            if (part.meshPart != null && isLine(part.meshPart.primitiveType)) {
                count++;
            }
        }
        for (Node child : node.getChildren()) {
            count += countLineParts(child);
        }
        return count;
    }

    private static boolean isLine(int primitiveType) {
        return primitiveType == GL20.GL_LINES
            || primitiveType == GL20.GL_LINE_LOOP
            || primitiveType == GL20.GL_LINE_STRIP;
    }
}
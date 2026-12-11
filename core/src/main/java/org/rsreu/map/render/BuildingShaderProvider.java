package org.rsreu.map.render;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g3d.Renderable;
import com.badlogic.gdx.graphics.g3d.utils.RenderContext;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector2;
import net.mgsx.gltf.scene3d.shaders.PBRShader;
import net.mgsx.gltf.scene3d.shaders.PBRShaderConfig;
import net.mgsx.gltf.scene3d.shaders.PBRShaderProvider;

/**
 * Удерживает линии поверхности чуть перед заполнениями, сохраняя отсечение скрытых частей.
 * <p>
 * Акцентный каркас точно компланарен поверхности здания, поэтому растеризация
 * линий и треугольников даёт почти одинаковые глубины, и при некоторых ракурсах
 * линии не проходят проверку глубины. Постоянное полигональное смещение заполнений
 * (см. {@code MapGame.POLYGON_OFFSET_UNITS}) не устраняет эти пропуски, похожие
 * на конфликт глубин, поскольку не применяется к линиям. Этот поставщик шейдеров
 * цветового прохода расширяет вершинный шейдер PBR только для линий: координата Z
 * в пространстве отсечения слегка сдвигается к камере без изменения экранного положения.
 * <p>
 * Сдвиг составляет ограниченную долю расстояния. Минимум покрывает субпиксельное
 * расхождение выборок линии и прилегающей поверхности; максимум сохраняет скрытые
 * рёбра невидимыми. Это разрешение неоднозначности растеризации, а не сквозной режим.
 * Заполнения компилируют исходный код библиотеки без изменений, поэтому согласованная
 * пара проходов глубины и цвета с {@code GL_EQUAL} не затрагивается.
 */
public final class BuildingShaderProvider extends PBRShaderProvider {

    static final String EDGE_OFFSET_UNIFORM = "u_buildingEdgeDepthOffset";

    /** Нижняя граница сдвига как доля расстояния. */
    static final float MIN_RELATIVE_DEPTH_BIAS = 0.001f;
    /** Верхняя граница сдвига; большие значения проявили бы скрытые рёбра. */
    static final float MAX_RELATIVE_DEPTH_BIAS = 0.003f;
    /** Число пикселей для оценки субпиксельной погрешности выборки глубины. */
    static final float EDGE_BIAS_PIXELS = 1.5f;

    public BuildingShaderProvider(int maxBones) {
        super(createConfig(maxBones));
    }

    private static PBRShaderConfig createConfig(int maxBones) {
        PBRShaderConfig config = createDefaultConfig();
        config.numBones = maxBones;
        config.vertexShader = edgeVertexShader(config.vertexShader);
        return config;
    }

    @Override
    public String createPrefixBase(Renderable renderable, PBRShaderConfig config) {
        String prefix = super.createPrefixBase(renderable, config);
        return isLine(renderable.meshPart.primitiveType)
            ? prefix + "#define BUILDING_EDGE\n" : prefix;
    }

    @Override
    protected PBRShader createShader(Renderable renderable, PBRShaderConfig config, String prefix) {
        return new BuildingShader(renderable, config, prefix);
    }

    /** Оборачивает точку входа библиотеки; заполнения сохраняют исходные PBR-преобразования вершин. */
    static String edgeVertexShader(String source) {
        return """
            #ifdef BUILDING_EDGE
            #define main buildingPbrMain
            #endif
            """ + source + """

            #ifdef BUILDING_EDGE
            #undef main
            uniform vec2 u_buildingEdgeDepthOffset;
            void main() {
                buildingPbrMain();
                if (gl_Position.w > 0.0) {
                    float offset = max(0.0, u_buildingEdgeDepthOffset.x
                        + u_buildingEdgeDepthOffset.y * gl_Position.w);
                    // Не сдвигаем отсечённые вершины через ближнюю плоскость.
                    float nearRoom = max(0.0, gl_Position.z + gl_Position.w);
                    gl_Position.z -= min(offset, 0.5 * nearRoom);
                }
            }
            #endif
            """;
    }

    /** Смещение Z в пространстве отсечения: x постоянно, y масштабируется с W в этом пространстве. */
    static void edgeDepthOffset(Camera camera, int viewportHeight, Vector2 out) {
        float[] projection = camera.projection.val;
        float scaleY = Math.abs(projection[Matrix4.M11]);
        out.setZero();
        if (viewportHeight <= 0 || scaleY <= 0f) {
            return;
        }
        float pixelSize = 2f * EDGE_BIAS_PIXELS / (viewportHeight * scaleY);
        if (projection[Matrix4.M32] != 0f) {
            // Перспектива: приближение точки к камере на относительное расстояние меняет
            // только Z в пространстве отсечения при сохранении исходных X/Y/W.
            // Пиксельная оценка уменьшается с разрешением, поэтому минимум сохраняет
            // эффективность субпиксельного смещения на экранах с высокой плотностью пикселей.
            float relative = Math.min(MAX_RELATIVE_DEPTH_BIAS,
                Math.max(MIN_RELATIVE_DEPTH_BIAS, pixelSize));
            out.x = Math.abs(projection[Matrix4.M23]) * relative / (1f - relative);
        } else {
            float distance = Math.min(pixelSize,
                MAX_RELATIVE_DEPTH_BIAS * Math.abs(camera.far - camera.near));
            out.y = Math.abs(projection[Matrix4.M22]) * distance;
        }
    }

    static boolean isLine(int primitiveType) {
        return primitiveType == GL20.GL_LINES
            || primitiveType == GL20.GL_LINE_LOOP
            || primitiveType == GL20.GL_LINE_STRIP;
    }

    static boolean samePrimitiveClass(int first, int second) {
        return isLine(first) == isLine(second);
    }

    private static final class BuildingShader extends PBRShader {
        private final int primitiveType;
        private final int edgeDepthUniform;
        private final Vector2 edgeOffset = new Vector2();

        BuildingShader(Renderable renderable, PBRShaderConfig config, String prefix) {
            super(renderable, config, prefix);
            primitiveType = renderable.meshPart.primitiveType;
            edgeDepthUniform = isLine(primitiveType)
                ? register(new Uniform(EDGE_OFFSET_UNIFORM)) : -1;
        }

        @Override
        public boolean canRender(Renderable renderable) {
            // Одних масок материалов / вершин PBR недостаточно, чтобы различить линию и неосвещаемое заполнение.
            return samePrimitiveClass(primitiveType, renderable.meshPart.primitiveType)
                && super.canRender(renderable);
        }

        @Override
        public void begin(Camera camera, RenderContext context) {
            super.begin(camera, context);
            if (edgeDepthUniform >= 0) {
                // Смещение задано в экранных координатах и должно следовать за областью вывода камеры,
                // а не всем буфером кадра (стандартные панели интерфейса занимают место вокруг рабочей области).
                edgeDepthOffset(camera, Math.round(camera.viewportHeight), edgeOffset);
                set(edgeDepthUniform, edgeOffset.x, edgeOffset.y);
            }
        }
    }
}

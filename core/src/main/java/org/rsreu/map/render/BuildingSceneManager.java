package org.rsreu.map.render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g3d.ModelBatch;
import com.badlogic.gdx.graphics.g3d.RenderableProvider;
import net.mgsx.gltf.scene3d.scene.SceneManager;
import net.mgsx.gltf.scene3d.shaders.PBRShaderProvider;

/**
 * Этажи и оболочка используют собственную глубину ближайшей поверхности для отсечения
 * своих скрытых поверхностей и каркасов. Временная глубина исчезающего этажа удаляется
 * перед следующим этажом, сохраняя цвета всех полупрозрачных слоёв. После каждой очистки
 * восстанавливается глубина непрозрачного переднего плана. Все проходы сохраняют MSAA
 * буфера кадра; после цветов этажей выполняются проходы оболочки и сквозные наложения аудиторий.
 */
public final class BuildingSceneManager extends SceneManager {

    private BuildingRenderPasses renderPasses;

    public BuildingSceneManager(BuildingRenderableSorter sorter) {
        super(new BuildingShaderProvider(24), PBRShaderProvider.createDefaultDepth(24), sorter);
    }

    public void setRenderPasses(BuildingRenderPasses renderPasses) {
        this.renderPasses = renderPasses;
    }

    @Override
    public void renderColors() {
        if (renderPasses == null) {
            super.renderColors();
            return;
        }
        try {
            renderDepthPass(renderPasses.opaqueDepth());
            // Цветовые копии с альфой 1 всё ещё содержат BlendingAttribute. Рисуем линии
            // отдельным пакетом, чтобы сортировка не переместила их перед заполнениями.
            renderPass(renderPasses.opaqueColor());
            renderPass(renderPasses.opaqueLines());
            if (getSkyBox() != null) {
                renderPass(getSkyBox());
            }

            boolean temporaryFloorDepth = false;
            for (BuildingRenderPasses.FloorPasses floor : renderPasses.translucentFloors(camera)) {
                restoreOpaqueDepth();
                renderDepthPass(floor.depth());
                renderPass(floor.color());
                renderPass(floor.lines());
                temporaryFloorDepth = true;
            }
            if (temporaryFloorDepth) {
                // Последний исчезающий этаж не должен непрозрачно перекрывать оболочку по глубине.
                // Сохраняем весь накопленный цвет, но восстанавливаем только глубину непрозрачного переднего плана.
                restoreOpaqueDepth();
            }

            // Непрозрачный передний план продолжает перекрывать по глубине, в том числе при взгляде изнутри.
            // Цвета внутренних частей уже доступны для смешивания оболочки.
            renderDepthPass(renderPasses.shellDepth());
            renderPass(renderPasses.shellColor());
            renderPass(renderPasses.shellLines());
            renderPass(renderPasses.overlays());
        } finally {
            Gdx.gl.glColorMask(true, true, true, true);
            Gdx.gl.glDepthMask(true);
        }
    }

    private void restoreOpaqueDepth() {
        // Очистка выполняется вне пакета и затрагивает только глубину, сохраняя накопленный цвет.
        Gdx.gl.glDepthMask(true);
        Gdx.gl.glClear(GL20.GL_DEPTH_BUFFER_BIT);
        renderDepthPass(renderPasses.opaqueDepth());
    }

    private void renderDepthPass(RenderableProvider provider) {
        Gdx.gl.glColorMask(false, false, false, false);
        try {
            renderPass(provider);
        } finally {
            Gdx.gl.glColorMask(true, true, true, true);
        }
    }

    private void renderPass(RenderableProvider provider) {
        ModelBatch batch = getBatch();
        batch.begin(camera);
        try {
            batch.render(provider, computedEnvironement);
        } finally {
            batch.end();
        }
    }
}

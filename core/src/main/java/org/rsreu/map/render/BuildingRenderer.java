package org.rsreu.map.render;

import com.badlogic.gdx.graphics.g3d.Environment;
import com.badlogic.gdx.graphics.g3d.ModelBatch;
import com.badlogic.gdx.graphics.g3d.ModelInstance;

/**
 * Отрисовывает модели корпусов в 3D-сцене.
 */
public class BuildingRenderer {

    public BuildingRenderer() {
    }

    /**
     * Отрисовывает экземпляр модели в сцене.
     *
     * @param instance экземпляр модели для отрисовки
     * @param batch пакет отрисовки моделей
     * @param environment окружение отрисовки (освещение и т. д.)
     */
    public void renderScene(ModelInstance instance, ModelBatch batch, Environment environment) {
        if (instance == null || batch == null) {
            return;
        }

        try {
            batch.render(instance, environment);
        } catch (Exception e) {
            System.err.println("Error rendering scene: " + e.getMessage());
        }
    }
}
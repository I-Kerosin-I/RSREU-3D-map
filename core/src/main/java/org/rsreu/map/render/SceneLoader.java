package org.rsreu.map.render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.utils.Disposable;
import net.mgsx.gltf.loaders.glb.GLBLoader;
import net.mgsx.gltf.scene3d.scene.Scene;
import net.mgsx.gltf.scene3d.scene.SceneAsset;

/**
 * Загружает модели GLB/GLTF библиотекой gdx-gltf (net.mgsx.gltf).
 * Поддерживает двоичный формат GLB и текстовый GLTF.
 * <p>
 * Загруженную Scene можно использовать напрямую как RenderableProvider с ModelBatch
 * или извлечь Model и создать ModelInstance.
 */
public class SceneLoader implements Disposable {

    private GLBLoader glbLoader;

    public SceneLoader() {
        this.glbLoader = new GLBLoader();
    }

    /**
     * Загружает сцену GLB/GLTF по указанному пути.
     * Возвращает Scene, реализующую RenderableProvider.
     *
     * @param path путь к файлу модели (относительно assets, например "models/test.glb")
     * @return Scene для отрисовки или null при ошибке загрузки
     */
    public Scene loadScene(String path) {
        try {
            if (path == null || path.isBlank()) {
                Gdx.app.log("SceneLoader", "Path is null or blank");
                return null;
            }

            String fullPath = "assets/" + path;
            Gdx.app.log("SceneLoader", "Loading scene from: " + fullPath);

            SceneAsset asset = glbLoader.load(Gdx.files.internal(fullPath));
            if (asset == null) {
                Gdx.app.log("SceneLoader", "Failed to load scene (asset is null): " + path);
                return null;
            }

            if (asset.scene == null) {
                Gdx.app.log("SceneLoader", "Failed to load scene (scene is null): " + path);
                return null;
            }

            // SceneModel не является Scene — создаём Scene из SceneModel.
            Scene scene = new Scene(asset.scene);

            Gdx.app.log("SceneLoader", "Successfully loaded scene: " + path);
            return scene;
        } catch (Exception e) {
            Gdx.app.error("SceneLoader", "Failed to load scene from " + path + ": " + e.getMessage());
            e.printStackTrace();
            return null;
        }
    }

    /**
     * Загружает сцену и возвращает её как ModelInstance для использования с ModelBatch.
     *
     * @param path путь к файлу модели (относительно assets)
     * @return ModelInstance для отрисовки или null при ошибке загрузки
     */
    public ModelInstance loadSceneAsModelInstance(String path) {
        Scene scene = loadScene(path);
        if (scene != null && scene.modelInstance != null) {
            return scene.modelInstance;
        }
        return null;
    }

    /**
     * Возвращает исходную libGDX Model из загруженной сцены.
     *
     * @param path путь к файлу модели (относительно assets)
     * @return Model или null при ошибке загрузки
     */
    public Model loadModel(String path) {
        Scene scene = loadScene(path);
        if (scene != null && scene.modelInstance != null) {
            return scene.modelInstance.model;
        }
        return null;
    }

    @Override
    public void dispose() {
        if (glbLoader != null) {
            glbLoader = null;
        }
    }
}
package org.rsreu.map.content;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;

/**
 * Загружает manifest.json из папки assets с помощью libGDX JsonReader.
 */
public class ManifestLoader {

    private static final String MANIFEST_PATH = "assets/manifest.json";

    private final JsonReader jsonReader;

    public ManifestLoader() {
        this.jsonReader = new JsonReader();
    }

    /**
     * Загружает manifest.json из assets и возвращает исходное дерево JsonValue.
     *
     * @return JsonValue с разобранным манифестом
     * @throws IllegalStateException если манифест не удалось загрузить или разобрать
     */
    public JsonValue load() {
        try {
            JsonValue root = jsonReader.parse(Gdx.files.internal(MANIFEST_PATH));
            Gdx.app.log("ManifestLoader", "Successfully loaded manifest.json");
            return root;
        } catch (Exception e) {
            Gdx.app.error("ManifestLoader", "Failed to load manifest.json: " + e.getMessage());
            throw new IllegalStateException("Failed to load manifest.json", e);
        }
    }

    /**
     * Проверяет наличие файла манифеста в assets.
     *
     * @return true, если manifest.json существует
     */
    public boolean manifestExists() {
        return Gdx.files.internal(MANIFEST_PATH).exists();
    }
}
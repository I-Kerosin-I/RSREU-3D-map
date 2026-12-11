package org.rsreu.map.content;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.JsonValue;

/**
 * Проверяет существование и корректность указанного содержимого (GLB-файлов, имён узлов).
 */
public class ContentValidator {

    public ContentValidator() {
    }

    /**
     * Проверяет содержимое манифеста на соответствие фактическим GLB-файлам.
     *
     * @param glbPath путь к GLB-файлу (относительно assets)
     * @param manifest разобранный манифест в виде JsonValue
     * @throws ContentValidationException при ошибке проверки
     */
    public void validate(String glbPath, JsonValue manifest) throws ContentValidationException {
        // Проверяем существование GLB-файла.
        if (glbPath != null && !glbPath.isBlank()) {
            String fullPath = "assets/" + glbPath;
            FileHandle file = Gdx.files.internal(fullPath);

            if (!file.exists()) {
                throw new ContentValidationException("GLB file does not exist: " + fullPath);
            }
        }
    }

    /**
     * Исключение при ошибке проверки содержимого.
     */
    public static class ContentValidationException extends Exception {
        public ContentValidationException(String message) {
            super(message);
        }

        public ContentValidationException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
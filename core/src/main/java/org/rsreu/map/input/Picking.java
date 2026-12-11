package org.rsreu.map.input;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.math.collision.Ray;

/**
 * Лучи выбора в экранных координатах. Двухаргументный {@link Camera#getPickRay(float,
 * float)} предполагает, что область вывода занимает всё окно; стандартные панели
 * интерфейса резервируют место вокруг 3D-сцены, поэтому лучи нужно строить
 * относительно прямоугольника {@link WorkArea}.
 */
public final class Picking {

    private Picking() {
    }

    /** Луч через заданные координаты окна или null за пределами области 3D-сцены. */
    public static Ray getPickRay(Camera camera, WorkArea workArea, float screenX, float screenY) {
        if (!workArea.containsScreen(screenX, screenY, Gdx.graphics.getHeight())) return null;
        return camera.getPickRay(screenX, screenY, workArea.x, workArea.y,
            workArea.width, workArea.height);
    }
}

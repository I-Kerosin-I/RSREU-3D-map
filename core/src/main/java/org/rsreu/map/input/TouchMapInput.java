package org.rsreu.map.input;

import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.math.Vector2;

/** Один палец вращает карту, два сдвигают её и меняют масштаб. */
public final class TouchMapInput extends InputAdapter {
    private final CameraInputController camera;
    private final float density;
    private final Vector2 first = new Vector2();
    private final Vector2 second = new Vector2();
    private int primary = -1;
    private int secondary = -1;
    private boolean tap;

    public TouchMapInput(CameraInputController camera, float density) {
        this.camera = camera;
        this.density = density;
    }

    public void reset() {
        primary = secondary = -1;
        tap = false;
    }

    @Override
    public boolean touchDown(int x, int y, int pointer, int button) {
        if (primary == -1) {
            camera.beginTouch();
            primary = pointer;
            first.set(x, y);
            tap = true;
        } else if (secondary == -1) {
            secondary = pointer;
            second.set(x, y);
            tap = false;
        }
        return true;
    }

    @Override
    public boolean touchDragged(int x, int y, int pointer) {
        if (pointer != primary && pointer != secondary) return false;
        Vector2 point = pointer == primary ? first : second;
        float dx = x - point.x;
        float dy = y - point.y;
        if (secondary != -1) {
            float before = first.dst(second);
            point.set(x, y);
            float after = first.dst(second);
            float ratio = Math.min(before, after) < 8 * density ? 1f : before / after;
            camera.transformTouch(dx / 2f, dy / 2f, ratio);
        } else {
            if (tap && first.dst(x, y) < 8 * density) return true;
            tap = false;
            camera.rotateTouch(dx / density, dy / density);
            first.set(x, y);
        }
        return true;
    }

    @Override
    public boolean touchUp(int x, int y, int pointer, int button) {
        if (pointer == primary) {
            if (tap && first.dst(x, y) < 8 * density) camera.tap(x, y);
            primary = secondary;
            first.set(second);
        } else if (pointer != secondary) return false;
        secondary = -1;
        tap = false;
        return true;
    }

    @Override
    public boolean touchCancelled(int x, int y, int pointer, int button) {
        reset();
        return true;
    }
}

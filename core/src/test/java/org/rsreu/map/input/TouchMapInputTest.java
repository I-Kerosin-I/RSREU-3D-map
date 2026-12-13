package org.rsreu.map.input;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.GdxNativesLoader;

/** Проверки жестов без устройства и GL-контекста. */
public final class TouchMapInputTest {
    private static final class Recorder extends CameraInputController {
        int taps;
        float rotation, pan;
        float zoom = 1;

        Recorder() { super(new WorkArea()); }
        @Override void beginTouch() {}
        @Override void tap(int x, int y) { taps++; }
        @Override void rotateTouch(float x, float y) { rotation += x; }
        @Override void transformTouch(float x, float y, float scale) { pan += x; zoom *= scale; }
    }

    public static void main(String[] args) {
        Recorder events = new Recorder();
        TouchMapInput input = new TouchMapInput(events, 2);
        input.touchDown(5, 5, 0, 0);
        input.touchDragged(14, 6, 0);
        input.touchUp(14, 6, 0, 0);
        check(events.taps == 1 && events.rotation == 0, "tap with jitter");

        input.touchDown(20, 50, 0, 0);
        input.touchDown(120, 50, 1, 0);
        input.touchDragged(220, 50, 1);
        check(events.zoom == 0.5f && events.pan == 50, "pinch and translation");
        input.touchUp(20, 50, 0, 0);
        input.touchDragged(240, 50, 1);
        input.touchUp(240, 50, 1, 0);
        check(events.rotation == 10 && events.taps == 1, "primary pointer handoff");
        input.touchDown(30, 50, 0, 0);
        input.touchCancelled(30, 50, 0, 0);
        input.touchUp(30, 50, 0, 0);
        check(events.taps == 1, "cancel");

        GdxNativesLoader.load();
        BoundingBox box = new BoundingBox(new Vector3(-5, 0, -2), new Vector3(7, 2, 1));
        for (int width : new int[]{500, 2000}) {
            PerspectiveCamera camera = new PerspectiveCamera(60, width, 1000);
            CameraInputController controller = new CameraInputController(new WorkArea());
            controller.setCamera(camera);
            controller.frame(box);
            for (float x : new float[]{-5, 7}) for (float y : new float[]{0, 2}) for (float z : new float[]{-2, 1}) {
                Vector3 p = camera.project(new Vector3(x, y, z), 0, 0, width, 1000);
                check(p.x > 0 && p.x < width && p.y > 0 && p.y < 1000, "overview");
            }
        }
        System.out.println("TouchMapInputTest: all checks passed");
    }

    private static void check(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }
}

package org.rsreu.map.desktop;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;

import org.rsreu.map.MapGame;

/**
 * Запуск настольного приложения RSREU 3D Map.
 * <p>
 * Единственное место настройки окна и буфера кадра. Раньше в
 * {@link MapGame#main(String[])} была вторая копия этих настроек,
 * которую молча игнорировали, поскольку конфигурация запуска
 * использует {@code DesktopLauncher}.
 */
public class DesktopLauncher {

    private static final int WIDTH = 1440;
    private static final int HEIGHT = 900;

    /**
     * Число выборок мультисэмплинга буфера кадра. По умолчанию в libGDX равно 0,
     * то есть сглаживания нет: прямые линии и силуэты имеют зубчатые края.
     */
    private static final int SAMPLES = 4;

    /**
     * По умолчанию libGDX использует 16-битный буфер глубины, слишком грубый
     * для ближней и дальней плоскостей 3D-сцены, из-за чего поверхности
     * мерцают при движении камеры.
     */
    private static final int DEPTH_BITS = 24;

    /**
     * Значок окна / панели задач. Реализация LWJGL3 читает его через Pixmap,
     * который не поддерживает .ico, поэтому кадры {@code assets/RSREU.ico}
     * поставляются как заранее подготовленные PNG разных размеров,
     * а GLFW выбирает наиболее подходящий.
     */
    private static final String[] WINDOW_ICONS = {
        "assets/icons/RSREU_16.png",
        "assets/icons/RSREU_32.png",
        "assets/icons/RSREU_48.png",
        "assets/icons/RSREU_64.png",
        "assets/icons/RSREU_128.png",
        "assets/icons/RSREU_256.png",
    };

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("RSREU 3D Map");
        config.setWindowIcon(WINDOW_ICONS);
        com.badlogic.gdx.Graphics.DisplayMode display = Lwjgl3ApplicationConfiguration.getDisplayMode();
        int width = Math.min(WIDTH, display.width - Math.min(80, display.width / 10));
        int height = Math.min(HEIGHT, display.height - Math.min(120, display.height / 10));
        config.setWindowedMode(Math.max(1, width), Math.max(1, height));
        // красный, зелёный, синий, альфа, глубина, трафарет, число выборок
        config.setBackBufferConfig(8, 8, 8, 8, DEPTH_BITS, 0, SAMPLES);
        config.useVsync(true);
        config.setForegroundFPS(60);

        new Lwjgl3Application(new MapGame(), config);
    }
}
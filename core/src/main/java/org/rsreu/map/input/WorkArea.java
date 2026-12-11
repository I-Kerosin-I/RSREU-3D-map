package org.rsreu.map.input;

/**
 * Область 3D-сцены внутри окна в координатах GL (начало внизу слева):
 * окно без полос меню и состояния и обеих закреплённых боковых панелей.
 * Игра каждый кадр пересчитывает её по компоновке интерфейса;
 * лучи выбора строятся относительно этого прямоугольника, а не всего окна.
 */
public final class WorkArea {

    public int x;
    public int y;
    public int width;
    public int height;

    /** Координаты указателя отсчитываются сверху слева, координаты прямоугольника — снизу слева. */
    public boolean containsScreen(float screenX, float screenY, int windowHeight) {
        float top = windowHeight - y - height;
        return width > 0 && height > 0 && screenX >= x && screenX < x + width
            && screenY >= top && screenY < top + height;
    }

    public void set(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }
}

package org.rsreu.map.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;

/**
 * Панель прокрутки, удерживающая колесо мыши над строками и разделяющая
 * зоны прокрутки и щелчков:
 * <ul>
 * <li>колесо прокручивает панель в любой точке видимой части содержимого,
 * включая промежутки между строками, чтобы быстрая прокрутка внезапно не меняла
 * масштаб камеры (обычный ScrollPane захватывает фокус прокрутки сцены только после щелчка);</li>
 * <li>в режиме пропуска щелчков (боковые панели) щелчки и наведение достигают
 * только самих строк ({@link #hit} делегирует проверку виджету содержимого,
 * в наших списках — плашкам): пустая часть панели и место справа от плашек
 * пропускают щелчки в 3D-сцену;</li>
 * <li>в сплошном режиме (панель расписания) весь прямоугольник является интерфейсом
 * и перекрывает 3D-сцену;</li>
 * <li>скрытая панель не реагирует на попадания и не удерживает колесо,
 * поэтому две наложенные панели (результаты поиска за деревом категорий)
 * не перекрывают друг друга.</li>
 * </ul>
 * Колесо управляется через фокус прокрутки сцены, который обновляется
 * каждый кадр в {@link #act(float)} по положению указателя.
 */
public final class ContentScrollPane extends ScrollPane {

    private final Vector2 pointerStage = new Vector2();
    /**
     * True, если щелчки вне строк должны достигать 3D-сцены (боковые панели,
     * пропускающие щелчки); false, если панель внутри непрозрачного блока
     * (расписание) перекрывает весь прямоугольник.
     */
    private final boolean hitThrough;

    public ContentScrollPane(Actor widget, Skin skin) {
        this(widget, skin, true);
    }

    public ContentScrollPane(Actor widget, Skin skin, boolean hitThrough) {
        super(widget, skin);
        this.hitThrough = hitThrough;
        // Полоса прокрутки находится слева от содержимого. В libGDX 1.12.1
        // у поля нет открытого метода установки, поэтому используется рефлексия.
        try {
            java.lang.reflect.Field field = ScrollPane.class.getDeclaredField("vScrollOnRight");
            field.setAccessible(true);
            field.set(this, false);
            invalidate();
        } catch (ReflectiveOperationException e) {
            // Полоса прокрутки справа — допустимый запасной вариант.
        }
    }

    /**
     * Синхронизирует фокус прокрутки сцены с указателем: захватывает его над видимым
     * содержимым и освобождает вне его, чтобы колесо возвращалось 3D-сцене
     * сразу после выхода курсора за пределы строк.
     */
    @Override
    public void act(float delta) {
        super.act(delta);
        Stage stage = getStage();
        if (stage == null) {
            return;
        }
        if (!isVisible()) {
            // Скрытая панель (результаты поиска за деревом) не должна
            // ни захватывать, ни удерживать колесо.
            if (stage.getScrollFocus() == this) {
                stage.setScrollFocus(null);
            }
            return;
        }
        if (isPointerOverVisibleContent()) {
            if (stage.getScrollFocus() != this) {
                stage.setScrollFocus(this);
            }
        } else if (stage.getScrollFocus() == this) {
            stage.setScrollFocus(null);
        }
    }

    /**
     * Находится ли курсор над видимой частью содержимого панели:
     * строками и промежутками между ними по всей ширине столбца.
     */
    private boolean isPointerOverVisibleContent() {
        Actor widget = getWidget();
        if (widget == null) {
            return false;
        }
        Stage stage = getStage();
        if (stage == null) {
            return false;
        }
        pointerStage.set(Gdx.input.getX(), Gdx.input.getY());
        stage.screenToStageCoordinates(pointerStage);
        stageToLocalCoordinates(pointerStage);

        if (pointerStage.x < 0 || pointerStage.x >= getWidth()
            || pointerStage.y < 0 || pointerStage.y >= getHeight()) {
            return false;
        }
        // Содержимое размещается от верхнего края панели; ниже последней строки
        // прокручивать нечего, и колесо принадлежит камере.
        float visibleContentHeight = widget instanceof Layout
            ? Math.min(((Layout) widget).getPrefHeight(), getHeight())
            : getHeight();
        return pointerStage.y >= getHeight() - visibleContentHeight;
    }

    @Override
    public Actor hit(float x, float y, boolean touchable) {
        // Скрытая панель (результаты поиска за деревом в Stack) не должна
        // реагировать на попадания: Group.hit не отфильтровывает невидимых потомков.
        if (!isVisible()) {
            return null;
        }
        if (x < 0 || x >= getWidth() || y < 0 || y >= getHeight()) {
            return null;
        }
        if (!hitThrough) {
            // Внутри непрозрачной панели: весь прямоугольник — сплошной интерфейс.
            return super.hit(x, y, touchable);
        }
        Actor widget = getWidget();
        if (widget == null) {
            return null;
        }
        return widget.hit(x - widget.getX(), y - widget.getY(), touchable);
    }
}

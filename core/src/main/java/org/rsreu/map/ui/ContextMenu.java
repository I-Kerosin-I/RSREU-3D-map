package org.rsreu.map.ui;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;

/**
 * Всплывающий список действий рядом с курсором или под кнопкой меню:
 * общее меню для строки меню и контекстного меню аудитории. На экране используется
 * один экземпляр; показ меню скрывает ранее открытое.
 */
public final class ContextMenu {

    /** Одна выбираемая строка меню. */
    public record Item(String text, Drawable icon, Runnable action) {
        public Item(String text, Runnable action) {
            this(text, null, action);
        }
    }

    private final UiTheme theme;
    private final Table table;
    /** Устанавливается, пока указатель внутри меню, чтобы щелчок снаружи мог его закрыть. */
    private boolean pointerInside;

    public ContextMenu(UiTheme theme) {
        this.theme = theme;
        table = new Table();
        table.setBackground(theme.popupBackground());
        table.pad(UiTheme.SPACE_XS);
        table.setVisible(false);
    }

    public Actor getActor() {
        return table;
    }

    public boolean isVisible() {
        return table.isVisible();
    }

    /**
     * Заменяет содержимое меню и показывает его левым верхним углом в заданных
     * координатах сцены. Ничего не показывает, если список элементов пуст.
     */
    public void show(Stage stage, float x, float y, Iterable<Item> items) {
        table.clearChildren();

        boolean any = false;
        for (Item item : items) {
            TextButton button = new TextButton(item.text(), theme.skin(), "menu-item");
            button.clearChildren();
            if (item.icon() != null) {
                button.add(new Image(item.icon())).padRight(UiTheme.SPACE_S);
            }
            button.add(button.getLabel()).expandX().left();
            button.addListener(new com.badlogic.gdx.scenes.scene2d.utils.ClickListener() {
                @Override
                public void clicked(InputEvent event, float cx, float cy) {
                    hide();
                    if (item.action() != null) {
                        item.action().run();
                    }
                }

                @Override
                public boolean touchDown(InputEvent event, float cx, float cy, int pointer, int button) {
                    pointerInside = true;
                    return super.touchDown(event, cx, cy, pointer, button);
                }

                @Override
                public boolean mouseMoved(InputEvent event, float cx, float cy) {
                    pointerInside = true;
                    return super.mouseMoved(event, cx, cy);
                }
            });
            // Подсветка и область нажатия занимают всю строку.
            table.add(button).growX().minHeight(UiTheme.CONTROL_H);
            table.row();
            any = true;
        }

        if (!any) {
            return;
        }
        table.pack();
        table.setPosition(x, y - table.getHeight());
        stage.addActor(table);
        table.toFront();
        table.setVisible(true);
        pointerInside = false;
    }

    public void hide() {
        table.setVisible(false);
    }

    /**
     * Вызывается общим обработчиком ввода сцены: закрывает меню при нажатии вне его.
     * Возвращает true, если меню обработало и поглотило нажатие,
     * поскольку указатель находился над строкой меню.
     */
    public boolean touchDown(float screenX, float screenY, int button) {
        if (!isVisible()) {
            return false;
        }
        Stage stage = table.getStage();
        if (stage == null) {
            return false;
        }
        Actor hit = stage.hit(screenX, screenY, true);
        boolean overMenu = hit != null && hit.isDescendantOf(table);
        if (!overMenu) {
            hide();
            return false;
        }
        return pointerInside;
    }

    /** Отмечает, что указатель сейчас находится внутри строк меню. */
    public void setPointerInside(boolean inside) {
        pointerInside = inside;
    }
}

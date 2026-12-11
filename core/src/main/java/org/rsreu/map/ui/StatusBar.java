package org.rsreu.map.ui;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;

/**
 * Стандартная нижняя строка состояния: текущий режим слева, выбранные этаж
 * и аудитория справа; временные сообщения на несколько секунд заменяют текст режима.
 */
public final class StatusBar {

    private static final float TRANSIENT_SECONDS = 5f;

    private final Table table;
    private final Label leftLabel;
    private final Label rightLabel;

    private String mode = "Режим: обычный";
    private String transientMessage;
    private float transientLeft;
    private String hint = "";

    public StatusBar(UiTheme theme) {
        table = new Table();
        table.setBackground(theme.statusBarBackground());
        table.setTouchable(Touchable.enabled);
        table.addListener(new com.badlogic.gdx.scenes.scene2d.utils.ClickListener() {
            @Override
            public boolean touchDown(com.badlogic.gdx.scenes.scene2d.InputEvent event,
                                     float x, float y, int pointer, int button) {
                // Поглощаем нажатия на полосу, исключая случайное перетаскивание камеры.
                return true;
            }
        });

        leftLabel = new Label(mode, theme.skin(), "hint");
        rightLabel = new Label("", theme.skin(), "hint");
        rightLabel.setEllipsis(true);

        table.add(leftLabel).left().pad(5, UiTheme.SPACE_L, 5, UiTheme.SPACE_L);
        Table spacer = new Table();
        table.add(spacer).growX();
        table.add(rightLabel).right().pad(5, UiTheme.SPACE_L, 5, UiTheme.SPACE_L).maxWidth(600);
    }

    public Actor getActor() {
        return table;
    }

    public void setMode(String mode) {
        this.mode = mode;
        refresh();
    }

    /** Показывает кратковременное сообщение (результат сохранения, ошибку) слева. */
    public void setTransient(String message) {
        transientMessage = message;
        transientLeft = TRANSIENT_SECONDS;
        refresh();
    }

    /** Задаёт постоянные сведения о выборе справа (обрезаются при избыточной длине). */
    public void setHint(String hint) {
        if (!hint.equals(this.hint)) {
            this.hint = hint;
            refresh();
        }
    }

    /** Обновляет таймер временного сообщения; вызывается из цикла отрисовки. */
    public void act(float delta) {
        if (transientLeft > 0f) {
            transientLeft -= delta;
            if (transientLeft <= 0f) {
                transientMessage = null;
                refresh();
            }
        }
    }

    private void refresh() {
        leftLabel.setText(transientMessage != null ? transientMessage : mode);
        rightLabel.setText(hint);
    }
}

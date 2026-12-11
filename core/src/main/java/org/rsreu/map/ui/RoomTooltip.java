package org.rsreu.map.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;

import org.rsreu.map.domain.campus.Space;

/**
 * Подсказка при наведении: показывает название и описание аудитории под курсором
 * рядом с указателем. Использует только экранные координаты Scene2D; читает
 * состояние наведения через контроллер и не обращается к 3D-сцене. Скрывается
 * над интерактивным интерфейсом и сама не принимает ввод, чтобы не блокировать выбор на карте.
 */
public final class RoomTooltip {

    private static final float WIDTH = 260f;
    private static final float OFFSET = 18f;
    private static final float MARGIN = 6f;

    private final Stage stage;
    private final Table container;
    private final Label titleLabel;
    private final Label descriptionLabel;
    private final Vector2 cursor = new Vector2();

    public RoomTooltip(UiTheme theme, Stage stage) {
        this.stage = stage;

        container = new Table();
        container.setBackground(theme.tooltipBackground());
        container.pad(UiTheme.SPACE_S, UiTheme.SPACE_M, UiTheme.SPACE_S, UiTheme.SPACE_M);

        titleLabel = new Label("", theme.skin(), "heading");
        descriptionLabel = new Label("", theme.skin(), "secondary");
        descriptionLabel.setWrap(true);

        container.add(titleLabel).left().row();
        container.add(descriptionLabel).left().width(WIDTH).row();

        container.setVisible(false);
        // Не принимает ввод: stage.hit не попадает в подсказку, поэтому она не блокирует
        // 3D-выбор под собой и не вызывает цикл скрытия и повторного появления с мерцанием.
        container.setTouchable(Touchable.disabled);
    }

    public Actor getActor() {
        return container;
    }

    /**
     * Обновляет подсказку за текущий кадр: показывает её у курсора для аудитории
     * под ним, иначе скрывает.
     *
     * @param hitbox имя выбранного узла хитбокса или {@code null}
     * @param space  метаданные хитбокса из манифеста или {@code null}
     */
    public void update(String hitbox, Space space) {
        if (hitbox == null || space == null || cursorOverUi()) {
            container.setVisible(false);
            return;
        }

        titleLabel.setText(space.displayName());
        String description = space.description();
        descriptionLabel.setText(description != null ? description : "");
        descriptionLabel.setVisible(description != null);
        container.pack();

        stage.screenToStageCoordinates(cursor.set(Gdx.input.getX(), Gdx.input.getY()));
        float x = cursor.x + OFFSET;
        float y = cursor.y - container.getHeight() - OFFSET;
        x = clamp(x, MARGIN, stage.getWidth() - container.getWidth() - MARGIN);
        y = clamp(y, MARGIN, stage.getHeight() - container.getHeight() - MARGIN);
        if (cursor.y - container.getHeight() - OFFSET < MARGIN) {
            // Не помещается под курсором: показываем над ним.
            y = clamp(cursor.y + OFFSET, MARGIN, stage.getHeight() - container.getHeight() - MARGIN);
        }
        container.setPosition(x, y);
        container.setVisible(true);
    }

    private boolean cursorOverUi() {
        stage.screenToStageCoordinates(cursor.set(Gdx.input.getX(), Gdx.input.getY()));
        return stage.hit(cursor.x, cursor.y, true) != null;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}

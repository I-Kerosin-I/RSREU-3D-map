package org.rsreu.map.ui;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;

import org.rsreu.map.controller.MapController;
import org.rsreu.map.domain.campus.Space;

import java.util.List;

/**
 * Временный список результатов под строкой поиска во время ввода запроса.
 * Показывает все совпадения с прокруткой. Щелчок по строке выбирает объект
 * на карте. Строки перестраиваются при поиске, а не каждый кадр. Они имеют
 * обычный фон панели и подсвечиваются только под курсором.
 */
public final class SearchResultsPanel {

    private final UiTheme theme;
    private final MapController controller;
    private final Table container;

    public SearchResultsPanel(UiTheme theme, MapController controller) {
        this.theme = theme;
        this.controller = controller;
        // padLeft отделяет строки от левой полосы прокрутки панели.
        container = new Table().top().left().padLeft(5f);
    }

    public Actor getActor() {
        return container;
    }

    /** Заменяет строки указанными результатами поиска. */
    public void update(List<Space> results) {
        container.clearChildren();

        if (results.isEmpty()) {
            Label label = new Label("Ничего не найдено", theme.skin(), "hint");
            container.add(label).left()
                .pad(UiTheme.SPACE_S, UiTheme.SPACE_M, UiTheme.SPACE_S, UiTheme.SPACE_M);
            container.row();
            return;
        }

        for (Space space : results) {
            container.add(resultRow(space)).growX().padBottom(UiTheme.SPACE_XS);
            container.row();
        }
    }

    /**
     * Строка результата: подсвечивается целиком (наведение и щелчки работают
     * и между подписями), а невидимая область справа от подписей
     * по-прежнему пропускает щелчки в 3D-сцену.
     */
    private Table resultRow(Space space) {
        Table row = new Table();
        row.setTouchable(Touchable.enabled);
        boolean selected = controller.getState().selectedRoomIds().contains(space.id().value());
        row.setBackground(selected ? theme.rowSelected() : theme.rowIdle());
        row.left();
        row.add(new Label(space.displayName(), theme.skin(), "default")).left();
        row.add(new Label("эт. " + space.floorId().value(), theme.skin(), "hint"))
            .left().padLeft(UiTheme.SPACE_S).padRight(UiTheme.SPACE_S);

        row.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                controller.selectObject(space, com.badlogic.gdx.scenes.scene2d.utils.UIUtils.ctrl());
            }

            @Override
            public void enter(InputEvent event, float x, float y, int pointer, Actor fromActor) {
                row.setBackground(selected ? theme.rowSelected() : theme.rowHover());
            }

            @Override
            public void exit(InputEvent event, float x, float y, int pointer, Actor toActor) {
                row.setBackground(selected ? theme.rowSelected() : theme.rowIdle());
            }
        });
        return row;
    }
}

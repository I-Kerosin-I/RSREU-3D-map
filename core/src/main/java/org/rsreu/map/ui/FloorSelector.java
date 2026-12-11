package org.rsreu.map.ui;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import org.rsreu.map.controller.MapController;
import org.rsreu.map.controller.MapUiState;
import org.rsreu.map.domain.campus.Campus;
import org.rsreu.map.domain.campus.Floor;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;

/** Подписи переключателей этажей берутся из данных кампуса; используется общее состояние выбора аудиторий. */
public final class FloorSelector {
    private final Table table = new Table();
    private final UiTheme theme;
    private final MapController controller;
    private final Map<String, TextButton> buttons = new LinkedHashMap<>();
    private Campus displayedCampus;

    public FloorSelector(UiTheme theme, MapController controller) {
        this.theme = theme;
        this.controller = controller;
        table.setName("floor-selector");
        table.setTouchable(com.badlogic.gdx.scenes.scene2d.Touchable.enabled);
        table.setBackground(theme.popupBackground());
        table.pad(UiTheme.SPACE_XS);
        controller.addStateListener(this::update);
        update(controller.getState());
    }

    public Actor getActor() { return table; }

    private void update(MapUiState state) {
        if (displayedCampus != controller.campus()) {
            displayedCampus = controller.campus();
            table.clearChildren();
            buttons.clear();
            table.add(new Label("Этаж", theme.skin(), "hint")).padBottom(UiTheme.SPACE_XS).row();
            addButton("Все", "");
            controller.floors().stream().sorted(Comparator.comparingInt(Floor::level).reversed())
                .forEach(floor -> addButton(floor.id().value(), floor.id().value()));
            table.setVisible(!controller.floors().isEmpty());
        }
        buttons.forEach((id, button) -> button.setChecked(id.equals(state.selectedFloorId() == null ? "" : state.selectedFloorId())));
    }

    private void addButton(String label, String id) {
        var style = new TextButton.TextButtonStyle(theme.skin().get("compact", TextButton.TextButtonStyle.class));
        style.checked = theme.rowSelected();
        style.checkedOver = style.checked;
        style.checkedFontColor = UiTheme.ACCENT;
        TextButton button = new TextButton(label, style);
        button.setName("floor:" + id);
        button.setProgrammaticChangeEvents(false);
        button.addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) {
                controller.selectFloor(id.isEmpty() ? null : id);
            }
        });
        buttons.put(id, button);
        table.add(button).width(44).height(32).padBottom(2).row();
    }
}

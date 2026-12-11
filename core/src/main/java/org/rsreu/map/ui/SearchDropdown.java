package org.rsreu.map.ui;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Container;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.ImageButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.badlogic.gdx.utils.Array;
import org.rsreu.map.schedule.ScheduleOption;

import java.util.List;
import java.util.function.Consumer;

/** Всплывающий справочник с поиском и прокруткой, закреплённый под полем ввода. */
public final class SearchDropdown extends Table {
    private final TextField field;
    private final Table popup = new Table();
    private final Container<Actor> popupContent = new Container<Actor>().fill().minSize(0);
    private final com.badlogic.gdx.scenes.scene2d.ui.List<ScheduleOption> list;
    private final ScrollPane scroll;
    private final Label status;
    private final Consumer<ScheduleOption> selected;
    private final Vector2 anchor = new Vector2();
    private List<ScheduleOption> options = List.of();
    private ScheduleOption selectedOption;
    private boolean ready, mutating, closing;
    private String error;

    private final InputListener outsideListener = new InputListener() {
        @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
            Actor target = event.getTarget();
            if (!target.isDescendantOf(SearchDropdown.this) && !target.isDescendantOf(popup)) hidePopup();
            return false;
        }
    };

    public SearchDropdown(UiTheme theme, String name, String hint, Consumer<ScheduleOption> selected) {
        this.selected = selected;
        field = new TextField("", theme.skin());
        field.setName(name);
        field.setMessageText(hint);
        field.setOnlyFontChars(false);
        field.setFocusTraversal(false);
        field.setMaxLength(100);
        field.setProgrammaticChangeEvents(true);
        add(field).growX().minWidth(0).height(32);
        var ink = theme.flat(UiTheme.TEXT_SECONDARY);
        var chevron = new com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable() {
            @Override public void draw(com.badlogic.gdx.graphics.g2d.Batch batch, float x, float y, float width, float height) {
                for (int i = 0; i < 4; i++) {
                    float stripe = 7 - 2 * i;
                    ink.draw(batch, x + (width - stripe) / 2, y + height / 2 + 1 - i, stripe, 1);
                }
            }
        };
        chevron.setMinSize(12, 12);
        var openStyle = new ImageButton.ImageButtonStyle();
        openStyle.up = theme.fieldBackground();
        openStyle.over = theme.fieldBackgroundFocused();
        openStyle.down = theme.rowSelected();
        openStyle.imageUp = chevron;
        ImageButton open = new ImageButton(openStyle);
        open.setName(name + "-open");
        add(open).width(28).height(32).padLeft(2);
        open.addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) {
                if (popup.getStage() != null) hidePopup();
                else {
                    if (getStage() != null) getStage().setKeyboardFocus(field);
                    showPopup();
                }
            }
        });
        popup.setName(name + "-popup");
        popup.setBackground(theme.popupBackground());
        popup.setTouchable(com.badlogic.gdx.scenes.scene2d.Touchable.enabled);
        popup.pad(UiTheme.SPACE_XS);
        popup.add(popupContent).grow().minSize(0);
        list = new com.badlogic.gdx.scenes.scene2d.ui.List<>(theme.skin());
        list.setName(name + "-options");
        list.getSelection().setProgrammaticChangeEvents(false);
        scroll = new ScrollPane(list, theme.skin());
        scroll.setScrollingDisabled(true, false);
        scroll.setFadeScrollBars(false);
        scroll.setOverscroll(false, false);
        scroll.setFlickScroll(false);
        status = new Label("Загрузка списка…", theme.skin(), "hint");
        status.setName(name + "-status");
        status.setWrap(true);
        list.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                int index = list.getItemIndexAt(y);
                if (index >= 0) choose(list.getItems().get(index));
            }
        });
        field.addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) {
                if (mutating) return;
                selectedOption = null;
                filter();
                if (getStage() != null && getStage().getKeyboardFocus() == field) showPopup();
            }
        });
        field.addListener(new FocusListener() {
            @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) {
                if (closing || mutating) return;
                if (focused) showPopup();
                else if (event.getRelatedActor() == null || !event.getRelatedActor().isDescendantOf(popup)) hidePopup();
            }
        });
        field.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) { showPopup(); }
        });
        // Перехватываем навигацию до того, как TextField поглотит клавиши перемещения курсора.
        field.addCaptureListener(new InputListener() {
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (keycode == Input.Keys.ESCAPE && popup.getStage() != null) {
                    hidePopup(); event.stop(); return true;
                }
                if (keycode == Input.Keys.TAB) { hidePopup(); return false; }
                if (keycode == Input.Keys.UP || keycode == Input.Keys.DOWN) {
                    showPopup();
                    int count = list.getItems().size;
                    if (count > 0) {
                        int index = list.getSelectedIndex();
                        index = Math.floorMod(index + (keycode == Input.Keys.UP ? -1 : 1), count);
                        list.setSelectedIndex(index);
                        float y = list.getHeight() - (index + 1) * list.getItemHeight();
                        scroll.scrollTo(0, y, 1, list.getItemHeight());
                    }
                    event.stop(); return true;
                }
                if (keycode == Input.Keys.ENTER || keycode == Input.Keys.NUMPAD_ENTER) {
                    ScheduleOption option = popup.getStage() != null && ready ? list.getSelected() : resolveSelection();
                    if (option != null) choose(option);
                    event.stop(); return true;
                }
                return false;
            }
        });
        filter();
    }

    public TextField field() { return field; }
    public boolean isReady() { return ready; }
    public String error() { return error; }

    public void setLoading() {
        ready = false; error = null;
        filter();
    }

    public void setOptions(List<ScheduleOption> entries) {
        options = entries.stream().filter(entry -> entry.id() > 0).toList();
        ready = true; error = null;
        filter();
    }

    public void setError(String error) {
        ready = false; this.error = error;
        filter();
    }

    /** Точно введённые подписи принимаются только при однозначном соответствии одному элементу. */
    public ScheduleOption resolveSelection() {
        if (!ready) return null;
        if (selectedOption != null && selectedOption.hasLabel(field.getText())) return selectedOption;
        List<ScheduleOption> exact = options.stream().filter(option -> option.hasLabel(field.getText())).toList();
        return exact.size() == 1 ? exact.get(0) : null;
    }

    private void filter() {
        Array<ScheduleOption> filtered = new Array<>();
        if (ready) for (ScheduleOption option : options) if (option.matches(field.getText())) filtered.add(option);
        list.setItems(filtered);
        if (filtered.size > 0) {
            list.setSelectedIndex(0);
            popupContent.setActor(scroll);
            scroll.setScrollY(0);
        } else {
            status.setText(error != null ? error + "\nНажмите «Обновить», чтобы повторить." : ready ? "Ничего не найдено" : "Загрузка списка…");
            popupContent.setActor(status);
        }
        if (popup.getStage() != null) positionPopup();
    }

    public void showPopup() {
        Stage stage = getStage();
        if (stage == null || !visibleInHierarchy()) return;
        if (popup.getStage() == null) {
            stage.addActor(popup);
            stage.addCaptureListener(outsideListener);
        }
        popup.toFront();
        positionPopup();
        stage.setScrollFocus(popupContent.getActor() == scroll ? scroll : popup);
    }

    public void hidePopup() {
        if (closing) return;
        closing = true;
        Stage stage = popup.getStage();
        if (stage != null) {
            stage.removeCaptureListener(outsideListener);
            if (stage.getScrollFocus() == scroll) stage.setScrollFocus(null);
            popup.remove();
        }
        closing = false;
    }

    /** Вызывается после обновления панелей прокрутки, чтобы открытый список сохранял управление колесом. */
    public void updatePopup() {
        if (popup.getStage() == null) return;
        if (getStage() == null || !visibleInHierarchy()) { hidePopup(); return; }
        positionPopup();
        getStage().setScrollFocus(popupContent.getActor() == scroll ? scroll : popup);
    }

    private void choose(ScheduleOption option) {
        Stage stage = getStage();
        mutating = true;
        selectedOption = option;
        field.setText(option.label());
        filter();
        hidePopup();
        if (stage != null) stage.setKeyboardFocus(field);
        mutating = false;
        selected.accept(option);
    }

    private void positionPopup() {
        Stage stage = popup.getStage();
        if (stage == null) return;
        localToStageCoordinates(anchor.setZero());
        float width = Math.max(1, Math.min(Math.max(getWidth(), 336), stage.getWidth() - anchor.x - 4));
        list.validate();
        float contentHeight = list.getItems().isEmpty() ? 64 : Math.min(8, list.getItems().size) * list.getItemHeight();
        float height = Math.max(1, Math.min(contentHeight + 8, Math.max(1, anchor.y - 8)));
        popup.setBounds(Math.max(4, anchor.x), anchor.y - height - 4, width, height);
        popup.validate();
        scroll.validate();
    }

    private boolean visibleInHierarchy() {
        for (Actor actor = this; actor != null; actor = actor.getParent()) if (!actor.isVisible()) return false;
        return true;
    }
}

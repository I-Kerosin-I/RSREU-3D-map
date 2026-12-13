package org.rsreu.map.ui;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;

import java.util.List;

/**
 * Стандартная верхняя панель окна: строка меню (Файл / Режим / Вид)
 * с названием приложения справа. Выпадающие меню используют общий {@link ContextMenu}.
 */
public final class TopBar {

    /** Команды верхней панели; реализуются связующим кодом HUD / игры. */
    public interface Listener {
        void onEditModeChanged(boolean editMode);

        void onObjectsPanelToggled(boolean visible);

        void onSchedulePanelToggled(boolean visible);

        void onSaveManifest();

        void onChooseManifest(ManifestFileDialog.Operation operation);

        void onExit();
    }

    private final Table table;
    private final ContextMenu menu;
    private final UiTheme theme;
    private Listener listener;

    private TextButton fileButton;
    private TextButton modeButton;
    private TextButton viewButton;

    private boolean editMode;
    private boolean objectsVisible = true;
    private boolean scheduleVisible;

    public TopBar(UiTheme theme, ContextMenu menu) {
        this.theme = theme;
        this.menu = menu;

        table = new Table();
        table.setBackground(theme.menuBarBackground());
        table.setTouchable(com.badlogic.gdx.scenes.scene2d.Touchable.enabled);
        // Поглощаем нажатия на полосы: панели интерфейса не должны
        // перетаскивать камеру за ними.
        table.addListener(new ClickListener() {
            @Override
            public boolean touchDown(com.badlogic.gdx.scenes.scene2d.InputEvent event,
                                     float x, float y, int pointer, int button) {
                return true;
            }
        });

        buildMenuRow();
    }

    private void buildMenuRow() {
        fileButton = menuButton("Файл", this::showFileMenu);
        modeButton = menuButton("Режим", this::showModeMenu);
        viewButton = menuButton("Вид", this::showViewMenu);

        Table menuRow = new Table();
        menuRow.add(fileButton).left().height(28f);
        menuRow.add(modeButton).left().height(28f);
        menuRow.add(viewButton).left().height(28f);
        menuRow.add().growX();
        menuRow.add(new com.badlogic.gdx.scenes.scene2d.ui.Label("RSREU 3D Map", theme.skin(), "caption"))
            .right().padRight(UiTheme.SPACE_L);
        menuRow.left();

        table.add(menuRow).growX().pad(4, 4, 4, 4);
        table.row();
    }

    private TextButton menuButton(String text, Runnable onClick) {
        TextButton button = new TextButton(text, theme.skin(), "menu-item");
        button.setRound(false);
        button.addListener(new ClickListener() {
            @Override
            public void clicked(com.badlogic.gdx.scenes.scene2d.InputEvent event, float x, float y) {
                onClick.run();
            }
        });
        return button;
    }

    private void showFileMenu() {
        showUnder(fileButton, List.of(
            new ContextMenu.Item("Сохранить манифест", () -> {
                if (listener != null) {
                    listener.onSaveManifest();
                }
            }),
            new ContextMenu.Item("Импортировать манифест…", () -> {
                if (listener != null) listener.onChooseManifest(ManifestFileDialog.Operation.IMPORT);
            }),
            new ContextMenu.Item("Экспортировать манифест…", () -> {
                if (listener != null) listener.onChooseManifest(ManifestFileDialog.Operation.EXPORT);
            }),
            new ContextMenu.Item("Выход", () -> {
                if (listener != null) {
                    listener.onExit();
                }
            })
        ));
    }

    private void showModeMenu() {
        showUnder(modeButton, List.of(
            new ContextMenu.Item("Обычный режим", theme.menuRadio(!editMode), () -> notifyEditMode(false)),
            new ContextMenu.Item("Режим редактора", theme.menuRadio(editMode), () -> notifyEditMode(true))
        ));
    }

    private void showViewMenu() {
        showUnder(viewButton, List.of(
            new ContextMenu.Item("Панель объектов", theme.menuCheck(objectsVisible), this::notifyObjectsToggled),
            new ContextMenu.Item(editMode ? "Панель редактора" : "Панель расписания",
                theme.menuCheck(scheduleVisible), this::notifyScheduleToggled)
        ));
    }

    /** Показывает выпадающее меню верхним краем сразу под указанной кнопкой. */
    private void showUnder(Actor button, List<ContextMenu.Item> items) {
        com.badlogic.gdx.scenes.scene2d.Stage stage = button.getStage();
        if (stage == null) {
            return;
        }
        com.badlogic.gdx.math.Vector2 top = button.localToStageCoordinates(new com.badlogic.gdx.math.Vector2());
        menu.show(stage, top.x, top.y, items);
    }

    private void notifyEditMode(boolean value) {
        if (listener != null) {
            listener.onEditModeChanged(value);
        }
    }

    private void notifyObjectsToggled() {
        if (listener != null) {
            listener.onObjectsPanelToggled(!objectsVisible);
        }
    }

    private void notifyScheduleToggled() {
        if (listener != null) {
            listener.onSchedulePanelToggled(!scheduleVisible);
        }
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /** Синхронизирует отметки меню «Режим» с состоянием приложения. */
    public void setEditMode(boolean editMode) {
        this.editMode = editMode;
    }

    public void setObjectsVisible(boolean visible) {
        objectsVisible = visible;
    }

    public void setScheduleVisible(boolean visible) {
        scheduleVisible = visible;
    }

    public Actor getActor() {
        return table;
    }
}

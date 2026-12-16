package org.rsreu.map.ui;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Container;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Tree;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.utils.UIUtils;

import org.rsreu.map.controller.MapController;
import org.rsreu.map.controller.MapUiState;
import org.rsreu.map.domain.campus.Campus;
import org.rsreu.map.domain.campus.Space;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Дерево навигации группирует зарегистрированные в редакторе объекты по типу
 * и, при необходимости, значению атрибута. Строки оформлены сдержанно: типы жирным,
 * аудитории вторичным цветом; наведение осветляет строку, выбор даёт приглушённый фон.
 * Щелчок по аудитории выбирает её на карте (каждый щелчок повторяет перелёт камеры).
 * Щелчок по ветке выделяет её аудитории на разных этажах. Визуальный выбор
 * следует состоянию приложения, включая сброс по Escape или щелчку в сцене.
 */
public final class ObjectBrowserPanel {

    /** Уведомляется о правом щелчке по строке аудитории: (аудитория, координаты сцены). */
    public interface RoomContextMenuHandler {

        void onRoomContextMenu(Space space, float stageX, float stageY);
    }

    private final UiTheme theme;
    private final MapController controller;
    private final ChipTree tree;
    private RoomContextMenuHandler roomContextMenuHandler;

    /** Листья по идентификатору аудитории для синхронизации визуального выбора с состоянием приложения. */
    private final Map<String, BrowserNode> nodesByRoomId = new HashMap<>();
    /** Узлы типов и подгрупп с ключами, не зависящими от отображаемых подписей. */
    private final Map<GroupKey, BrowserNode> nodesByGroupKey = new HashMap<>();
    private Campus displayedCampus;
    /** Узел, строка которого подсвечена цветом выбора. */
    private BrowserNode styledNode;
    private final java.util.Set<BrowserNode> selectedRows = new java.util.HashSet<>();
    /** Узел, строка которого подсвечена при наведении. */
    private BrowserNode hoveredNode;

    public ObjectBrowserPanel(UiTheme theme, MapController controller) {
        this.theme = theme;
        this.controller = controller;

        tree = new ChipTree(theme.skin());
        // Отделяет строки от левой полосы прокрутки панели.
        tree.setPadding(5f, 5f);
        // -1: обработчик принимает все кнопки мыши — левая выбирает, правая открывает
        // контекстное меню аудитории (конструктор по умолчанию молча отбрасывает
        // все щелчки, кроме левого).
        tree.addListener(new ClickListener(-1) {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (event.getButton() == Input.Buttons.RIGHT) {
                    notifyRoomContextMenu(event, y);
                    return;
                }
                onNodeClicked(x, y);
            }
        });
        controller.addStateListener(this::update);
        update(controller.getState());
    }

    /** Дерево объектов, обёрнутое в панель вертикальной прокрутки. */
    public ScrollPane getActor() {
        ScrollPane pane = new ContentScrollPane(tree, theme.skin(), false);
        pane.setScrollingDisabled(true, false);
        pane.setFadeScrollBars(false);
        return pane;
    }

    /** Подключает получателя правого щелчка по строке аудитории в дереве. */
    public void setRoomContextMenuHandler(RoomContextMenuHandler handler) {
        roomContextMenuHandler = handler;
    }

    private void update(MapUiState state) {
        Campus campus = controller.campus();
        if (displayedCampus != campus) {
            rebuild(campus, state.selectedRoomId());
            displayedCampus = campus;
        }
        syncSelection(state.selectedRoomIds(), state.selectedCategoryId(), state.selectedSubcategoryId());
    }

    /** Импортированные аудитории доступны для поиска, но строки есть только у зарегистрированных в редакторе. */
    private void rebuild(Campus campus, String selectedRoomId) {
        Map<GroupKey, Boolean> expanded = new HashMap<>();
        nodesByGroupKey.forEach((key, node) -> expanded.put(key, node.isExpanded()));
        BrowserNode oldRoom = selectedRoomId == null ? null : nodesByRoomId.get(selectedRoomId);
        GroupKey oldParent = oldRoom == null ? null : oldRoom.getParent().groupKey;

        tree.clearChildren();
        nodesByRoomId.clear();
        nodesByGroupKey.clear();
        styledNode = null;
        selectedRows.clear();
        hoveredNode = null;

        campus.getAllSpaces().stream()
//            .filter(Space::edited)
            .sorted(Comparator.comparing((Space space) -> space.objectType().name())
                .thenComparing(space -> space.objectType().id())
                .thenComparing(MapController::objectGroupId, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Space::displayName)
                .thenComparing(space -> space.id().value()))
            .forEachOrdered(this::addSpace);

        nodesByGroupKey.forEach((key, node) ->
            node.setExpanded(expanded.getOrDefault(key, key.subgroupId() == null)));
        BrowserNode selectedRoom = selectedRoomId == null ? null : nodesByRoomId.get(selectedRoomId);
        if (selectedRoom != null && !Objects.equals(oldParent, selectedRoom.getParent().groupKey)) {
            selectedRoom.expandTo();
        }
    }

    private void addSpace(Space space) {
        String typeId = space.objectType().id();
        BrowserNode typeNode = nodesByGroupKey.computeIfAbsent(new GroupKey(typeId, null), key -> {
            BrowserNode node = branch(space.objectType().name(), "heading", key);
            tree.add(node);
            return node;
        });
        String subgroupId = MapController.objectGroupId(space);
        BrowserNode parent = subgroupId == null ? typeNode : nodesByGroupKey.computeIfAbsent(
            new GroupKey(typeId, subgroupId), key -> {
                BrowserNode node = branch(space.objectGroup(), "tree-sub", key);
                typeNode.add(node);
                return node;
            });
        parent.add(leaf(space));
    }

    /**
     * Согласует визуальный выбор с состоянием приложения: выбранная аудитория,
     * выбранная категория или ничего. Выбранная строка имеет фон выделения
     * и более яркий текст.
     */
    private void syncSelection(java.util.List<String> selectedRoomIds, String typeId, String subgroupId) {
        BrowserNode node = null;
        var previousRows = new java.util.HashSet<>(selectedRows);
        selectedRows.clear();
        for (String id : selectedRoomIds) {
            BrowserNode selected = nodesByRoomId.get(id);
            if (selected != null) {
                selectedRows.add(selected);
                selected.expandTo();
            }
        }
        if (!selectedRoomIds.isEmpty()) {
            node = nodesByRoomId.get(selectedRoomIds.get(selectedRoomIds.size() - 1));
        } else if (typeId != null) {
            node = nodesByGroupKey.get(new GroupKey(typeId, subgroupId));
        }
        if (node != styledNode) {
            BrowserNode previous = styledNode;
            styledNode = node;
            if (previous != null) {
                applyRowStyle(previous);
            }
            if (node != null) {
                applyRowStyle(node);
            }
        }
        previousRows.addAll(selectedRows);
        previousRows.forEach(this::applyRowStyle);
        tree.getSelection().clear();
        if (selectedRows.isEmpty() && node != null) tree.getSelection().add(node);
        else selectedRows.forEach(selected -> tree.getSelection().add(selected));
    }

    private void onNodeClicked(float x, float y) {
        BrowserNode node = tree.getNodeAt(y);
        if (node == null) {
            return;
        }
        if (node.hasChildren() && x < node.getActor().getX()) {
            // Щелчок по треугольной стрелке раскрытия: дерево переключает ветку без выбора.
            return;
        }
        if (node.space != null) {
            controller.selectObject(node.space, UIUtils.ctrl());
        } else {
            controller.selectCategory(node.groupKey.typeId(), node.groupKey.subgroupId());
        }
    }

    /** Правая кнопка по строке аудитории: игровой слой открывает контекстное меню аудитории. */
    private void notifyRoomContextMenu(InputEvent event, float y) {
        if (roomContextMenuHandler == null) {
            return;
        }
        BrowserNode node = tree.getNodeAt(y);
        if (node == null || node.space == null) {
            return;
        }
        roomContextMenuHandler.onRoomContextMenu(node.space, event.getStageX(), event.getStageY());
    }

    private BrowserNode branch(String text, String style, GroupKey key) {
        BrowserNode node = new BrowserNode(rowLabel(text, style), style, key, null);
        trackHover(node);
        return node;
    }

    private BrowserNode leaf(Space space) {
        BrowserNode node = new BrowserNode(rowLabel(space.displayName(), "secondary"),
            "secondary", null, space);
        trackHover(node);
        nodesByRoomId.put(space.id().value(), node);
        return node;
    }

    /** Текстовая подпись в собственном контейнере строки для наведения и выбора. */
    private Container<Label> rowLabel(String text, String style) {
        Label label = new Label(text, theme.skin(), style);
        Container<Label> container = new Container<>(label);
        // Контейнеры по умолчанию имеют Touchable.childrenOnly, поэтому всё,
        // кроме самого текста, не реагировало бы на щелчки и наведение.
        container.setTouchable(Touchable.enabled);
        container.setBackground(theme.rowIdle());
        return container;
    }

    /**
     * Добавляет подсветку строки при наведении: осветляет строку под курсором,
     * сохраняя для выбранной строки фон выделения.
     */
    private void trackHover(BrowserNode node) {
        node.chip.addListener(new com.badlogic.gdx.scenes.scene2d.InputListener() {
            @Override
            public void enter(InputEvent event, float x, float y, int pointer, Actor fromActor) {
                hoveredNode = node;
                applyRowBackground(node);
            }

            @Override
            public void exit(InputEvent event, float x, float y, int pointer, Actor toActor) {
                if (hoveredNode == node) {
                    hoveredNode = null;
                }
                applyRowBackground(node);
            }
        });
    }

    /** Фон наведения и выбора одной строки. */
    private void applyRowBackground(BrowserNode node) {
        node.chip.setBackground(node == styledNode || selectedRows.contains(node) ? theme.rowSelected()
            : node == hoveredNode ? theme.rowHover() : theme.rowIdle());
    }

    /**
     * Обновляет оформление строки по текущему выбору: выбранная аудитория
     * меняет вторичный цвет текста на основной.
     */
    private void applyRowStyle(BrowserNode node) {
        node.label.setStyle(node == styledNode || selectedRows.contains(node) ? node.selectedStyle
            : theme.skin().get(node.style, Label.LabelStyle.class));
        applyRowBackground(node);
    }

    private record GroupKey(String typeId, String subgroupId) { }

    /** Ветки хранят постоянный ключ дерева, листья — метаданные аудитории. */
    private static final class BrowserNode extends Tree.Node<BrowserNode, String, Container<Label>> {

        final Container<Label> chip;
        final Label label;
        final String style;
        final Label.LabelStyle selectedStyle;
        final GroupKey groupKey;
        final Space space;

        BrowserNode(Container<Label> chip, String style, GroupKey groupKey, Space space) {
            super(chip);
            this.chip = chip;
            this.label = chip.getActor();
            this.style = style;
            this.selectedStyle = new Label.LabelStyle(label.getStyle());
            this.selectedStyle.fontColor = UiTheme.ACCENT;
            this.groupKey = groupKey;
            this.space = space;
        }
    }

    /**
     * Дерево, строки которого реагируют на попадание только там, где нарисованы:
     * подписи строк и полосы стрелок раскрытия. Обычный Tree захватывает все свои границы,
     * поэтому щелчки и колесо в пустом месте справа от строк не достигали бы 3D-сцены.
     */
    private static final class ChipTree extends Tree<BrowserNode, String> {

        ChipTree(Skin skin) {
            super(skin, "tree");
        }

        @Override
        public Actor hit(float x, float y, boolean touchable) {
            Actor hit = super.hit(x, y, touchable);
            if (hit != this) {
                return hit; // попадание в подпись строки (или её контейнер)
            }
            // Попадание в само дерево: учитываем только полосу стрелки раскрытия узла
            // с потомками; остальная часть строки пропускает ввод.
            BrowserNode node = getNodeAt(y);
            if (node != null && node.hasChildren() && x < node.getActor().getX()) {
                return this;
            }
            return null;
        }
    }
}

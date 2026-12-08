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
 * The navigation tree groups editor-registered objects by type and, where
 * applicable, by attribute value. Rows are quiet text lines: types in bold,
 * rooms in the secondary color; a hovered row lightens and a selected row
 * carries the muted selection wash. Clicking a room selects it on the map
 * (each click re-runs the camera flight). Clicking a branch highlights its
 * rooms across floors. The visual selection follows the application state,
 * including when Escape or a scene click clears it.
 */
public final class ObjectBrowserPanel {

    /** Notified when a room row is right-clicked: (room, stage coordinates). */
    public interface RoomContextMenuHandler {

        void onRoomContextMenu(Space space, float stageX, float stageY);
    }

    private final UiTheme theme;
    private final MapController controller;
    private final ChipTree tree;
    private RoomContextMenuHandler roomContextMenuHandler;

    /** Leaves by room id, for syncing the visual selection with the app state. */
    private final Map<String, BrowserNode> nodesByRoomId = new HashMap<>();
    /** Type and subgroup nodes keyed independently of their display labels. */
    private final Map<GroupKey, BrowserNode> nodesByGroupKey = new HashMap<>();
    private Campus displayedCampus;
    /** The node whose row is lit with the selection color. */
    private BrowserNode styledNode;
    private final java.util.Set<BrowserNode> selectedRows = new java.util.HashSet<>();
    /** The node whose row carries the hover highlight. */
    private BrowserNode hoveredNode;

    public ObjectBrowserPanel(UiTheme theme, MapController controller) {
        this.theme = theme;
        this.controller = controller;

        tree = new ChipTree(theme.skin());
        // Keeps the rows away from the left scrollbar of the pane.
        tree.setPadding(5f, 5f);
        // -1: the listener accepts every mouse button — the left one selects,
        // the right one opens the room context menu (the default constructor
        // silently drops everything but the left click).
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

    /** The browser wrapped in a vertically scrolling pane. */
    public ScrollPane getActor() {
        ScrollPane pane = new ContentScrollPane(tree, theme.skin(), false);
        pane.setScrollingDisabled(true, false);
        pane.setFadeScrollBars(false);
        return pane;
    }

    /** Wires the receiver of a right-click on a room row of the hierarchy. */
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

    /** Imported rooms remain searchable, but only editor-registered rooms have rows. */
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
            .filter(Space::edited)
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
     * Aligns the visual selection with the application state: the selected room,
     * the selected category, or nothing. The selected row carries the selection
     * wash and a brighter text.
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
            // Click on the triangular expansion arrow: the tree toggles it, no
            // selection.
            return;
        }
        if (node.space != null) {
            controller.selectObject(node.space, UIUtils.ctrl());
        } else {
            controller.selectCategory(node.groupKey.typeId(), node.groupKey.subgroupId());
        }
    }

    /** Right-click on a room row: the game layer opens the room context menu. */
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

    /** A text label on its own row container: the hover / selection carrier. */
    private Container<Label> rowLabel(String text, String style) {
        Label label = new Label(text, theme.skin(), style);
        Container<Label> container = new Container<>(label);
        // Containers are Touchable.childrenOnly by default, which would make
        // everything but the text itself dead to clicks and hover.
        container.setTouchable(Touchable.enabled);
        container.setBackground(theme.rowIdle());
        return container;
    }

    /**
     * Adds the hover highlight of a row: lightens the row under the cursor,
     * leaving the selected row to the selection wash.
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

    /** Hover + selection background of one row. */
    private void applyRowBackground(BrowserNode node) {
        node.chip.setBackground(node == styledNode || selectedRows.contains(node) ? theme.rowSelected()
            : node == hoveredNode ? theme.rowHover() : theme.rowIdle());
    }

    /**
     * Restyles one row for its current selection state: the selected room
     * brightens from the secondary color to the full text color.
     */
    private void applyRowStyle(BrowserNode node) {
        node.label.setStyle(node == styledNode || selectedRows.contains(node) ? node.selectedStyle
            : theme.skin().get(node.style, Label.LabelStyle.class));
        applyRowBackground(node);
    }

    private record GroupKey(String typeId, String subgroupId) { }

    /** Branches carry their stable tree key; leaves carry the room metadata. */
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
     * Tree whose rows are hittable only where they are drawn: the row labels
     * and the expansion-arrow strips. The plain Tree claims its whole bounds,
     * so clicks and the wheel in the empty space right of the rows would never
     * reach the 3D scene.
     */
    private static final class ChipTree extends Tree<BrowserNode, String> {

        ChipTree(Skin skin) {
            super(skin, "tree");
        }

        @Override
        public Actor hit(float x, float y, boolean touchable) {
            Actor hit = super.hit(x, y, touchable);
            if (hit != this) {
                return hit; // a row label (or its container) was hit
            }
            // The tree itself was hit: only the expansion-arrow strip of a node
            // with children counts, the rest of the row passes through.
            BrowserNode node = getNodeAt(y);
            if (node != null && node.hasChildren() && x < node.getActor().getX()) {
                return this;
            }
            return null;
        }
    }
}

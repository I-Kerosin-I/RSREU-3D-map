package org.rsreu.map.render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.collision.Ray;
import org.rsreu.map.input.Picking;
import org.rsreu.map.input.RoomPicker;
import org.rsreu.map.input.WorkArea;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Coordinates the interactive floor isolation and room highlighting.
 * <p>
 * Before a floor is selected (click) the hovered floor is shown opaque while all
 * other floors and the shell are dimmed, following the cursor. After a click the
 * selection is locked: only the selected floor stays visible and the cursor only
 * controls the accent highlight of the hitbox below it. A room selected through
 * the UI ({@link #selectRoom}) stays highlighted for as long as the selection
 * lives, independent of where the cursor points. {@link #showCategory} highlights
 * every room of a category over the equally dimmed building, across all floors.
 * {@link #clearSelection()} (Escape or a click on empty space) returns to the
 * normal fully opaque state.
 */
public final class RoomHighlighter {

    private final PerspectiveCamera camera;
    private final WorkArea workArea;
    private final RoomPicker picker;
    private final RoomMaterialManager materials;

    private String lockedFloor;
    private String hoveredFloor;
    private String hoveredHitbox;
    /** The room selected through the UI; highlighted independently of the hover. */
    private List<String> selectedHitboxes = List.of();
    /** Non-null while category mode is on: every hitbox to keep highlighted. */
    private List<String> categoryHitboxes;

    /** Notified when the 3D side discards a UI-made selection (Escape, click). */
    private Runnable selectionClearedCallback;

    /** Notified when a room hitbox is clicked: the game layer publishes the
     *  same application state a hierarchy click would. */
    private java.util.function.BiPredicate<String, Boolean> roomClickedHandler;

    public RoomHighlighter(PerspectiveCamera camera, WorkArea workArea, RoomPicker picker,
                           RoomMaterialManager materials) {
        this.camera = camera;
        this.workArea = workArea;
        this.picker = picker;
        this.materials = materials;
    }

    /**
     * Wires the callback fired when the scene itself discards the selection made
     * through the UI, so the menu can drop its visual selection as well.
     */
    public void setSelectionClearedCallback(Runnable callback) {
        selectionClearedCallback = callback;
    }

    /**
     * Wires the callback fired when a room hitbox is clicked. The game layer
     * looks the room up in the manifest and publishes the same application
     * state a hierarchy click would (highlight, camera flight, tree selection).
     */
    public void setRoomClickedHandler(java.util.function.BiPredicate<String, Boolean> handler) {
        roomClickedHandler = handler;
    }

    /**
     * The hitbox node name currently accent-highlighted by the hover, or
     * {@code null}. Read by the UI layer to show the hover tooltip.
     */
    public String hoveredHitbox() {
        return hoveredHitbox;
    }

    /**
     * The locked (selected) floor node name, or {@code null} when no floor is
     * selected.
     */
    public String lockedFloor() {
        return lockedFloor;
    }

    /**
     * Called on mouse movement. Updates the floor isolation and the accent
     * highlight of the room under the cursor; after a floor is selected the
     * cursor only controls the hover highlight, the UI-selected room stays lit.
     */
    public void onMouseMoved(int screenX, int screenY) {
        if (!workArea.containsScreen(screenX, screenY, Gdx.graphics.getHeight())) {
            clearHover();
            return;
        }
        if (camera == null) {
            return;
        }
        camera.update();
        String hitbox = pickVisibleHitbox(Picking.getPickRay(camera, workArea, screenX, screenY));

        if (categoryHitboxes != null) {
            // Category mode: no floor isolation, the hover state only feeds the
            // tooltip; the category highlights are cursor-independent.
            hoveredHitbox = hitbox;
            return;
        }

        if (lockedFloor == null && selectedHitboxes.isEmpty()) {
            String floor = hitbox == null ? null : picker.floorOf(hitbox);
            if (!Objects.equals(floor, hoveredFloor)) {
                hoveredFloor = floor;
                materials.resetAll();
                if (floor != null) {
                    materials.applyHover(floor);
                }
            }
            // The accent highlight follows the cursor in the normal state too:
            // resetAll above cleared it whenever the floor changed.
            if (!Objects.equals(hitbox, hoveredHitbox)) {
                if (hoveredHitbox != null) {
                    materials.setHitboxHighlighted(hoveredHitbox, false);
                }
                hoveredHitbox = hitbox;
                if (hitbox != null) {
                    materials.setHitboxHighlighted(hitbox, true);
                }
            }
        } else {
            if (!Objects.equals(hitbox, hoveredHitbox)) {
                // The UI-selected room keeps its highlight wherever the cursor goes.
                if (hoveredHitbox != null && !selectedHitboxes.contains(hoveredHitbox)) {
                    materials.setHitboxHighlighted(hoveredHitbox, false);
                }
                hoveredHitbox = hitbox;
                if (hitbox != null) {
                    materials.setHitboxHighlighted(hitbox, true);
                }
            }
        }
    }

    /** Clears pointer feedback without disturbing room, floor or category selection. */
    public void clearHover() {
        if (categoryHitboxes == null) {
            if (hoveredHitbox != null && !selectedHitboxes.contains(hoveredHitbox)) {
                materials.setHitboxHighlighted(hoveredHitbox, false);
            }
            if (lockedFloor == null && selectedHitboxes.isEmpty() && hoveredFloor != null) {
                materials.resetAll();
            }
        }
        hoveredFloor = null;
        hoveredHitbox = null;
    }

    /**
     * Called on click. A click on a room selects it exactly like a click in the
     * object hierarchy: the handler publishes the application state, which
     * highlights the room, locks its floor and flies the camera. Rooms without
     * manifest metadata still lock their floor, as before. A click on empty
     * space clears the selection.
     */
    public void onClick(int screenX, int screenY) {
        onClick(screenX, screenY, false);
    }

    public void onClick(int screenX, int screenY, boolean additive) {
        if (camera == null || !workArea.containsScreen(screenX, screenY, Gdx.graphics.getHeight())) {
            return;
        }
        camera.update();
        String hitbox = pickVisibleHitbox(Picking.getPickRay(camera, workArea, screenX, screenY));

        if (hitbox != null) {
            if (roomClickedHandler != null && roomClickedHandler.test(hitbox, additive)) return;
            categoryHitboxes = null;
            if (lockedFloor == null) {
                // The handler did not select the room (no manifest metadata, or
                // no handler wired): the click still locks the room's floor.
                String floor = picker.floorOf(hitbox);
                if (floor != null) {
                    materials.resetAll();
                    materials.selectFloor(floor);
                    lockedFloor = floor;
                    hoveredFloor = null;
                    hoveredHitbox = null;
                }
            }
        } else {
            clearSelection();
        }
    }

    /**
     * Selects a room programmatically (from search results or the category tree):
     * locks its floor and keeps the room accent-highlighted until the selection
     * is cleared, wherever the cursor moves.
     *
     * @param hitboxNodeName node name of the room's hitbox
     */
    public void selectRoom(String hitboxNodeName) {
        selectRooms(hitboxNodeName == null ? List.of() : List.of(hitboxNodeName));
    }

    /** Isolates a floor even when no room on it is selected. */
    public void selectFloor(String floorNodeName) {
        if (floorNodeName == null) {
            clearSelection();
            return;
        }
        categoryHitboxes = null;
        selectedHitboxes = List.of();
        lockedFloor = floorNodeName;
        hoveredFloor = null;
        hoveredHitbox = null;
        materials.resetAll();
        materials.selectFloor(floorNodeName);
    }

    /** Keeps every selected room highlighted; isolates a common floor when possible. */
    public void selectRooms(List<String> hitboxNodeNames) {
        List<String> valid = hitboxNodeNames.stream().filter(name -> picker.floorOf(name) != null).distinct().toList();
        if (valid.isEmpty()) {
            clearSelection();
            return;
        }
        String floor = picker.floorOf(valid.get(0));
        boolean sameFloor = valid.stream().allMatch(name -> Objects.equals(floor, picker.floorOf(name)));
        categoryHitboxes = null;
        selectedHitboxes = valid;
        lockedFloor = sameFloor ? floor : null;
        hoveredFloor = null;
        hoveredHitbox = null;
        materials.resetAll();
        if (sameFloor) materials.selectFloor(floor);
        else materials.dimAll();
        for (String hitbox : valid) materials.setHitboxHighlighted(hitbox, true);
    }

    /**
     * Enters category mode: every listed room is accent-highlighted as an x-ray
     * marker while all floors and the shell are dimmed equally, so rooms of
     * different floors show through the whole building. The mode lasts until a
     * scene click (which locks a floor) or Escape returns to the normal state.
     *
     * @param hitboxNodeNames node names of the category's hitboxes, non-empty
     */
    public void showCategory(List<String> hitboxNodeNames) {
        if (hitboxNodeNames == null || hitboxNodeNames.isEmpty()) {
            return;
        }
        selectedHitboxes = List.of();
        categoryHitboxes = new ArrayList<>(hitboxNodeNames);
        lockedFloor = null;
        hoveredFloor = null;
        hoveredHitbox = null;
        materials.resetAll();
        materials.dimAll();
        for (String hitboxNodeName : categoryHitboxes) {
            materials.setHitboxHighlighted(hitboxNodeName, true);
        }
    }

    /**
     * Picks the hitbox under the ray, considering only the floors the user can
     * currently see: while one floor is locked the others are hidden, and an
     * invisible room's hitbox must not steal the pick from the visible room
     * behind it.
     */
    private String pickVisibleHitbox(Ray ray) {
        return picker.pick(ray, lockedFloor);
    }

    /**
     * Returns to the normal state: every floor fully opaque, no highlights.
     */
    public void clearSelection() {
        boolean hadUiSelection = lockedFloor != null || !selectedHitboxes.isEmpty() || categoryHitboxes != null;
        lockedFloor = null;
        hoveredFloor = null;
        hoveredHitbox = null;
        selectedHitboxes = List.of();
        categoryHitboxes = null;
        materials.resetAll();
        if (hadUiSelection) {
            notifySelectionCleared();
        }
    }

    private void notifySelectionCleared() {
        if (selectionClearedCallback != null) {
            selectionClearedCallback.run();
        }
    }
}

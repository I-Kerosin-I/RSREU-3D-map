package org.rsreu.map.controller;

import org.rsreu.map.application.usecase.FindRoomsUseCase;
import org.rsreu.map.content.InMemoryCampusRepository;
import org.rsreu.map.domain.campus.Campus;
import org.rsreu.map.domain.campus.ObjectCatalog;
import org.rsreu.map.domain.campus.Space;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Application-level mediator between the UI and the map data / 3D scene.
 * <p>
 * UI components issue commands ({@link #search}, {@link #selectObject},
 * {@link #selectCategory}, {@link #setEditMode}) and listen for state changes;
 * they never touch 3D nodes directly. Commands that must affect the 3D scene
 * are forwarded to {@link MapActions}, implemented by the game layer
 * (RoomHighlighter + camera).
 */
public class MapController {

    /**
     * 3D-side effects of application commands, implemented by the game.
     */
    public interface MapActions {

        /** Locks the room's floor, highlights the room and flies the camera to it. */
        void focusRoom(String hitboxNodeName);

        /** Highlights every listed room over the dimmed building, across floors. */
        void focusCategory(List<String> hitboxNodeNames);

        /** Returns the scene to the normal state (no selection, no highlight). */
        void clearFocus();
    }

    /**
     * Receives every new application state snapshot.
     */
    public interface StateListener {

        void onStateChanged(MapUiState state);
    }

    private final FindRoomsUseCase findRooms;
    private final InMemoryCampusRepository campusRepository;

    private final List<StateListener> listeners = new ArrayList<>();

    private MapActions actions;
    private Supplier<String> hoveredHitboxSupplier = () -> null;
    private MapUiState state = MapUiState.EMPTY;
    private String searchQuery;
    public MapController(FindRoomsUseCase findRooms, InMemoryCampusRepository campusRepository) {
        if (findRooms == null) throw new IllegalArgumentException("FindRoomsUseCase cannot be null");
        if (campusRepository == null) throw new IllegalArgumentException("CampusRepository cannot be null");
        this.findRooms = findRooms;
        this.campusRepository = campusRepository;
    }

    public void setMapActions(MapActions actions) {
        this.actions = actions;
    }

    /** Wires the source of the currently picked hitbox (RoomHighlighter getter). */
    public void setHoveredHitboxSupplier(Supplier<String> supplier) {
        this.hoveredHitboxSupplier = supplier == null ? () -> null : supplier;
    }

    public void addStateListener(StateListener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    public MapUiState getState() {
        return state;
    }

    /** The hitbox node name under the cursor, or {@code null}. */
    public String hoveredHitbox() {
        return hoveredHitboxSupplier.get();
    }

    /** The space metadata of the hitbox under the cursor, if the manifest knows it. */
    public Optional<Space> findSpaceByHitbox(String hitboxNodeName) {
        return campusRepository.findSpaceByNodeName(hitboxNodeName);
    }

    /** Finds a space by its stable room id. */
    public Optional<Space> findSpaceById(String roomId) {
        if (roomId == null || roomId.isBlank()) {
            return Optional.empty();
        }
        return campusRepository.findSpaceById(roomId);
    }

    /** The current campus snapshot, used by the object browser. */
    public Campus campus() {
        return campusRepository.getCampus();
    }

    /** A subgroup's stable key, independent of display spelling. */
    public static String objectGroupId(Space space) {
        String group = space.objectGroup();
        return group == null ? null : ObjectCatalog.key(group);
    }

    /**
     * Runs a search by display name and description and publishes the results.
     *
     * @param query search query, blank queries yield no results
     */
    public void search(String query) {
        searchQuery = query;
        state = new MapUiState(findRooms.findByQuery(searchQuery), state.selectedRoomId(),
            state.selectedCategoryId(), state.selectedSubcategoryId(), state.editMode());
        notifyListeners();
    }

    /**
     * Selects an object from the UI: publishes the selection and asks the 3D
     * layer to lock its floor, highlight it and fly the camera to it.
     * Re-selecting the already selected room re-runs the camera flight.
     */
    public void selectObject(Space space) {
        if (space == null) {
            return;
        }
        state = new MapUiState(state.searchResults(), space.id().value(), null, null, state.editMode());
        if (actions != null) {
            actions.focusRoom(space.modelNodeName());
        }
        notifyListeners();
    }

    /**
     * Highlights the rooms of an object type, optionally restricted to the
     * normalized subgroup represented in the tree. Replaces any previous selection.
     */
    public void selectCategory(String typeId, String groupId) {
        List<String> hitboxes = groupHitboxes(typeId, groupId);
        if (hitboxes.isEmpty()) {
            return;
        }
        state = new MapUiState(state.searchResults(), null, typeId, groupId, state.editMode());
        if (actions != null) {
            actions.focusCategory(hitboxes);
        }
        notifyListeners();
    }

    private List<String> groupHitboxes(String typeId, String groupId) {
        List<Space> spaces = campus().getAllSpaces().stream()
            .filter(space -> space.objectType().id().equals(typeId))
            .filter(space -> groupId == null || Objects.equals(groupId, objectGroupId(space)))
            .sorted(Comparator.comparing(Space::displayName))
            .toList();
        // Only groups with a tree row are selectable. Include matching imported
        // rooms in the 3D visualization even though they have no rows of their own.
        return spaces.stream().anyMatch(Space::edited)
            ? spaces.stream().map(Space::modelNodeName).toList() : List.of();
    }

    /**
     * The 3D scene discarded the selection on its own (Escape, a click on empty
     * space or on another room): the UI selection must follow. No-op when the UI
     * has nothing selected.
     */
    public void sceneSelectionCleared() {
        if (state.selectedRoomId() == null && state.selectedCategoryId() == null) {
            return;
        }
        state = new MapUiState(state.searchResults(), null, null, null, state.editMode());
        notifyListeners();
    }

    /**
     * Clears the selection made through the UI. The 3D scene returns to the
     * normal state; search results stay until the query changes.
     */
    public void clearSelection() {
        if (state.selectedRoomId() == null && state.selectedCategoryId() == null) {
            return;
        }
        state = new MapUiState(state.searchResults(), null, null, null, state.editMode());
        if (actions != null) {
            actions.clearFocus();
        }
        notifyListeners();
    }

    /**
     * Switches between the normal mode and the room editor mode. The edit mode
     * enables the right-click room context menu.
     */
    public void setEditMode(boolean editMode) {
        if (state.editMode() == editMode) {
            return;
        }
        state = new MapUiState(state.searchResults(), state.selectedRoomId(),
            state.selectedCategoryId(), state.selectedSubcategoryId(), editMode);
        notifyListeners();
    }

    /**
     * Publishes the committed campus and refreshes the active search and group
     * highlight. Keeping a selected room by ID does not trigger a camera flight.
     */
    public void replaceCampus(Campus campus) {
        campusRepository.replaceCampus(campus);
        String roomId = state.selectedRoomId();
        String typeId = state.selectedCategoryId();
        String groupId = state.selectedSubcategoryId();
        List<String> hitboxes = typeId == null ? List.of() : groupHitboxes(typeId, groupId);
        boolean lostGroup = typeId != null && hitboxes.isEmpty();
        boolean lostRoom = roomId != null && findSpaceById(roomId).isEmpty();
        state = new MapUiState(findRooms.findByQuery(searchQuery), lostRoom ? null : roomId,
            lostGroup ? null : typeId, lostGroup ? null : groupId, state.editMode());
        if (actions != null) {
            if (lostGroup || lostRoom) {
                actions.clearFocus();
            } else if (typeId != null) {
                actions.focusCategory(hitboxes);
            }
        }
        notifyListeners();
    }

    private void notifyListeners() {
        for (StateListener listener : listeners) {
            listener.onStateChanged(state);
        }
    }
}

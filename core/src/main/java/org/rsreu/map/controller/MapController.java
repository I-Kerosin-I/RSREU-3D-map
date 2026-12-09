package org.rsreu.map.controller;

import org.rsreu.map.application.usecase.FindRoomsUseCase;
import org.rsreu.map.content.InMemoryCampusRepository;
import org.rsreu.map.domain.campus.Campus;
import org.rsreu.map.domain.campus.ObjectCatalog;
import org.rsreu.map.domain.campus.Space;
import org.rsreu.map.domain.campus.SpaceType;
import org.rsreu.map.domain.campus.Floor;
import org.rsreu.map.domain.model.RoomId;
import org.rsreu.map.domain.model.FloorId;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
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

        /** Updates an editing selection without moving the camera. */
        default void focusSelection(List<String> hitboxNodeNames) {
            focusCategory(hitboxNodeNames);
        }

        /** Isolates a floor without selecting a room or moving the camera. */
        default void focusFloor(String floorId) { }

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
    private final Map<String, Space> draftSpaces = new LinkedHashMap<>();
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
        return campusRepository.findSpaceByNodeName(hitboxNodeName).or(() -> draftSpaces.values().stream()
            .filter(space -> space.modelNodeName().equals(hitboxNodeName)).findFirst());
    }

    /** Finds a space by its stable room id. */
    public Optional<Space> findSpaceById(String roomId) {
        if (roomId == null || roomId.isBlank()) {
            return Optional.empty();
        }
        return campusRepository.findSpaceById(roomId).or(() -> Optional.ofNullable(draftSpaces.get(roomId)));
    }

    public List<Space> selectedSpaces() {
        return state.selectedRoomIds().stream().map(this::findSpaceById).flatMap(Optional::stream).toList();
    }

    /** A hitbox can be registered directly by selecting it in edit mode. */
    public void selectUnregisteredObject(String hitbox, String floorId, boolean additive) {
        if (!state.editMode() || hitbox == null || floorId == null || !hitbox.endsWith("_hitbox")) return;
        String id = hitbox.substring(0, hitbox.length() - "_hitbox".length());
        Space draft = draftSpaces.computeIfAbsent(id, ignored -> new Space(new RoomId(id),
            "а." + id.replaceFirst("^main_room_", ""), new FloorId(floorId), SpaceType.ROOM,
            hitbox, null, null, null, null, List.of(), Map.of(), false));
        selectObject(draft, additive);
    }

    /** The current campus snapshot, used by the object browser. */
    public Campus campus() {
        return campusRepository.getCampus();
    }

    public List<Floor> floors() {
        Map<String, Floor> floors = new LinkedHashMap<>();
        campus().buildings().stream().flatMap(building -> building.floors().stream())
            .sorted(Comparator.comparingInt(Floor::level)).forEach(floor -> floors.putIfAbsent(floor.id().value(), floor));
        return List.copyOf(floors.values());
    }

    public void selectFloor(String floorId) {
        if (floorId == null) {
            clearSelection();
            return;
        }
        if (floors().stream().noneMatch(floor -> floor.id().value().equals(floorId))) return;
        state = new MapUiState(state.searchResults(), null, null, null, state.editMode(), List.of(), floorId);
        if (actions != null) actions.focusFloor(floorId);
        notifyListeners();
    }

    private String commonFloor(List<String> roomIds) {
        List<String> floors = roomIds.stream().map(this::findSpaceById).flatMap(Optional::stream)
            .map(space -> space.floorId().value()).distinct().toList();
        return floors.size() == 1 ? floors.get(0) : null;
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
            state.selectedCategoryId(), state.selectedSubcategoryId(), state.editMode(), state.selectedRoomIds(), state.selectedFloorId());
        notifyListeners();
    }

    /**
     * Selects an object from the UI: publishes the selection and asks the 3D
     * layer to lock its floor, highlight it and fly the camera to it.
     * Re-selecting the already selected room re-runs the camera flight.
     */
    public void selectObject(Space space) {
        selectObject(space, false);
    }

    public void selectObject(Space space, boolean additive) {
        if (space == null) {
            return;
        }
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        boolean toggle = state.editMode() && additive;
        if (toggle) ids.addAll(state.selectedRoomIds());
        if (!ids.remove(space.id().value())) ids.add(space.id().value());
        state = new MapUiState(state.searchResults(), null, null, null, state.editMode(), List.copyOf(ids), commonFloor(List.copyOf(ids)));
        if (actions != null) {
            if (ids.isEmpty()) actions.clearFocus();
            else if (toggle) actions.focusSelection(selectedSpaces().stream().map(Space::modelNodeName).toList());
            else actions.focusRoom(space.modelNodeName());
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
        if (state.editMode()) {
            List<String> ids = hitboxes.stream().map(this::findSpaceByHitbox).flatMap(Optional::stream)
                .map(space -> space.id().value()).toList();
            state = new MapUiState(state.searchResults(), null, null, null, true, ids, commonFloor(ids));
            if (actions != null) actions.focusSelection(hitboxes);
            notifyListeners();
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
        if (state.selectedRoomId() == null && state.selectedCategoryId() == null && state.selectedFloorId() == null) {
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
        if (state.selectedRoomId() == null && state.selectedCategoryId() == null && state.selectedFloorId() == null) {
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
     * enables selection-based editing and Ctrl multi-selection.
     */
    public void setEditMode(boolean editMode) {
        if (state.editMode() == editMode) {
            return;
        }
        List<String> ids = state.selectedRoomIds();
        if (!editMode) {
            ids = ids.stream().filter(id -> campusRepository.findSpaceById(id).isPresent()).toList();
            if (!ids.isEmpty()) ids = List.of(ids.get(ids.size() - 1));
            draftSpaces.clear();
        }
        boolean wasMultiple = state.selectedRoomIds().size() > 1;
        boolean lostDraft = !state.selectedRoomIds().isEmpty() && ids.isEmpty();
        state = new MapUiState(state.searchResults(), state.selectedRoomId(),
            state.selectedCategoryId(), state.selectedSubcategoryId(), editMode, ids,
            ids.isEmpty() ? lostDraft ? null : state.selectedFloorId() : commonFloor(ids));
        if (!editMode && actions != null) {
            if (lostDraft) actions.clearFocus();
            else if (wasMultiple) actions.focusSelection(selectedSpaces().stream().map(Space::modelNodeName).toList());
        }
        if (editMode && state.selectedCategoryId() != null) {
            selectCategory(state.selectedCategoryId(), state.selectedSubcategoryId());
            return;
        }
        notifyListeners();
    }

    /**
     * Publishes the committed campus and refreshes the active search and group
     * highlight. Keeping a selected room by ID does not trigger a camera flight.
     */
    public void replaceCampus(Campus campus) {
        campusRepository.replaceCampus(campus);
        draftSpaces.keySet().removeIf(id -> campusRepository.findSpaceById(id).isPresent());
        String roomId = state.selectedRoomId();
        String typeId = state.selectedCategoryId();
        String groupId = state.selectedSubcategoryId();
        List<String> hitboxes = typeId == null ? List.of() : groupHitboxes(typeId, groupId);
        boolean lostGroup = typeId != null && hitboxes.isEmpty();
        List<String> ids = state.selectedRoomIds().stream().filter(id -> findSpaceById(id).isPresent()).toList();
        boolean lostRoom = roomId != null && ids.isEmpty();
        String floorId = state.selectedFloorId();
        boolean lostFloor = floorId != null && floors().stream().noneMatch(floor -> floor.id().value().equals(floorId));
        state = new MapUiState(findRooms.findByQuery(searchQuery), lostRoom ? null : roomId,
            lostGroup ? null : typeId, lostGroup ? null : groupId, state.editMode(), ids,
            lostFloor || lostRoom ? null : ids.isEmpty() ? floorId : commonFloor(ids));
        if (actions != null) {
            if (lostGroup || lostRoom || lostFloor) {
                actions.clearFocus();
            } else if (typeId != null) {
                actions.focusCategory(hitboxes);
            } else if (state.editMode() && !ids.isEmpty()) {
                actions.focusSelection(selectedSpaces().stream().map(Space::modelNodeName).toList());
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

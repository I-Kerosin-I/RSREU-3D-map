package org.rsreu.map.controller;

import org.rsreu.map.domain.campus.Space;

import java.util.List;

/**
 * Snapshot of the application state the UI renders. Produced by
 * {@link MapController}, consumed by UI components; never modified by widgets.
 * <p>
 * A room selection (multiple rooms in edit mode) or a category visualization.
 * selectedRoomId is the last selected room, retained for the view-mode inspector.
 */
public record MapUiState(
    List<Space> searchResults,
    String selectedRoomId,
    String selectedCategoryId,
    String selectedSubcategoryId,
    boolean editMode,
    List<String> selectedRoomIds,
    String selectedFloorId
) {

    public MapUiState(List<Space> searchResults, String selectedRoomId, String selectedCategoryId,
                      String selectedSubcategoryId, boolean editMode, List<String> selectedRoomIds) {
        this(searchResults, selectedRoomId, selectedCategoryId, selectedSubcategoryId, editMode, selectedRoomIds, null);
    }

    public MapUiState(List<Space> searchResults, String selectedRoomId, String selectedCategoryId,
                      String selectedSubcategoryId, boolean editMode) {
        this(searchResults, selectedRoomId, selectedCategoryId, selectedSubcategoryId, editMode,
            selectedRoomId == null ? List.of() : List.of(selectedRoomId));
    }

    public static final MapUiState EMPTY = new MapUiState(List.of(), null, null, null, false);

    public MapUiState {
        searchResults = searchResults == null ? List.of() : List.copyOf(searchResults);
        selectedRoomIds = selectedRoomIds == null ? List.of() : List.copyOf(selectedRoomIds);
        selectedRoomId = selectedRoomIds.isEmpty() ? null : selectedRoomIds.get(selectedRoomIds.size() - 1);
    }
}

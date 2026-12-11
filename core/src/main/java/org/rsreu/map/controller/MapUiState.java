package org.rsreu.map.controller;

import org.rsreu.map.domain.campus.Space;

import java.util.List;

/**
 * Снимок состояния приложения для отображения в интерфейсе. Создаётся
 * {@link MapController}, используется компонентами интерфейса; виджеты его не изменяют.
 * <p>
 * Выбор аудитории (нескольких аудиторий в режиме редактирования) или визуализация категории.
 * selectedRoomId — последняя выбранная аудитория; сохраняется для просмотра в обычном режиме.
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

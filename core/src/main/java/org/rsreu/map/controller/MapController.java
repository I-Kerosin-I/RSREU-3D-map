package org.rsreu.map.controller;

import static java.util.stream.Collectors.toUnmodifiableList;

import org.rsreu.map.application.usecase.FindRoomsUseCase;
import org.rsreu.map.content.InMemoryCampusRepository;
import org.rsreu.map.domain.campus.Campus;
import org.rsreu.map.domain.campus.ObjectCatalog;
import org.rsreu.map.domain.campus.Space;
import org.rsreu.map.domain.campus.Floor;
import org.rsreu.map.domain.model.RoomId;
import org.rsreu.map.domain.model.FloorId;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Посредник уровня приложения между интерфейсом и данными карты / 3D-сценой.
 * <p>
 * Компоненты интерфейса отправляют команды ({@link #search}, {@link #selectObject},
 * {@link #selectCategory}, {@link #setEditMode}) и отслеживают изменения состояния;
 * напрямую к 3D-узлам они не обращаются. Команды, влияющие на 3D-сцену,
 * передаются в {@link MapActions}, реализованный игровым слоем
 * (RoomHighlighter и камера).
 */
public class MapController {

    /**
     * Воздействия команд приложения на 3D-сцену, реализуемые игрой.
     */
    public interface MapActions {

        /** Фиксирует этаж аудитории, выделяет её и перемещает к ней камеру. */
        void focusRoom(String hitboxNodeName);

        /** Выделяет все перечисленные аудитории на фоне затемнённого здания, в том числе на разных этажах. */
        void focusCategory(List<String> hitboxNodeNames);

        /** Обновляет выбор в редакторе без перемещения камеры. */
        default void focusSelection(List<String> hitboxNodeNames) {
            focusCategory(hitboxNodeNames);
        }

        /** Изолирует этаж без выбора аудитории и перемещения камеры. */
        default void focusFloor(String floorId) { }

        /** Возвращает сцену в обычное состояние (без выбора и подсветки). */
        void clearFocus();
    }

    /**
     * Получает каждый новый снимок состояния приложения.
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

    /** Подключает источник текущего выбранного хитбокса (метод получения из RoomHighlighter). */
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

    /** Имя узла хитбокса под курсором или {@code null}. */
    public String hoveredHitbox() {
        return hoveredHitboxSupplier.get();
    }

    /** Метаданные помещения для хитбокса под курсором, если они есть в манифесте. */
    public Optional<Space> findSpaceByHitbox(String hitboxNodeName) {
        return campusRepository.findSpaceByNodeName(hitboxNodeName).or(() -> draftSpaces.values().stream()
            .filter(space -> space.modelNodeName().equals(hitboxNodeName)).findFirst());
    }

    /** Находит помещение по его постоянному идентификатору. */
    public Optional<Space> findSpaceById(String roomId) {
        if (roomId == null || roomId.isBlank()) {
            return Optional.empty();
        }
        return campusRepository.findSpaceById(roomId).or(() -> Optional.ofNullable(draftSpaces.get(roomId)));
    }

    public List<Space> selectedSpaces() {
        return state.selectedRoomIds().stream().map(this::findSpaceById).flatMap(Optional::stream).collect(toUnmodifiableList());
    }

    /** Хитбокс можно зарегистрировать напрямую, выбрав его в режиме редактирования. */
    public void selectUnregisteredObject(String hitbox, String floorId, boolean additive) {
        if (!state.editMode() || hitbox == null || floorId == null || !hitbox.endsWith("_hitbox")) return;
        String id = hitbox.substring(0, hitbox.length() - "_hitbox".length());
        Space draft = draftSpaces.computeIfAbsent(id, ignored -> new Space(new RoomId(id),
            "а." + id.replaceFirst("^main_room_", ""), new FloorId(floorId),
            hitbox, null, false, null, List.of()));
        selectObject(draft, additive);
    }

    /** Текущий снимок кампуса для панели объектов. */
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
            .map(space -> space.floorId().value()).distinct().collect(toUnmodifiableList());
        return floors.size() == 1 ? floors.get(0) : null;
    }

    /** Постоянный ключ подгруппы, не зависящий от написания отображаемого названия. */
    public static String objectGroupId(Space space) {
        String group = space.objectGroup();
        return group == null ? null : ObjectCatalog.key(group);
    }

    /**
     * Выполняет поиск по отображаемому названию и описанию, затем публикует результаты.
     *
     * @param query поисковый запрос; пустой запрос не даёт результатов
     */
    public void search(String query) {
        searchQuery = query;
        state = new MapUiState(findRooms.findByQuery(searchQuery), state.selectedRoomId(),
            state.selectedCategoryId(), state.selectedSubcategoryId(), state.editMode(), state.selectedRoomIds(), state.selectedFloorId());
        notifyListeners();
    }

    /**
     * Выбирает объект из интерфейса: публикует выбор и просит 3D-слой
     * зафиксировать этаж, выделить объект и переместить к нему камеру.
     * Повторный выбор уже выбранной аудитории снова запускает перемещение камеры.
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
            else if (toggle) actions.focusSelection(selectedSpaces().stream().map(Space::modelNodeName).collect(toUnmodifiableList()));
            else actions.focusRoom(space.modelNodeName());
        }
        notifyListeners();
    }

    /**
     * Выделяет аудитории заданного типа объектов, при необходимости ограничивая выборку
     * нормализованной подгруппой из дерева. Заменяет предыдущий выбор.
     */
    public void selectCategory(String typeId, String groupId) {
        List<String> hitboxes = groupHitboxes(typeId, groupId);
        if (hitboxes.isEmpty()) {
            return;
        }
        if (state.editMode()) {
            List<String> ids = hitboxes.stream().map(this::findSpaceByHitbox).flatMap(Optional::stream)
                .map(space -> space.id().value()).collect(toUnmodifiableList());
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
        List<Space> spaces = findRooms.findByType(typeId, groupId);
        // Выбирать можно только группы со строкой в дереве. В 3D-визуализацию включаем
        // и подходящие импортированные аудитории, у которых нет собственных строк.
        return spaces.stream().anyMatch(Space::edited)
            ? spaces.stream().map(Space::modelNodeName).collect(toUnmodifiableList()) : List.of();
    }

    /**
     * 3D-сцена самостоятельно сбросила выбор (Escape, щелчок по пустому месту
     * или другой аудитории): выбор в интерфейсе должен измениться следом.
     * Ничего не делает, если в интерфейсе ничего не выбрано.
     */
    public void sceneSelectionCleared() {
        if (state.selectedRoomId() == null && state.selectedCategoryId() == null && state.selectedFloorId() == null) {
            return;
        }
        state = new MapUiState(state.searchResults(), null, null, null, state.editMode());
        notifyListeners();
    }

    /**
     * Сбрасывает выбор, сделанный через интерфейс. 3D-сцена возвращается
     * в обычное состояние; результаты поиска сохраняются до изменения запроса.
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
     * Переключает обычный режим и редактор аудиторий. В режиме редактирования
     * можно редактировать выбранные объекты и выбирать несколько объектов с Ctrl.
     */
    public void setEditMode(boolean editMode) {
        if (state.editMode() == editMode) {
            return;
        }
        List<String> ids = state.selectedRoomIds();
        if (!editMode) {
            ids = ids.stream().filter(id -> campusRepository.findSpaceById(id).isPresent()).collect(toUnmodifiableList());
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
            else if (wasMultiple) actions.focusSelection(selectedSpaces().stream().map(Space::modelNodeName).collect(toUnmodifiableList()));
        }
        if (editMode && state.selectedCategoryId() != null) {
            selectCategory(state.selectedCategoryId(), state.selectedSubcategoryId());
            return;
        }
        notifyListeners();
    }

    /** После импорта старые черновики и привязки выделения к узлам модели больше не действуют. */
    public void importCampus(Campus campus) {
        campusRepository.replaceCampus(campus);
        draftSpaces.clear();
        state = new MapUiState(findRooms.findByQuery(searchQuery), null, null, null, state.editMode());
        if (actions != null) actions.clearFocus();
        notifyListeners();
    }

    /**
     * Публикует сохранённый кампус, обновляет текущий поиск и подсветку группы.
     * Сохранение выбора аудитории по идентификатору не запускает перемещение камеры.
     */
    public void replaceCampus(Campus campus) {
        campusRepository.replaceCampus(campus);
        draftSpaces.keySet().removeIf(id -> campusRepository.findSpaceById(id).isPresent());
        String roomId = state.selectedRoomId();
        String typeId = state.selectedCategoryId();
        String groupId = state.selectedSubcategoryId();
        List<String> hitboxes = typeId == null ? List.of() : groupHitboxes(typeId, groupId);
        boolean lostGroup = typeId != null && hitboxes.isEmpty();
        List<String> ids = state.selectedRoomIds().stream().filter(id -> findSpaceById(id).isPresent()).collect(toUnmodifiableList());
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
                actions.focusSelection(selectedSpaces().stream().map(Space::modelNodeName).collect(toUnmodifiableList()));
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

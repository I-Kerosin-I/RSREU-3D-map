package org.rsreu.map.controller;

import org.rsreu.map.application.usecase.FindRoomsUseCase;
import org.rsreu.map.content.InMemoryCampusRepository;
import org.rsreu.map.domain.campus.*;
import org.rsreu.map.domain.model.*;
import java.util.List;
import java.util.Map;

/** Выбор в редакторе при разных источниках ввода, обновлениях и смене режимов. */
public final class EditorSelectionTest {
    public static void main(String[] args) {
        Space a = room("101", "1"), b = room("201", "2");
        var repository = new InMemoryCampusRepository(campus(a, b));
        var controller = new MapController(new FindRoomsUseCase(repository), repository);
        var actions = new Actions();
        controller.setMapActions(actions);
        controller.setEditMode(true);
        controller.selectObject(a);
        controller.selectObject(b, true);
        check(controller.getState().selectedRoomIds().equals(List.of("101", "201")), "Ctrl adds across floors");
        check(actions.flights == 1 && actions.selection.equals(List.of(a.modelNodeName(), b.modelNodeName())), "Ctrl keeps camera still");
        controller.search("а.");
        check(controller.selectedSpaces().equals(List.of(a, b)), "search preserves selection");
        Space updated = b.withObjectDetails("Новое название", "Описание", b.objectType(), b.objectAttributes());
        controller.replaceCampus(campus(a, updated));
        check(controller.selectedSpaces().equals(List.of(a, updated)), "saving preserves IDs and refreshes values");
        controller.selectObject(a, true);
        check(controller.selectedSpaces().equals(List.of(updated)), "Ctrl removes a selected object");
        controller.selectObject(updated, true);
        check(controller.selectedSpaces().isEmpty() && actions.clears == 1, "last toggle clears scene and editor");
        controller.selectUnregisteredObject("main_room_305_hitbox", "3", false);
        check(controller.selectedSpaces().get(0).id().value().equals("main_room_305"), "new hitbox opens a draft by selection");
        check(repository.getCampus().getAllSpaces().size() == 2, "draft does not change repository before save");
        controller.selectObject(a);
        controller.selectObject(updated, true);
        controller.setEditMode(false);
        check(controller.selectedSpaces().equals(List.of(updated)), "view mode keeps the primary room only");
        controller.selectObject(a, true);
        check(controller.selectedSpaces().equals(List.of(a)), "view mode remains single-select");
        controller.setEditMode(true);
        controller.selectCategory(ObjectType.named("Аудитория").withGrouping("Кафедра").id(), null);
        check(controller.selectedSpaces().size() == 2 && controller.getState().selectedCategoryId() == null,
            "edit-mode group selection opens the batch editor");
        controller.clearSelection();
        check(controller.selectedSpaces().isEmpty(), "Escape or empty click clears entire selection");
        controller.selectFloor("3");
        check(controller.getState().selectedFloorId().equals("3") && controller.selectedSpaces().isEmpty()
            && "3".equals(actions.floor), "floor without rooms can be isolated directly");
        controller.search("нет совпадений");
        check(controller.getState().selectedFloorId().equals("3"), "search preserves explicit floor selection");
        controller.selectFloor("unknown");
        check(controller.getState().selectedFloorId().equals("3"), "invalid floors cannot replace selection");
        controller.setEditMode(false);
        check(controller.getState().selectedFloorId().equals("3"), "mode change preserves floor selection");
        controller.selectObject(b);
        check(controller.getState().selectedFloorId().equals("2"), "room selection synchronizes active floor");
        controller.selectFloor("1");
        check(controller.selectedSpaces().isEmpty(), "selecting a floor drops the previous room");
        controller.sceneSelectionCleared();
        check(controller.getState().selectedFloorId() == null, "scene reset clears explicit floor too");
        System.out.println("EditorSelectionTest: all checks passed");
    }

    private static Space room(String id, String floor) {
        return new Space(new RoomId(id), "а." + id, new FloorId(floor), "main_room_" + id + "_hitbox",
            null, true, ObjectType.named("Аудитория").withGrouping("Кафедра"), List.of());
    }

    private static Campus campus(Space a, Space b) {
        var building = new BuildingId("main");
        return new Campus(List.of(new Building(building, "Главный", List.of(
            new Floor(a.floorId(), building, 1, 0, List.of(a)), new Floor(b.floorId(), building, 2, 0, List.of(b)),
            new Floor(new FloorId("3"), building, 3, 0, List.of())))));
    }

    private static final class Actions implements MapController.MapActions {
        int flights, clears;
        String floor;
        List<String> selection = List.of();
        public void focusRoom(String hitbox) { flights++; selection = List.of(hitbox); }
        public void focusCategory(List<String> hitboxes) { selection = hitboxes; }
        public void focusSelection(List<String> hitboxes) { selection = hitboxes; }
        public void focusFloor(String floorId) { floor = floorId; selection = List.of(); }
        public void clearFocus() { clears++; selection = List.of(); }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}

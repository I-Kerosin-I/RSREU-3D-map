package org.rsreu.map.application.usecase;

import org.rsreu.map.application.port.CampusRepository;
import org.rsreu.map.application.port.CampusStore;
import org.rsreu.map.domain.campus.*;
import org.rsreu.map.domain.campus.ObjectAttribute.Kind;
import org.rsreu.map.domain.model.*;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** Сценарии редактора и поиска без libGDX, JSON и файловой системы. */
public final class ApplicationUseCasesTest {
    private static final ObjectType ROOM = ObjectType.named("Аудитория").withGrouping("Кафедра");

    public static void main(String[] args) throws IOException {
        checkBulkAndSingle();
        checkRegistrationAndTypes();
        checkValidationAndFailure();
        checkSearch();
        System.out.println("ApplicationUseCasesTest: all checks passed");
    }

    private static void checkBulkAndSingle() throws IOException {
        Space a = room("a", "1", "ЭВМ"), b = room("b", "2", "Математика");
        var store = new MemoryStore(campus(a, b));
        var save = new SaveRoomsUseCase(store);
        var edit = new SpaceEdit(null, false, null, null,
            List.of(new ObjectAttribute("Мест", Kind.INTEGER, 0), new ObjectAttribute("Доступ", Kind.BOOLEAN, false)),
            Set.of(" ПРОЕКТОР "));
        var result = save.execute(SaveRoomsUseCase.Request.bulk(List.of(a, b), edit));
        check(result.campus() == store.campus() && result.changedCount() == 2 && store.writes == 1, "one write for the whole batch");
        for (Space original : List.of(a, b)) {
            Space updated = find(store.campus(), original.id());
            check(updated.displayName().equals(original.displayName()) && updated.description().equals(original.description()),
                "unselected fields keep individual values");
            check(updated.objectAttributes().contains(new ObjectAttribute("Мест", Kind.INTEGER, 0))
                && updated.objectAttributes().contains(new ObjectAttribute("Доступ", Kind.BOOLEAN, false)), "zero and false survive");
            check(updated.objectAttributes().stream().noneMatch(value -> value.name().equals("Проектор")), "explicit normalized removal");
            check(updated.objectGroup().equals(original.objectGroup()), "untouched mixed attributes survive");
        }
        a = find(store.campus(), a.id()); b = find(store.campus(), b.id());
        save.execute(SaveRoomsUseCase.Request.single(a, "Новое имя", null, ROOM, List.of()));
        Space replaced = find(store.campus(), a.id());
        check(replaced.description() == null && replaced.objectAttributes().isEmpty(), "single edit replaces attributes and clears description");
        check(replaced.id().equals(a.id()) && replaced.floorId().equals(a.floorId())
            && replaced.modelNodeName().equals(a.modelNodeName()), "identity and geometry survive");
        check(find(store.campus(), b.id()).equals(b), "unselected object stays unchanged");
    }

    private static void checkRegistrationAndTypes() throws IOException {
        Space a = room("a", "1", "ЭВМ"), b = room("b", "2", "Математика");
        var store = new MemoryStore(campus(a, b));
        var save = new SaveRoomsUseCase(store);
        ObjectType booleans = ROOM.withGrouping("Проектор");
        save.execute(SaveRoomsUseCase.Request.bulk(List.of(a), new SpaceEdit(null, false, null, booleans, List.of(), Set.of())));
        check(find(store.campus(), b.id()).objectType().equals(booleans) && find(store.campus(), b.id()).objectGroup().equals("Да"),
            "grouping applies to unselected objects of the same type");
        Space draft = new Space(new RoomId("new"), "Черновик", new FloorId("2"), "new_hitbox", null, false, null, List.of());
        ObjectType lab = ObjectType.named("Лаборатория");
        var result = save.execute(SaveRoomsUseCase.Request.single(draft, "Лаборатория 1", "Описание", lab, List.of()));
        check(find(result.campus(), draft.id()).edited(), "new object is registered on save");
        a = find(store.campus(), a.id());
        save.execute(SaveRoomsUseCase.Request.bulk(List.of(a), new SpaceEdit(null, false, null, lab,
            List.of(new ObjectAttribute("Вытяжка", Kind.BOOLEAN, true)), Set.of())));
        check(find(store.campus(), a.id()).objectAttributes().equals(List.of(new ObjectAttribute("Вытяжка", Kind.BOOLEAN, true))),
            "type change clears old attributes");
    }

    private static void checkValidationAndFailure() throws IOException {
        Space a = room("a", "1", "ЭВМ"), b = room("b", "2", "Математика");
        Campus before = campus(a, b);
        var store = new MemoryStore(before);
        var save = new SaveRoomsUseCase(store);
        expectInvalid(save, List.of(a.withObjectDetails("A", null, ROOM, List.of(new ObjectAttribute("Кафедра", Kind.INTEGER, 5)))));
        expectInvalid(save, List.of(a, a));
        expectInvalid(save, List.of(a, b.withObjectDetails("B", null, ROOM.withGrouping(null), b.objectAttributes())));
        expectInvalid(save, List.of(a.withObjectDetails("A", null, ROOM,
            List.of(new ObjectAttribute("X", Kind.INTEGER, 1), new ObjectAttribute(" x ", Kind.INTEGER, 2)))));
        expectInvalid(save, List.of(new Space(a.id(), "Подмена", b.floorId(), a.modelNodeName(), null, false, ROOM, List.of())));
        expectInvalid(save, List.of(new Space(new RoomId("new"), "Подмена", a.floorId(), a.modelNodeName(), null, false, ROOM, List.of())));
        expectInvalid(save, List.of(new Space(new RoomId("new"), "Нет этажа", new FloorId("unknown"), "new_hitbox", null, false, ROOM, List.of())));
        expectInvalid(save, List.of(a.withObjectDetails("A", null, new ObjectType("other", "Аудитория"), List.of())));
        expectInvalid(save, List.of(new Space(new RoomId("new"), "Черновик", a.floorId(), "new_hitbox", null, false, null, List.of())));
        expectInvalid(save, List.of());
        check(store.writes == 0 && store.campus() == before, "invalid data never reaches persistence");
        store.fail = true;
        try {
            save.execute(SaveRoomsUseCase.Request.single(a, "Не сохранять", null, ROOM, List.of()));
            throw new AssertionError("Write failure was swallowed");
        } catch (IOException expected) {
            check(store.campus() == before && a.displayName().equals("Аудитория a"), "write failure keeps the original snapshot");
        }
    }

    private static void checkSearch() {
        Space a = room("a", "1", "ЭВМ"), b = room("b", "2", "эВм");
        Space untyped = new Space(new RoomId("c"), "Unregistered I", new FloorId("1"), "c_hitbox", "Поиск по описанию", false, null, List.of());
        var search = new FindRoomsUseCase(new MemoryStore(campus(a, b, untyped)));
        check(search.findByType(ROOM.id(), "  Эвм ").equals(List.of(a, b)), "type search normalizes group values");
        check(search.findByType(ROOM.id(), null).equals(List.of(a, b)), "untyped objects do not enter type groups");
        check(search.findByQuery("описанию").equals(List.of(untyped)), "description participates in search");
        check(search.findByQuery(" ").isEmpty() && search.findByType(null, null).isEmpty(), "empty searches are safe");
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            check(search.findByQuery("i").equals(List.of(untyped)), "search does not depend on the machine locale");
        } finally { Locale.setDefault(previous); }
    }

    private static void expectInvalid(SaveRoomsUseCase save, List<Space> changes) throws IOException {
        try {
            save.execute(changes);
            throw new AssertionError("Invalid edit was accepted");
        } catch (IllegalArgumentException expected) { }
    }

    private static Space room(String id, String floor, String department) {
        return new Space(new RoomId(id), "Аудитория " + id, new FloorId(floor), id + "_hitbox", "Описание " + id, true, ROOM,
            List.of(new ObjectAttribute("Кафедра", Kind.ENUM, department), new ObjectAttribute("Проектор", Kind.BOOLEAN, true)));
    }

    private static Campus campus(Space... spaces) {
        BuildingId building = new BuildingId("main");
        return new Campus(List.of(new Building(building, "Главный", List.of(
            new Floor(new FloorId("1"), building, 1, 0, List.of(spaces).stream().filter(space -> space.floorId().value().equals("1")).toList()),
            new Floor(new FloorId("2"), building, 2, 4, List.of(spaces).stream().filter(space -> space.floorId().value().equals("2")).toList())))));
    }

    private static Space find(Campus campus, RoomId id) {
        return campus.getAllSpaces().stream().filter(space -> space.id().equals(id)).findFirst().orElseThrow();
    }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }

    private static final class MemoryStore implements CampusStore, CampusRepository {
        private Campus current;
        private int writes;
        private boolean fail;
        MemoryStore(Campus current) { this.current = current; }
        @Override public Campus campus() { return current; }
        @Override public Campus getCampus() { return current; }
        @Override public String save(Campus next) throws IOException {
            writes++;
            if (fail) throw new IOException("Test write failure");
            current = next;
            return "memory";
        }
        @Override public Optional<Space> findSpace(RoomId id) {
            return current.getAllSpaces().stream().filter(space -> space.id().equals(id)).findFirst();
        }
        @Override public Optional<Space> findSpaceByNodeName(String node) {
            return current.getAllSpaces().stream().filter(space -> space.modelNodeName().equals(node)).findFirst();
        }
        @Override public Optional<Building> findBuilding(BuildingId id) { return current.findBuilding(id); }
        @Override public Optional<Floor> findFloor(FloorId id) {
            return current.buildings().stream().flatMap(building -> building.floors().stream()).filter(floor -> floor.id().equals(id)).findFirst();
        }
    }
}

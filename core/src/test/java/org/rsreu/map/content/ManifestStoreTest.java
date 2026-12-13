package org.rsreu.map.content;

import com.badlogic.gdx.utils.JsonReader;
import org.rsreu.map.application.usecase.SaveRoomsUseCase;
import org.rsreu.map.domain.campus.ObjectAttribute;
import org.rsreu.map.domain.campus.ObjectAttribute.Kind;
import org.rsreu.map.domain.campus.ObjectType;
import org.rsreu.map.domain.campus.Space;
import org.rsreu.map.domain.campus.SpaceEdit;
import org.rsreu.map.domain.model.FloorId;
import org.rsreu.map.domain.model.RoomId;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/** Проверки единого формата, атомарного сохранения и настройки группировки типов. */
public final class ManifestStoreTest {
    public static void main(String[] args) throws IOException {
        ManifestStore bundled = new ManifestStore(Path.of("assets/manifest.json"));
        bundled.load();
        check(bundled.campus().getAllSpaces().size() >= 349, "bundled manifest loads");
        Path directory = Files.createTempDirectory("rsreu-manifest-test-");
        Path path = directory.resolve("manifest.json");
        try {
            checkRoundTrip(path);
            checkBulk(path);
            checkRegistration(path);
            checkFileTransfer(path);
            checkInvalidFormats();
        } finally {
            Files.deleteIfExists(path);
            Files.delete(directory);
        }
        System.out.println("ManifestStoreTest: all checks passed");
    }

    private static void fixture(Path path) throws IOException {
        Files.writeString(path, """
            {"objectTypes":[{"id":"workshop","name":"Мастерская","groupBy":"Секция"}],
             "buildings":[{"id":"main","floors":[
               {"id":"1","spaces":[{"id":"a","name":"А.1","description":"Первое","modelNode":"a_hitbox",
                 "objectType":"workshop","objectAttributes":{"Мест":0,"Проектор":false,"Секция":"А"},"sourceTag":"keep"}]},
               {"id":"2","spaces":[{"id":"b","name":"А.2","description":"Второе","modelNode":"b_hitbox",
                 "objectType":"workshop","objectAttributes":{"Мест":20,"Проектор":true,"Секция":"Б"}}]}
             ]}]}
            """);
    }

    private static void checkRoundTrip(Path path) throws IOException {
        fixture(path);
        ManifestStore store = new ManifestStore(path);
        store.load();
        var saveRooms = new SaveRoomsUseCase(store);
        Space a = space(store, 0), b = space(store, 1);
        check("А".equals(a.objectGroup()) && "Б".equals(b.objectGroup()), "arbitrary string attribute grouping");
        ObjectType booleans = a.objectType().withGrouping("Проектор");
        saveRooms.execute(List.of(a.withObjectDetails(a.displayName(), a.description(), booleans, a.objectAttributes())));
        store.load();
        a = space(store, 0); b = space(store, 1);
        check("Нет".equals(a.objectGroup()) && "Да".equals(b.objectGroup()), "grouping applies to all objects of the type and preserves false");
        check(a.objectType().equals(b.objectType()), "object type loads from a shared definition");
        check(a.edited() && !b.edited(), "shared type changes do not register unselected objects");
        var root = new JsonReader().parse(Files.readString(path));
        check(root.get("objectTypes").size == 1 && root.get("objectTypes").get(0).getString("groupBy").equals("Проектор"),
            "grouping is stored once per type");
        check(root.get("buildings").get(0).get("floors").get(0).get("spaces").get(0).getString("sourceTag").equals("keep"),
            "unknown metadata survives saving");
        ObjectType integers = a.objectType().withGrouping("Мест");
        saveRooms.execute(List.of(a.withObjectDetails(a.displayName(), a.description(), integers, a.objectAttributes())));
        check("0".equals(space(store, 0).objectGroup()) && "20".equals(space(store, 1).objectGroup()), "integer attribute grouping includes zero");
        a = space(store, 0);
        saveRooms.execute(List.of(a.withObjectDetails(a.displayName(), a.description(), integers.withGrouping("Несуществующий"), a.objectAttributes())));
        check(store.campus().getAllSpaces().stream().allMatch(s -> s.objectGroup() == null), "objects without the grouping attribute have no subgroup");
        a = space(store, 0);
        ObjectType plain = a.objectType().withGrouping(null);
        saveRooms.execute(List.of(a.withObjectDetails(a.displayName(), a.description(), plain, a.objectAttributes())));
        store.load();
        check(store.campus().getAllSpaces().stream().allMatch(s -> s.objectType().groupBy() == null && s.objectGroup() == null),
            "disabling grouping survives reloading");
        a = space(store, 0);
        ObjectType newType = ObjectType.named("Студия").withGrouping("Секция");
        saveRooms.execute(List.of(a.withObjectDetails("Новый объект", "", newType, a.objectAttributes())));
        check(space(store, 0).objectGroup().equals("А") && space(store, 1).objectGroup() == null,
            "different types have independent grouping settings");
        b = space(store, 1);
        saveRooms.execute(List.of(b.withObjectDetails(b.displayName(), b.description(), newType, b.objectAttributes())));
        check(store.catalog().types().equals(List.of(newType)), "unused type is removed from the directory");
    }

    private static void checkBulk(Path path) throws IOException {
        fixture(path);
        ManifestStore store = new ManifestStore(path);
        store.load();
        var saveRooms = new SaveRoomsUseCase(store);
        var edit = new SpaceEdit(null, false, null, null,
            List.of(new ObjectAttribute("Мест", Kind.INTEGER, 0)), Set.of("Проектор"));
        saveRooms.execute(SaveRoomsUseCase.Request.bulk(store.campus().getAllSpaces(), edit));
        store.load();
        check(store.campus().getAllSpaces().stream().allMatch(s -> s.edited()
            && s.objectAttributes().contains(new ObjectAttribute("Мест", Kind.INTEGER, 0))
            && s.objectAttributes().stream().noneMatch(a -> a.name().equals("Проектор"))), "bulk save works across floors");
        check(space(store, 0).description().equals("Первое") && space(store, 1).description().equals("Второе"),
            "bulk edit preserves individual fields");
        Space a = space(store, 0), b = space(store, 1);
        var snapshot = store.campus();
        byte[] before = Files.readAllBytes(path);
        try {
            saveRooms.execute(List.of(a.withObjectDetails("Не сохранять", a.description(), a.objectType(), a.objectAttributes()),
                b.withObjectDetails(b.displayName(), b.description(), b.objectType(), List.of(new ObjectAttribute("Мест", Kind.ENUM, "Ошибка")))));
            throw new AssertionError("Conflicting attribute value kinds were accepted");
        } catch (IllegalArgumentException expected) {
            check(store.campus() == snapshot && Arrays.equals(before, Files.readAllBytes(path)), "failure rolls back the entire batch");
        }
        try {
            saveRooms.execute(List.of(a.withObjectDetails(a.displayName(), a.description(), a.objectType().withGrouping("Мест"), a.objectAttributes()), b));
            throw new AssertionError("Conflicting object type definitions were accepted");
        } catch (IllegalArgumentException expected) {
            check(store.campus() == snapshot && Arrays.equals(before, Files.readAllBytes(path)), "conflicting settings leave the file unchanged");
        }
        Files.delete(path);
        Files.createDirectory(path);
        try {
            saveRooms.execute(List.of(a.withObjectDetails("Не сохранять", "", a.objectType(), List.of())));
            throw new AssertionError("An unavailable target path was accepted");
        } catch (IOException expected) {
            check(Files.isDirectory(path) && store.campus() == snapshot, "write failure preserves the current campus");
        } finally {
            Files.delete(path);
        }
    }

    private static void checkFileTransfer(Path path) throws IOException {
        Path copy = path.resolveSibling("Копия карты.json");
        try {
            fixture(path);
            var store = new ManifestStore(path);
            store.load();
            var original = store.campus();
            byte[] before = Files.readAllBytes(path);
            store.exportTo(copy);
            check(store.campus() == original && Arrays.equals(before, Files.readAllBytes(path)),
                "export leaves the working manifest untouched");
            String exported = Files.readString(copy);
            check(exported.contains("sourceTag"), "export retains unknown metadata");
            String changed = exported.replace("А.1", "Мастерская 1");
            Files.writeString(copy, changed);
            store.importFrom(copy);
            check(space(store, 0).displayName().equals("Мастерская 1"), "import publishes new data");
            store.load();
            check(space(store, 0).displayName().equals("Мастерская 1") && Files.readString(path).contains("sourceTag"),
                "import persists the full manifest at the working path");
            store.save();
            check(Files.readString(copy).equals(changed), "subsequent saves leave the import source intact");

            var imported = store.campus();
            byte[] saved = Files.readAllBytes(path);
            for (String invalid : List.of("{", "{\"buildings\":[]}")) {
                Files.writeString(copy, invalid);
                try {
                    store.importFrom(copy);
                    throw new AssertionError("Invalid import was accepted");
                } catch (RuntimeException expected) {
                    check(store.campus() == imported && Arrays.equals(saved, Files.readAllBytes(path)),
                        "invalid import preserves the file and live state");
                }
            }
            Files.writeString(copy, exported);
            Files.delete(path);
            Files.createDirectory(path);
            try {
                store.importFrom(copy);
                throw new AssertionError("Import to an unavailable working path succeeded");
            } catch (IOException expected) {
                check(store.campus() == imported, "failed import write preserves the current campus");
            }
        } finally {
            Files.deleteIfExists(copy);
        }
    }

    private static void checkInvalidFormats() {
        for (String json : List.of(
            "{\"buildings\":[]}",
            "{\"objectTypes\":[{\"id\":\"x\",\"name\":\"Тип\"},{\"id\":\"x\",\"name\":\"Другой\"}],\"buildings\":[]}",
            """
            {"objectTypes":[],"buildings":[{"id":"main","floors":[{"id":"1","spaces":[
              {"id":"a","name":"A","modelNode":"a_hitbox","objectType":"неизвестный"}]}]}]}
            """,
            """
            {"objectTypes":[],"buildings":[{"id":"main","floors":[{"id":"1","spaces":[
              {"id":"a","name":"A","modelNode":"a_hitbox","objectType":{"id":"a","name":"Старый формат"}}]}]}]}
            """)) {
            try {
                new ManifestParser().parse(new JsonReader().parse(json));
                throw new AssertionError("An invalid manifest format was accepted");
            } catch (IllegalArgumentException | IllegalStateException expected) { }
        }
    }

    private static void checkRegistration(Path path) throws IOException {
        fixture(path);
        var store = new ManifestStore(path);
        store.load();
        var saveRooms = new SaveRoomsUseCase(store);
        Space draft = new Space(new RoomId("new"), "Черновик", new FloorId("2"), "new_hitbox", null, false, null, List.of());
        ObjectType type = ObjectType.named("Пост охраны").withGrouping("Зона");
        saveRooms.execute(SaveRoomsUseCase.Request.single(draft, "Охрана", "Описание", type,
            List.of(new ObjectAttribute("Зона", Kind.ENUM, "Вход"))));
        store.load();
        Space added = space(store, 2);
        check(added.id().equals(draft.id()) && added.floorId().equals(draft.floorId()) && added.edited()
            && "Вход".equals(added.objectGroup()), "registration is persisted on the requested floor");
        saveRooms.execute(SaveRoomsUseCase.Request.single(added, "Охрана", null, type, List.of()));
        store.load();
        check(space(store, 2).objectAttributes().isEmpty(), "single edit can clear the persisted attribute list");
        var root = new JsonReader().parse(Files.readString(path));
        check(root.get("buildings").get(0).get("floors").get(0).get("spaces").get(0).getString("sourceTag").equals("keep"),
            "registration preserves unknown metadata of unselected objects");
        check(!space(store, 0).edited() && !space(store, 1).edited(), "registration leaves imported objects unregistered");
    }

    private static Space space(ManifestStore store, int index) { return store.campus().getAllSpaces().get(index); }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}

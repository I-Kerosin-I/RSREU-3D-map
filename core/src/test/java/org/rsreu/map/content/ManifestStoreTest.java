package org.rsreu.map.content;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import org.rsreu.map.domain.campus.ObjectAttribute;
import org.rsreu.map.domain.campus.ObjectAttribute.Kind;
import org.rsreu.map.domain.campus.ObjectType;
import org.rsreu.map.domain.campus.Space;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Standalone regression checks for legacy and typed manifest data. */
public final class ManifestStoreTest {

    public static void main(String[] args) throws IOException {
        ManifestStore legacy = new ManifestStore(Path.of("assets/manifest.json"));
        legacy.load();
        check(legacy.campus().getAllSpaces().size() >= 349, "existing manifest loads");
        check(legacy.campus().getAllSpaces().stream().filter(space -> space.modelNodeName().contains("WC_X"))
            .allMatch(space -> space.objectGroup() == null), "unspecified WC gender stays unset");

        Path directory = Files.createTempDirectory("rsreu-manifest-test-");
        Path path = directory.resolve("manifest.json");
        Files.writeString(path, """
            {"categories":[{"id":"departments","name":"Кафедры","subcategories":[{"id":"evm","name":"ЭВМ"}]}],
             "buildings":[{"id":"main","floors":[{"id":"1","spaces":[
               {"id":"a","name":"А.1","description":"Описание","modelNode":"a_hitbox","type":"ROOM",
                "category":"departments","subcategory":"evm","seats":0,"equipment":["Проектор"],
                "attributes":{"Назначение":"Практика"},"unknown":{"tag":true}},
               {"id":"b","name":"А.2","modelNode":"b_hitbox","type":"RESTROOM","category":"wc"}
             ]}]}]}
            """);
        try {
            checkRoundTrip(path);
        } finally {
            Files.deleteIfExists(path);
            Files.delete(directory);
        }
        System.out.println("ManifestStoreTest: all checks passed");
    }

    private static void checkRoundTrip(Path path) throws IOException {
        ManifestStore store = new ManifestStore(path);
        store.load();
        Space a = space(store, 0);
        Space b = space(store, 1);
        check("ЭВМ".equals(a.objectGroup()), "legacy department resolves to its label");
        check(a.objectAttributes().contains(new ObjectAttribute(ObjectAttribute.SEATS, Kind.INTEGER, 0)), "legacy zero");
        check(a.objectAttributes().contains(new ObjectAttribute("Проектор", Kind.BOOLEAN, true)), "legacy equipment");
        check(a.objectAttributes().contains(new ObjectAttribute("Назначение", Kind.ENUM, "Практика")), "legacy custom value");

        ObjectType workshop = ObjectType.named("Мастерская");
        var zero = new ObjectAttribute(ObjectAttribute.SEATS, Kind.INTEGER, 0);
        var no = new ObjectAttribute("Проектор", Kind.BOOLEAN, false);
        var firstOption = new ObjectAttribute("Назначение", Kind.ENUM, "Практика");
        var secondOption = new ObjectAttribute("Назначение", Kind.ENUM, "Студия");
        store.upsertAndSave(a.withObjectDetails("Мастерская 1", a.description(), workshop, List.of(zero, no, firstOption)), "1");
        check(!store.catalog().types().contains(ObjectType.ROOM), "last legacy room no longer supplies its type");
        check(store.catalog().attributes(ObjectType.RESTROOM).isEmpty(), "WC cannot inherit workshop attributes");
        JsonValue raw = new JsonReader().parse(Files.readString(path)).get("buildings").get(0)
            .get("floors").get(0).get("spaces");
        check(raw.get(0).get("unknown").getBoolean("tag"), "unknown fields survive");
        check(raw.get(1).get("objectType") == null && raw.get(1).getString("category").equals("wc"), "untouched legacy entry survives");
        check(raw.get(0).get("objectAttributes").get("Проектор").isBoolean(), "boolean saved as native JSON");

        store.load();
        a = space(store, 0);
        check(a.edited() && a.modelNodeName().equals("a_hitbox") && a.displayName().equals("Мастерская 1"), "identity and label survive reopen");
        check(a.objectAttributes().equals(List.of(zero, no, firstOption)), "typed values survive reopen");
        store.upsertAndSave(b.withObjectDetails(b.displayName(), "", workshop, List.of(secondOption)), "1");
        store.upsertAndSave(a.withObjectDetails(a.displayName(), "", workshop, List.of(no, secondOption)), "1");
        var definitions = store.catalog().attributes(workshop);
        check(definitions.stream().noneMatch(def -> def.name().equals(ObjectAttribute.SEATS)), "last value removes attribute");
        check(definitions.stream().filter(def -> def.kind() == Kind.ENUM).findFirst().orElseThrow().options()
            .equals(List.of("Студия")), "last assignment removes enum option");
        check(!store.catalog().types().contains(ObjectType.RESTROOM), "last legacy WC no longer supplies its type");
        var snapshot = store.campus();
        var old = space(store, 0);
        byte[] before = Files.readAllBytes(path);
        try {
            store.upsertAndSave(old.withObjectDetails("Ошибка", "", workshop,
                List.of(new ObjectAttribute("Назначение", Kind.INTEGER, 1))), "1");
            throw new AssertionError("conflicting attribute kind accepted");
        } catch (IllegalArgumentException expected) {
            check(store.campus() == snapshot && java.util.Arrays.equals(before, Files.readAllBytes(path)),
                "validation failure leaves file and catalog unchanged");
        }
        // A directory in place of the file forces the final replacement to fail.
        Files.delete(path);
        Files.createDirectory(path);
        try {
            store.upsertAndSave(old.withObjectDetails("Не сохраняется", "", workshop, List.of()), "1");
            throw new AssertionError("invalid target accepted");
        } catch (IOException expected) {
            check(Files.isDirectory(path) && store.campus() == snapshot, "write failure leaves campus unchanged");
        }
    }

    private static Space space(ManifestStore store, int index) {
        return store.campus().getAllSpaces().get(index);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}

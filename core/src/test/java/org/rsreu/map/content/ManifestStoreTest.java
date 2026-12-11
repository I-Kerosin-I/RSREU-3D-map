package org.rsreu.map.content;

import com.badlogic.gdx.utils.JsonReader;
import org.rsreu.map.domain.campus.ObjectAttribute;
import org.rsreu.map.domain.campus.ObjectAttribute.Kind;
import org.rsreu.map.domain.campus.ObjectType;
import org.rsreu.map.domain.campus.Space;
import org.rsreu.map.domain.campus.SpaceEdit;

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
        check(bundled.campus().getAllSpaces().size() >= 349, "манифест проекта загружается");
        Path directory = Files.createTempDirectory("rsreu-manifest-test-");
        Path path = directory.resolve("manifest.json");
        try {
            checkRoundTrip(path);
            checkBulk(path);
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
        Space a = space(store, 0), b = space(store, 1);
        check("А".equals(a.objectGroup()) && "Б".equals(b.objectGroup()), "произвольная строковая группировка");
        ObjectType booleans = a.objectType().withGrouping("Проектор");
        store.upsertAndSave(a.withObjectDetails(a.displayName(), a.description(), booleans, a.objectAttributes()), "1");
        store.load();
        a = space(store, 0); b = space(store, 1);
        check("Нет".equals(a.objectGroup()) && "Да".equals(b.objectGroup()), "настройка действует на все объекты типа и сохраняет false");
        check(a.objectType().equals(b.objectType()), "тип загружается из общего определения");
        var root = new JsonReader().parse(Files.readString(path));
        check(root.get("objectTypes").size == 1 && root.get("objectTypes").get(0).getString("groupBy").equals("Проектор"),
            "настройка хранится один раз на тип");
        check(root.get("buildings").get(0).get("floors").get(0).get("spaces").get(0).getString("sourceTag").equals("keep"),
            "неизвестные метаданные сохраняются");
        ObjectType integers = a.objectType().withGrouping("Мест");
        store.upsertAndSave(a.withObjectDetails(a.displayName(), a.description(), integers, a.objectAttributes()), "1");
        check("0".equals(space(store, 0).objectGroup()) && "20".equals(space(store, 1).objectGroup()), "числовая группировка, включая ноль");
        a = space(store, 0);
        store.upsertAndSave(a.withObjectDetails(a.displayName(), a.description(), integers.withGrouping("Несуществующий"), a.objectAttributes()), "1");
        check(store.campus().getAllSpaces().stream().allMatch(s -> s.objectGroup() == null), "без атрибута нет подгруппы");
        a = space(store, 0);
        ObjectType plain = a.objectType().withGrouping(null);
        store.upsertAndSave(a.withObjectDetails(a.displayName(), a.description(), plain, a.objectAttributes()), "1");
        store.load();
        check(store.campus().getAllSpaces().stream().allMatch(s -> s.objectType().groupBy() == null && s.objectGroup() == null),
            "отключение группировки переживает загрузку");
        a = space(store, 0);
        ObjectType newType = ObjectType.named("Студия").withGrouping("Секция");
        store.upsertAndSave(a.withObjectDetails("Новый объект", "", newType, a.objectAttributes()), "1");
        check(space(store, 0).objectGroup().equals("А") && space(store, 1).objectGroup() == null,
            "настройки разных типов независимы");
        b = space(store, 1);
        store.upsertAndSave(b.withObjectDetails(b.displayName(), b.description(), newType, b.objectAttributes()), "2");
        check(store.catalog().types().equals(List.of(newType)), "неиспользуемый тип удаляется из справочника");
    }

    private static void checkBulk(Path path) throws IOException {
        fixture(path);
        ManifestStore store = new ManifestStore(path);
        store.load();
        var edit = new SpaceEdit(null, false, null, null,
            List.of(new ObjectAttribute("Мест", Kind.INTEGER, 0)), Set.of("Проектор"));
        store.upsertAndSaveAll(store.campus().getAllSpaces().stream().map(edit::applyTo).toList());
        store.load();
        check(store.campus().getAllSpaces().stream().allMatch(s -> s.edited()
            && s.objectAttributes().contains(new ObjectAttribute("Мест", Kind.INTEGER, 0))
            && s.objectAttributes().stream().noneMatch(a -> a.name().equals("Проектор"))), "массовое сохранение на разных этажах");
        check(space(store, 0).description().equals("Первое") && space(store, 1).description().equals("Второе"),
            "массовое изменение сохраняет индивидуальные поля");
        Space a = space(store, 0), b = space(store, 1);
        var snapshot = store.campus();
        byte[] before = Files.readAllBytes(path);
        try {
            store.upsertAndSaveAll(List.of(a.withObjectDetails("Не сохранять", a.description(), a.objectType(), a.objectAttributes()),
                b.withObjectDetails(b.displayName(), b.description(), b.objectType(), List.of(new ObjectAttribute("Мест", Kind.ENUM, "Ошибка")))));
            throw new AssertionError("принято несовпадение видов атрибута");
        } catch (IllegalArgumentException expected) {
            check(store.campus() == snapshot && Arrays.equals(before, Files.readAllBytes(path)), "ошибка откатывает весь пакет");
        }
        try {
            store.upsertAndSaveAll(List.of(a.withObjectDetails(a.displayName(), a.description(), a.objectType().withGrouping("Мест"), a.objectAttributes()), b));
            throw new AssertionError("приняты противоречивые настройки типа");
        } catch (IllegalArgumentException expected) {
            check(store.campus() == snapshot && Arrays.equals(before, Files.readAllBytes(path)), "конфликт настройки не меняет файл");
        }
        Files.delete(path);
        Files.createDirectory(path);
        try {
            store.upsertAndSave(a.withObjectDetails("Не сохранять", "", a.objectType(), List.of()), "1");
            throw new AssertionError("принят недоступный путь");
        } catch (IOException expected) {
            check(Files.isDirectory(path) && store.campus() == snapshot, "ошибка записи сохраняет текущий кампус");
        } finally {
            Files.delete(path);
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
                throw new AssertionError("принят недопустимый формат");
            } catch (IllegalArgumentException | IllegalStateException expected) { }
        }
    }

    private static Space space(ManifestStore store, int index) { return store.campus().getAllSpaces().get(index); }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
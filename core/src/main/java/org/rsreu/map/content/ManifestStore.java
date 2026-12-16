package org.rsreu.map.content;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;

import org.rsreu.map.application.port.CampusStore;
import org.rsreu.map.domain.campus.Building;
import org.rsreu.map.domain.campus.Campus;
import org.rsreu.map.domain.campus.Floor;
import org.rsreu.map.domain.campus.ObjectAttribute;
import org.rsreu.map.domain.campus.ObjectCatalog;
import org.rsreu.map.domain.campus.ObjectType;
import org.rsreu.map.domain.campus.Space;
import org.rsreu.map.domain.model.RoomId;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Хранит исходный манифест и публикует новый кампус только после успешного сохранения. */
public final class ManifestStore implements CampusStore {

    private static final String MANIFEST_PATH = "assets/manifest.json";

    private final ManifestParser parser = new ManifestParser();
    private final Path localPath;
    private Snapshot current;

    private record Snapshot(JsonValue root, Campus campus, ObjectCatalog catalog) {
    }

    public ManifestStore() {
        this(System.getProperty("rsreu.manifest") == null
            ? null : Path.of(System.getProperty("rsreu.manifest")));
    }

    public ManifestStore(Path localPath) {
        this.localPath = localPath;
    }

    public void load() {
        FileHandle file = new FileHandle(path().toFile());
        JsonValue root = localPath != null || file.exists() ? new JsonReader().parse(file) : new ManifestLoader().load();
        current = parse(root);
    }

    @Override
    public Campus campus() {
        return current == null ? new Campus(java.util.List.of()) : current.campus();
    }

    public ObjectCatalog catalog() {
        return current == null ? ObjectCatalog.from(campus()) : current.catalog();
    }

    /** Сериализует подготовленный кампус на копии JSON; публикует его после атомарной записи. */
    @Override
    public String save(Campus campus) throws IOException {
        JsonValue staged = new JsonReader().parse(json(loadedRoot()));
        writeSpaces(staged, campus);
        updateTypes(staged, ObjectCatalog.from(campus).types());
        Snapshot next = parse(staged);
        String saved = write(staged, path());
        current = next;
        return saved;
    }

    public String save() throws IOException {
        return write(loadedRoot(), path());
    }

    /** Экспортирует копию со всеми исходными полями, сохраняя путь рабочего манифеста. */
    public void exportTo(Path target) throws IOException {
        write(loadedRoot(), target.toAbsolutePath());
    }

    /** Заменяет рабочий манифест только после проверки всего файла, включая справочник типов. */
    public void importFrom(Path source) throws IOException {
        Snapshot next = parse(new JsonReader().parse(Files.readString(source)));
        write(next.root(), path());
        current = next;
    }

    private JsonValue loadedRoot() {
        if (current == null) throw new IllegalStateException("Manifest has not been loaded");
        return current.root();
    }

    private Snapshot parse(JsonValue root) {
        Campus campus = parser.parse(root);
        return new Snapshot(root, campus, ObjectCatalog.from(campus));
    }

    /** Сохраняет неизвестные поля существующих объектов, обновляя только данные доменной модели. */
    private void writeSpaces(JsonValue root, Campus campus) {
        Map<RoomId, Space> originals = new HashMap<>();
        campus().getAllSpaces().forEach(space -> originals.put(space.id(), space));
        for (Building building : campus.buildings()) {
            JsonValue buildingJson = findById(root.require("buildings"), building.id().value());
            for (Floor floor : building.floors()) {
                JsonValue floorJson = findById(buildingJson.require("floors"), floor.id().value());
                Map<String, JsonValue> entries = new HashMap<>();
                for (JsonValue entry : floorJson.require("spaces")) entries.put(entry.getString("id"), entry);
                JsonValue spaces = new JsonValue(JsonValue.ValueType.array);
                for (Space space : floor.spaces()) {
                    JsonValue entry = entries.get(space.id().value());
                    if (entry == null) entry = new JsonValue(JsonValue.ValueType.object);
                    else entry.remove();
                    if (!space.equals(originals.get(space.id()))) {
                        setString(entry, "id", space.id().value());
                        setString(entry, "modelNode", space.modelNodeName());
                        setString(entry, "name", space.displayName());
                        setString(entry, "description", space.description() == null ? "" : space.description());
                        setObjectDetails(entry, space);
                        entry.remove("edited");
                        entry.addChild("edited", new JsonValue(space.edited()));
                    }
                    spaces.addChild(entry);
                }
                floorJson.remove("spaces");
                floorJson.addChild("spaces", spaces);
            }
        }
    }

    private static JsonValue findById(JsonValue entries, String id) {
        for (JsonValue entry : entries) if (entry.getString("id").equals(id)) return entry;
        throw new IllegalArgumentException("Manifest entry not found: " + id);
    }

    private static void setObjectDetails(JsonValue entry, Space space) {
        setString(entry, "objectType", space.objectType().id());

        entry.remove("objectAttributes");
        JsonValue values = new JsonValue(JsonValue.ValueType.object);
        for (ObjectAttribute attribute : space.objectAttributes()) {
            JsonValue value = switch (attribute.kind()) {
                case INTEGER -> new JsonValue(((Integer) attribute.value()).longValue());
                case BOOLEAN -> new JsonValue((Boolean) attribute.value());
                case ENUM -> new JsonValue((String) attribute.value());
            };
            values.addChild(attribute.name(), value);
        }
        if (values.notEmpty()) entry.addChild("objectAttributes", values);
    }

    /** Настройка типа общая для всех его объектов, в том числе не входящих в текущий выбор. */
    private static void updateTypes(JsonValue root, List<ObjectType> types) {
        JsonValue definitions = root.require("objectTypes");
        Set<String> used = new HashSet<>();
        for (ObjectType type : types) {
            used.add(type.id());
            JsonValue definition = null;
            for (JsonValue entry : definitions) {
                if (entry.getString("id").equals(type.id())) { definition = entry; break; }
            }
            if (definition == null) {
                definition = new JsonValue(JsonValue.ValueType.object);
                definition.addChild("id", new JsonValue(type.id()));
                definitions.addChild(definition);
            }
            setString(definition, "name", type.name());
            definition.remove("groupBy");
            if (type.groupBy() != null) definition.addChild("groupBy", new JsonValue(type.groupBy()));
        }
        for (JsonValue entry = definitions.child; entry != null;) {
            JsonValue next = entry.next;
            if (!used.contains(entry.getString("id"))) entry.remove();
            entry = next;
        }
    }

    private static void setString(JsonValue entry, String field, String value) {
        entry.remove(field);
        entry.addChild(field, new JsonValue(value));
    }

    private Path path() {
        return (localPath == null ? Gdx.files.local(MANIFEST_PATH).file().toPath() : localPath).toAbsolutePath();
    }

    private static String write(JsonValue root, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        Path pending = Files.createTempFile(target.getParent(), "manifest-", ".tmp");
        try {
            Files.writeString(pending, json(root));
            Files.move(pending, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(pending);
        }
        return target.toString();
    }

    private static String json(JsonValue root) {
        return root.prettyPrint(JsonWriter.OutputType.json, 2);
    }
}

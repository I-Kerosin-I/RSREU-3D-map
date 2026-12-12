package org.rsreu.map.content;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;

import org.rsreu.map.domain.campus.Campus;
import org.rsreu.map.domain.campus.ObjectAttribute;
import org.rsreu.map.domain.campus.ObjectCatalog;
import org.rsreu.map.domain.campus.ObjectType;
import org.rsreu.map.domain.campus.Space;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Хранит исходный манифест и публикует новый кампус только после успешного сохранения. */
public final class ManifestStore {

    private static final String MANIFEST_PATH = "assets/manifest.json";

    private final ManifestParser parser = new ManifestParser();
    private final Path localPath;
    private Snapshot current;

    private record Snapshot(JsonValue root, Campus campus, ObjectCatalog catalog) {
    }

    public ManifestStore() {
        this(null);
    }

    public ManifestStore(Path localPath) {
        this.localPath = localPath;
    }

    public void load() {
        FileHandle file = new FileHandle(path().toFile());
        JsonValue root = localPath != null || file.exists() ? new JsonReader().parse(file) : new ManifestLoader().load();
        current = parse(root);
    }

    public Campus campus() {
        return current == null ? new Campus(java.util.List.of()) : current.campus();
    }

    public ObjectCatalog catalog() {
        return current == null ? ObjectCatalog.from(campus()) : current.catalog();
    }

    /** Подготавливает изменения на копии, чтобы ошибка записи не изменила активный кампус. */
    public String upsertAndSave(Space space, String floorId) throws IOException {
        if (!space.floorId().value().equals(floorId)) {
            throw new IllegalArgumentException("Object floor does not match the selected floor");
        }
        return upsertAndSaveAll(List.of(space));
    }

    /** Проверяет и сохраняет все редактируемые объекты вместе, атомарно заменяя файл один раз. */
    public String upsertAndSaveAll(List<Space> spaces) throws IOException {
        if (spaces.isEmpty()) throw new IllegalArgumentException("Cannot save an empty object selection");
        JsonValue staged = new JsonReader().parse(json(loadedRoot()));
        Set<String> changed = new HashSet<>();
        Map<String, ObjectType> changedTypes = new LinkedHashMap<>();
        for (Space space : spaces) {
            ObjectType type = space.objectType();
            if (type == null) throw new IllegalArgumentException("Object type must be specified");
            ObjectType previous = changedTypes.putIfAbsent(type.id(), type);
            if (previous != null && !previous.equals(type)) {
                throw new IllegalArgumentException("Conflicting object type definitions in the update batch: " + type.name());
            }
            if (!changed.add(space.id().value())) throw new IllegalArgumentException("Duplicate object in the update batch");
            JsonValue entry = findEntry(staged, space, space.floorId().value());
            setString(entry, "name", space.displayName());
            setString(entry, "description", space.description() == null ? "" : space.description());
            setObjectDetails(entry, space);
            entry.remove("edited");
            entry.addChild("edited", new JsonValue(true));
        }
        updateTypes(staged, changedTypes);
        Snapshot next = parse(staged);
        String saved = write(staged);
        current = next;
        return saved;
    }

    public String save() throws IOException {
        return write(loadedRoot());
    }

    private JsonValue loadedRoot() {
        if (current == null) throw new IllegalStateException("Manifest has not been loaded");
        return current.root();
    }

    private Snapshot parse(JsonValue root) {
        Campus campus = parser.parse(root);
        Set<String> ids = new HashSet<>();
        Set<String> nodes = new HashSet<>();
        for (Space space : campus.getAllSpaces()) {
            if (!ids.add(space.id().value()) || !nodes.add(space.modelNodeName())) {
                throw new IllegalArgumentException("Duplicate object ID or hitbox: " + space.id().value());
            }
        }
        return new Snapshot(root, campus, ObjectCatalog.from(campus));
    }

    private static JsonValue findEntry(JsonValue root, Space space, String floorId) {
        String id = space.id().value();
        JsonValue destination = null;
        boolean ambiguousFloor = false;
        for (JsonValue building : root.require("buildings")) {
            for (JsonValue floor : building.require("floors")) {
                String currentFloor = floor.getString("id");
                if (currentFloor.equals(floorId)) {
                    ambiguousFloor = destination != null;
                    destination = floor;
                }
                JsonValue spaces = floor.get("spaces");
                if (spaces == null) continue;
                for (JsonValue entry : spaces) {
                    boolean sameId = id.equals(entry.getString("id"));
                    boolean sameNode = space.modelNodeName().equals(entry.getString("modelNode"));
                    if (!sameId && !sameNode) continue;
                    if (!sameId || !sameNode || !currentFloor.equals(space.floorId().value())) {
                        throw new IllegalArgumentException("Object ID or hitbox is already used by another object");
                    }
                    return entry;
                }
            }
        }
        if (destination == null || ambiguousFloor || !space.floorId().value().equals(floorId)) {
            throw new IllegalArgumentException("Could not determine the object floor: " + floorId);
        }
        JsonValue spaces = destination.get("spaces");
        if (spaces == null) {
            spaces = new JsonValue(JsonValue.ValueType.array);
            destination.addChild("spaces", spaces);
        }
        JsonValue entry = new JsonValue(JsonValue.ValueType.object);
        entry.addChild("id", new JsonValue(id));
        entry.addChild("modelNode", new JsonValue(space.modelNodeName()));
        spaces.addChild(entry);
        return entry;
    }

    private static void setObjectDetails(JsonValue entry, Space space) {
        setString(entry, "objectType", space.objectType().id());

        entry.remove("objectAttributes");
        JsonValue values = new JsonValue(JsonValue.ValueType.object);
        Set<String> used = new HashSet<>();
        for (ObjectAttribute attribute : space.objectAttributes()) {
            if (!used.add(attribute.key())) {
                throw new IllegalArgumentException("Duplicate attribute: " + attribute.name());
            }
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
    private static void updateTypes(JsonValue root, Map<String, ObjectType> changedTypes) {
        JsonValue definitions = root.require("objectTypes");
        for (ObjectType type : changedTypes.values()) {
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
        Set<String> used = new HashSet<>();
        for (JsonValue building : root.require("buildings")) {
            for (JsonValue floor : building.require("floors")) {
                for (JsonValue space : floor.require("spaces")) used.add(space.getString("objectType"));
            }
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

    private String write(JsonValue root) throws IOException {
        Path target = path();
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

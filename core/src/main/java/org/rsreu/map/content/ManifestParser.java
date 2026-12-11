package org.rsreu.map.content;

import com.badlogic.gdx.utils.JsonValue;
import org.rsreu.map.domain.campus.Building;
import org.rsreu.map.domain.campus.Campus;
import org.rsreu.map.domain.campus.Floor;
import org.rsreu.map.domain.campus.ObjectAttribute;
import org.rsreu.map.domain.campus.ObjectCatalog;
import org.rsreu.map.domain.campus.ObjectType;
import org.rsreu.map.domain.campus.Space;
import org.rsreu.map.domain.model.BuildingId;
import org.rsreu.map.domain.model.FloorId;
import org.rsreu.map.domain.model.RoomId;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Разбирает единственный формат манифеста: справочник типов и ссылки объектов на него. */
public final class ManifestParser {
    public Campus parse(JsonValue root) {
        if (root == null || !root.isObject()) throw new IllegalArgumentException("Ожидается объект манифеста");
        Map<String, ObjectType> types = new LinkedHashMap<>();
        Set<String> names = new HashSet<>();
        for (JsonValue entry : array(root, "objectTypes")) {
            ObjectType type = new ObjectType(entry.getString("id"), entry.getString("name"), entry.getString("groupBy", null));
            if (types.putIfAbsent(type.id(), type) != null || !names.add(ObjectCatalog.key(type.name()))) {
                throw new IllegalArgumentException("Повторяющийся тип объекта: " + type.name());
            }
        }
        List<Building> buildings = new ArrayList<>();
        for (JsonValue building : array(root, "buildings")) {
            BuildingId buildingId = new BuildingId(building.getString("id"));
            List<Floor> floors = new ArrayList<>();
            for (JsonValue floor : array(building, "floors")) {
                FloorId floorId = new FloorId(floor.getString("id"));
                List<Space> spaces = new ArrayList<>();
                for (JsonValue entry : array(floor, "spaces")) {
                    JsonValue reference = entry.require("objectType");
                    if (!reference.isString()) throw new IllegalArgumentException("objectType должен содержать ID типа");
                    ObjectType type = types.get(reference.asString());
                    if (type == null) throw new IllegalArgumentException("Неизвестный тип объекта: " + reference.asString());
                    spaces.add(new Space(new RoomId(entry.getString("id")), entry.getString("name"), floorId,
                        entry.getString("modelNode"), entry.getString("description", null), entry.getBoolean("edited", false),
                        type, readAttributes(entry.get("objectAttributes"))));
                }
                floors.add(new Floor(floorId, buildingId, floor.getInt("level", 1), floor.getFloat("heightMeters", 0f), spaces));
            }
            buildings.add(new Building(buildingId, building.getString("name", buildingId.value()), floors));
        }
        Campus campus = new Campus(buildings);
        ObjectCatalog.from(campus);
        return campus;
    }

    private static JsonValue array(JsonValue parent, String name) {
        JsonValue value = parent.require(name);
        if (!value.isArray()) throw new IllegalArgumentException("Ожидается массив: " + name);
        return value;
    }

    private static List<ObjectAttribute> readAttributes(JsonValue values) {
        if (values == null) return List.of();
        if (!values.isObject()) throw new IllegalArgumentException("Ожидается объект атрибутов");
        List<ObjectAttribute> attributes = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        for (JsonValue value : values) {
            ObjectAttribute attribute = switch (value.type()) {
                case longValue -> new ObjectAttribute(value.name, ObjectAttribute.Kind.INTEGER, Math.toIntExact(value.asLong()));
                case booleanValue -> new ObjectAttribute(value.name, ObjectAttribute.Kind.BOOLEAN, value.asBoolean());
                case stringValue -> new ObjectAttribute(value.name, ObjectAttribute.Kind.ENUM, value.asString());
                default -> throw new IllegalArgumentException("Недопустимый вид атрибута: " + value.name);
            };
            if (!keys.add(attribute.key())) throw new IllegalArgumentException("Повторяющийся атрибут: " + attribute.name());
            attributes.add(attribute);
        }
        return List.copyOf(attributes);
    }
}
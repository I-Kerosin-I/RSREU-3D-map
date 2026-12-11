package org.rsreu.map.content;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.utils.JsonValue;

import org.rsreu.map.domain.campus.Building;
import org.rsreu.map.domain.campus.Campus;
import org.rsreu.map.domain.campus.CategoryDef;
import org.rsreu.map.domain.campus.CategoryTaxonomy;
import org.rsreu.map.domain.campus.Floor;
import org.rsreu.map.domain.campus.ObjectAttribute;
import org.rsreu.map.domain.campus.ObjectType;
import org.rsreu.map.domain.campus.Space;
import org.rsreu.map.domain.campus.SpaceType;
import org.rsreu.map.domain.campus.SubcategoryDef;
import org.rsreu.map.domain.model.BuildingId;
import org.rsreu.map.domain.model.FloorId;
import org.rsreu.map.domain.model.RoomId;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Преобразует данные манифеста JsonValue в доменный объект Campus.
 * При повреждении манифеста возвращает минимальный кампус-заглушку,
 * чтобы приложение продолжало отрисовку без метаданных аудиторий.
 */
public class ManifestParser {

    public ManifestParser() {
    }

    /**
     * Разбирает манифест JsonValue в доменный объект Campus.
     *
     * @param root разобранный JSON-манифест
     * @return доменный объект Campus
     */
    public Campus parse(JsonValue root) {
        if (root == null) {
            return createStubCampus();
        }

        try {
            return parseFullCampus(root, parseCategories(root));
        } catch (Exception e) {
            Gdx.app.error("ManifestParser", "Failed to parse full manifest, using stub data: " + e.getMessage(), e);
            return createStubCampus();
        }
    }

    /**
     * Преобразует раздел {@code categories} верхнего уровня манифеста
     * в классификатор для отображения в панели объектов.
     *
     * @param root разобранный JSON-манифест
     * @return классификатор категорий; пустой, если категории не заданы в манифесте
     */
    public CategoryTaxonomy parseCategories(JsonValue root) {
        JsonValue categoriesArray = root == null ? null : root.get("categories");
        if (categoriesArray == null) {
            return CategoryTaxonomy.EMPTY;
        }

        List<CategoryDef> categories = new ArrayList<>();
        for (JsonValue categoryValue : categoriesArray) {
            String id = categoryValue.getString("id", null);
            if (id == null) {
                continue;
            }
            String name = categoryValue.getString("name", id);

            List<SubcategoryDef> subcategories = new ArrayList<>();
            JsonValue subcategoriesArray = categoryValue.get("subcategories");
            if (subcategoriesArray != null) {
                for (JsonValue subcategoryValue : subcategoriesArray) {
                    String subId = subcategoryValue.getString("id", null);
                    if (subId == null) {
                        continue;
                    }
                    subcategories.add(new SubcategoryDef(subId, subcategoryValue.getString("name", subId)));
                }
            }

            categories.add(new CategoryDef(id, name, subcategories));
        }
        return new CategoryTaxonomy(categories);
    }

    Campus parseFullCampus(JsonValue root, CategoryTaxonomy taxonomy) {
        List<Building> buildings = new ArrayList<>();

        JsonValue buildingsArray = root.get("buildings");
        if (buildingsArray != null) {
            for (JsonValue buildingValue : buildingsArray) {
                Building building = parseBuilding(buildingValue, taxonomy);
                if (building != null) {
                    buildings.add(building);
                }
            }
        }

        return new Campus(buildings);
    }

    private Building parseBuilding(JsonValue buildingValue, CategoryTaxonomy taxonomy) {
        String id = buildingValue.getString("id", null);
        String name = buildingValue.getString("name", "Unknown Building");

        if (id == null) return null;

        List<Floor> floors = new ArrayList<>();
        JsonValue floorsArray = buildingValue.get("floors");
        if (floorsArray != null) {
            for (JsonValue floorValue : floorsArray) {
                Floor floor = parseFloor(floorValue, id, taxonomy);
                if (floor != null) {
                    floors.add(floor);
                }
            }
        }

        return new Building(new BuildingId(id), name, floors);
    }

    private Floor parseFloor(JsonValue floorValue, String buildingId, CategoryTaxonomy taxonomy) {
        String id = floorValue.getString("id", null);
        int level = floorValue.getInt("level", 1);
        float heightMeters = (float) floorValue.getFloat("heightMeters", 0f);

        if (id == null) return null;

        List<Space> spaces = new ArrayList<>();
        JsonValue spacesArray = floorValue.get("spaces");
        if (spacesArray != null) {
            for (JsonValue spaceValue : spacesArray) {
                Space space = parseSpace(spaceValue, id, taxonomy);
                if (space != null) {
                    spaces.add(space);
                }
            }
        }

        return new Floor(new FloorId(id), new BuildingId(buildingId), level, heightMeters, spaces);
    }

    private Space parseSpace(JsonValue spaceValue, String floorId, CategoryTaxonomy taxonomy) {
        String id = spaceValue.getString("id", null);
        String name = spaceValue.getString("name", "Unknown Space");
        String typeStr = spaceValue.getString("type", "OTHER");
        String modelNode = spaceValue.getString("modelNode", "");
        String description = spaceValue.getString("description", null);
        String category = spaceValue.getString("category", null);
        String subcategory = spaceValue.getString("subcategory", null);
        Integer seats = spaceValue.has("seats") ? spaceValue.getInt("seats") : null;
        List<String> equipment = parseStringList(spaceValue.get("equipment"));
        Map<String, String> attributes = parseAttributes(spaceValue.get("attributes"));
        boolean edited = spaceValue.getBoolean("edited", false);

        if (id == null) return null;

        SpaceType type = parseSpaceType(typeStr);

        JsonValue savedType = spaceValue.get("objectType");
        ObjectType objectType = savedType == null ? legacyType(type, category, taxonomy)
            : new ObjectType(savedType.getString("id"), savedType.getString("name"));
        List<ObjectAttribute> values = savedType == null
            ? legacyAttributes(category, subcategory, seats, equipment, attributes, taxonomy)
            : readObjectAttributes(spaceValue.get("objectAttributes"));
        return new Space(new RoomId(id), name, new FloorId(floorId), type, modelNode, description,
            category, subcategory, seats, equipment, attributes, edited, objectType, values);
    }

    private static ObjectType legacyType(SpaceType type, String category, CategoryTaxonomy taxonomy) {
        if (category == null) return ObjectType.fromLegacy(type);
        return switch (category) {
            case "departments", "rooms" -> ObjectType.ROOM;
            case "wc" -> ObjectType.RESTROOM;
            case "amphitheater" -> ObjectType.AMPHITHEATER;
            case "canteen" -> ObjectType.named("Столовая / буфет");
            case "coffee" -> ObjectType.named("Кофе-автомат");
            case "lounge" -> ObjectType.named("Лаунж-зона");
            case "monument" -> ObjectType.named("Памятник");
            case "open_room" -> ObjectType.named("Открытая аудитория");
            default -> ObjectType.named(taxonomy.find(category).map(CategoryDef::name).orElse(category));
        };
    }

    private static List<ObjectAttribute> legacyAttributes(String category, String subcategory, Integer seats,
                                                           List<String> equipment, Map<String, String> attributes,
                                                           CategoryTaxonomy taxonomy) {
        Map<String, ObjectAttribute> values = new LinkedHashMap<>();
        if (subcategory != null && !subcategory.isBlank() && category != null) {
            String name = switch (category) {
                case "departments" -> ObjectAttribute.DEPARTMENT;
                case "wc" -> ObjectAttribute.GENDER;
                default -> "Подкатегория";
            };
            String value = taxonomy.find(category).stream().flatMap(def -> def.subcategories().stream())
                .filter(sub -> sub.id().equals(subcategory)).findFirst().map(SubcategoryDef::name)
                .orElse(subcategory);
            if (!"wc".equals(category) || "m".equals(subcategory) || "f".equals(subcategory)) {
                addLegacyValue(values, name, ObjectAttribute.Kind.ENUM, value);
            }
        }
        if (seats != null) addLegacyValue(values, ObjectAttribute.SEATS, ObjectAttribute.Kind.INTEGER, seats);
        equipment.stream().filter(item -> !item.isBlank()).forEach(item ->
            addLegacyValue(values, item, ObjectAttribute.Kind.BOOLEAN, true));
        attributes.forEach((name, value) -> {
            if (!value.isBlank()) addLegacyValue(values, name, ObjectAttribute.Kind.ENUM, value);
        });
        return List.copyOf(values.values());
    }

    private static void addLegacyValue(Map<String, ObjectAttribute> values, String name,
                                       ObjectAttribute.Kind kind, Object value) {
        ObjectAttribute attribute = new ObjectAttribute(name, kind, value);
        ObjectAttribute existing = values.get(attribute.key());
        if (attribute.equals(existing)) return;
        for (int i = 2; values.containsKey(attribute.key()); i++) {
            attribute = new ObjectAttribute(name + " (" + i + ")", kind, value);
        }
        values.put(attribute.key(), attribute);
    }

    private static List<ObjectAttribute> readObjectAttributes(JsonValue attributes) {
        if (attributes == null) return List.of();
        if (!attributes.isObject()) throw new IllegalArgumentException("Ожидается объект атрибутов");
        List<ObjectAttribute> values = new ArrayList<>();
        for (JsonValue value : attributes) {
            ObjectAttribute attribute = switch (value.type()) {
                case longValue -> new ObjectAttribute(value.name, ObjectAttribute.Kind.INTEGER,
                    Math.toIntExact(value.asLong()));
                case booleanValue -> new ObjectAttribute(value.name, ObjectAttribute.Kind.BOOLEAN, value.asBoolean());
                case stringValue -> new ObjectAttribute(value.name, ObjectAttribute.Kind.ENUM, value.asString());
                default -> throw new IllegalArgumentException("Недопустимый вид атрибута: " + value.name);
            };
            values.add(attribute);
        }
        return List.copyOf(values);
    }

    private List<String> parseStringList(JsonValue arrayValue) {
        if (arrayValue == null || !arrayValue.isArray()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        for (JsonValue value = arrayValue.child(); value != null; value = value.next()) {
            if (value.isString()) {
                values.add(value.asString());
            }
        }
        return values;
    }

    private Map<String, String> parseAttributes(JsonValue objectValue) {
        if (objectValue == null || !objectValue.isObject()) {
            return Map.of();
        }
        Map<String, String> attributes = new LinkedHashMap<>();        for (JsonValue value = objectValue.child(); value != null; value = value.next()) {
            if (value.name != null && !value.name.isBlank()) {
                attributes.put(value.name, value.asString());
            }
        }
        return attributes;
    }

    private SpaceType parseSpaceType(String typeStr) {
        try {
            return SpaceType.valueOf(typeStr.toUpperCase());
        } catch (IllegalArgumentException e) {
            return SpaceType.OTHER;
        }
    }

    private Campus createStubCampus() {
        // Создаём минимальный кампус-заглушку для тестирования.
        Space stubSpace = new Space(
            new RoomId("room_test"),
            "Test Room",
            new FloorId("1"),
            SpaceType.ROOM,
            "test_node",
            null,
            null,
            null,
            null,
            List.of(),
            Map.of(),
            false
        );

        Floor stubFloor = new Floor(
            new FloorId("1"),
            new BuildingId("main"),
            1,
            0f,
            List.of(stubSpace)
        );

        Building stubBuilding = new Building(
            new BuildingId("main"),
            "Main Building",
            List.of(stubFloor)
        );

        return new Campus(List.of(stubBuilding));
    }
}

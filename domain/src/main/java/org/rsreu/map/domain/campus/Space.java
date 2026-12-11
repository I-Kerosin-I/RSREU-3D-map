package org.rsreu.map.domain.campus;

import org.rsreu.map.domain.model.FloorId;
import org.rsreu.map.domain.model.RoomId;

import java.util.List;
import java.util.Map;

/**
 * Представляет любое пространство для навигации: аудиторию, коридор, лестничную клетку, лифтовой холл и т. д.
 * <p>
 * Помимо отображаемых полей помещение содержит необязательные структурированные
 * атрибуты (число мест, оборудование) и произвольные атрибуты «ключ / значение»
 * для паспорта аудитории; все они могут отсутствовать и нормализуются до пустых значений.
 * <p>
 * Флаг {@code edited} отмечает аудитории, зарегистрированные через редактор:
 * дерево объектов показывает только их, а массово импортированные аудитории
 * остаются доступными через поиск и подсказки, не загромождая дерево.
 */
public record Space(
    RoomId id,
    String displayName,
    FloorId floorId,
    SpaceType type,
    String modelNodeName,
    String description,
    String category,
    String subcategory,
    Integer seats,
    List<String> equipment,
    Map<String, String> attributes,
    boolean edited,
    ObjectType objectType,
    List<ObjectAttribute> objectAttributes
) {

    public Space(RoomId id, String displayName, FloorId floorId, SpaceType type, String modelNodeName,
                 String description, String category, String subcategory, Integer seats,
                 List<String> equipment, Map<String, String> attributes, boolean edited) {
        this(id, displayName, floorId, type, modelNodeName, description, category, subcategory,
            seats, equipment, attributes, edited, ObjectType.fromLegacy(type), List.of());
    }

    public Space {
        if (id == null) throw new IllegalArgumentException("Space id cannot be null");
        if (displayName == null || displayName.isBlank()) {
            throw new IllegalArgumentException("Space displayName cannot be null or blank");
        }
        if (floorId == null) throw new IllegalArgumentException("Space floorId cannot be null");
        if (type == null) throw new IllegalArgumentException("Space type cannot be null");
        if (modelNodeName == null || modelNodeName.isBlank()) {
            throw new IllegalArgumentException("Space modelNodeName cannot be null or blank");
        }
        equipment = equipment == null ? List.of() : List.copyOf(equipment);
        attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
        if (objectType == null) throw new IllegalArgumentException("Укажите тип объекта");
        objectAttributes = List.copyOf(objectAttributes);
    }

    /** Обновляет поля редактора, не меняя идентификатор и геометрию помещения. */
    public Space withObjectDetails(String name, String description, ObjectType type,
                                   List<ObjectAttribute> values) {
        return new Space(id, name, floorId, this.type, modelNodeName, description,
            category, subcategory, seats, equipment, attributes, edited, type, values);
    }

    /** Существующие подгруппы кафедр и WC основаны на конкретных свойствах перечисления. */
    public String objectGroup() {
        String field;
        if (objectType.id().equals(ObjectType.RESTROOM.id())) {
            field = ObjectAttribute.GENDER;
        } else if (objectType.id().equals(ObjectType.ROOM.id())
                || objectType.id().equals(ObjectType.AMPHITHEATER.id())) {
            field = ObjectAttribute.DEPARTMENT;
        } else {
            return null;
        }
        return objectAttributes.stream()
            .filter(attribute -> attribute.kind() == ObjectAttribute.Kind.ENUM
                && attribute.key().equals(ObjectCatalog.key(field)))
            .map(attribute -> (String) attribute.value()).findFirst().orElse(null);
    }
}

package org.rsreu.map.domain.campus;

import org.rsreu.map.domain.model.FloorId;
import org.rsreu.map.domain.model.RoomId;

import java.util.List;
import java.util.Map;

/**
 * Represents any navigable space: room, corridor, stairwell, elevator hall, etc.
 * <p>
 * Besides the display fields, a space carries optional structured attributes
 * (seat count, equipment) and free-form key/value attributes for the room
 * passport; all of them may be absent and are normalized to empty values.
 * <p>
 * The {@code edited} flag marks rooms registered through the room editor: the
 * object hierarchy lists only those, while bulk-imported rooms stay available
 * through search and tooltips without cluttering the tree.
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

    /** Updates editor fields without changing the identity or geometry of the space. */
    public Space withObjectDetails(String name, String description, ObjectType type,
                                   List<ObjectAttribute> values) {
        return new Space(id, name, floorId, this.type, modelNodeName, description,
            category, subcategory, seats, equipment, attributes, edited, type, values);
    }

    /** The established department and WC subgroups are based on specific enum properties. */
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

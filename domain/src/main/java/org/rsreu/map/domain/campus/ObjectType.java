package org.rsreu.map.domain.campus;

/** A type used by the room editor, independent of the legacy SpaceType enum. */
public record ObjectType(String id, String name) {

    public static final ObjectType ROOM = named("Аудитория");
    public static final ObjectType AMPHITHEATER = named("Аудитория-амфитеатр");
    public static final ObjectType RESTROOM = named("WC");

    public ObjectType {
        if (id == null || id.isBlank() || name == null || name.isBlank()) {
            throw new IllegalArgumentException("Укажите название типа объекта");
        }
        name = name.strip();
    }

    public static ObjectType named(String name) {
        return new ObjectType(ObjectCatalog.key(name), name);
    }

    public static ObjectType fromLegacy(SpaceType type) {
        return switch (type) {
            case ROOM -> ROOM;
            case RESTROOM -> RESTROOM;
            case CORRIDOR -> named("Коридор");
            case STAIRS -> named("Лестница");
            case ELEVATOR -> named("Лифт");
            case ENTRANCE -> named("Вход");
            case OTHER -> named("Другое");
        };
    }
}

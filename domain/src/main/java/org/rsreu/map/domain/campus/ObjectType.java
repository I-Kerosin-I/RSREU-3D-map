package org.rsreu.map.domain.campus;

/** Тип объекта из манифеста; groupBy задаёт имя атрибута группировки или null. */
public record ObjectType(String id, String name, String groupBy) {

    public ObjectType(String id, String name) {
        this(id, name, null);
    }

    public ObjectType {
        if (id == null || id.isBlank() || name == null || name.isBlank()) {
            throw new IllegalArgumentException("Укажите название типа объекта");
        }
        name = name.strip();
        groupBy = groupBy == null || groupBy.isBlank() ? null : groupBy.strip();
    }

    public static ObjectType named(String name) {
        return new ObjectType(ObjectCatalog.key(name), name);
    }

    public ObjectType withGrouping(String attributeName) {
        return new ObjectType(id, name, attributeName);
    }
}

package org.rsreu.map.domain.campus;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

/** Запись о массовом редактировании: пропущенные поля и неуказанные атрибуты сохраняют значения каждой аудитории. */
public record SpaceEdit(String name, boolean changeDescription, String description, ObjectType type,
                        List<ObjectAttribute> assigned, Set<String> removedKeys) {
    public SpaceEdit {
        if (name != null && name.isBlank()) throw new IllegalArgumentException("Object name cannot be blank.");
        assigned = List.copyOf(assigned);
        removedKeys = Set.copyOf(removedKeys);
    }

    public Space applyTo(Space space) {
        ObjectType nextType = type == null ? space.objectType() : type;
        var attributes = new LinkedHashMap<String, ObjectAttribute>();
        if (nextType != null && space.objectType() != null && nextType.id().equals(space.objectType().id())) {
            for (ObjectAttribute attribute : space.objectAttributes()) attributes.put(attribute.key(), attribute);
        }
        removedKeys.forEach(key -> attributes.remove(ObjectCatalog.key(key)));
        for (ObjectAttribute attribute : assigned) attributes.put(attribute.key(), attribute);
        return space.withObjectDetails(name == null ? space.displayName() : name,
            changeDescription ? description : space.description(), nextType, List.copyOf(attributes.values()));
    }
}

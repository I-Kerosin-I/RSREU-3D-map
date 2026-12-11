package org.rsreu.map.domain.campus;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Варианты редактора, полученные из назначенных значений; неиспользуемые варианты отдельно не хранятся. */
public final class ObjectCatalog {

    public record AttributeDefinition(String name, ObjectAttribute.Kind kind, List<String> options) {
        public AttributeDefinition {
            options = List.copyOf(options);
        }
    }

    private static final class AttributeUsage {
        final ObjectAttribute first;
        final Map<String, String> options = new LinkedHashMap<>();

        AttributeUsage(ObjectAttribute first) {
            this.first = first;
        }
    }

    private final List<ObjectType> types;
    private final Map<String, List<AttributeDefinition>> attributes;

    private ObjectCatalog(List<ObjectType> types, Map<String, List<AttributeDefinition>> attributes) {
        this.types = types;
        this.attributes = attributes;
    }

    public static ObjectCatalog from(Campus campus) {
        Map<String, ObjectType> types = new LinkedHashMap<>();
        Map<String, Map<String, AttributeUsage>> usage = new LinkedHashMap<>();
        for (Space space : campus.getAllSpaces()) {
            ObjectType type = space.objectType();
            types.putIfAbsent(type.id(), type);
            Map<String, AttributeUsage> forType = usage.computeIfAbsent(type.id(), id -> new LinkedHashMap<>());
            for (ObjectAttribute attribute : space.objectAttributes()) {
                AttributeUsage assigned = forType.computeIfAbsent(attribute.key(), key -> new AttributeUsage(attribute));
                if (assigned.first.kind() != attribute.kind()) {
                    throw new IllegalArgumentException("У атрибута «" + attribute.name()
                        + "» типа «" + type.name() + "» заданы разные виды значений");
                }
                if (attribute.kind() == ObjectAttribute.Kind.ENUM) {
                    String value = (String) attribute.value();
                    assigned.options.putIfAbsent(key(value), value);
                }
            }
        }
        Map<String, List<AttributeDefinition>> definitions = new LinkedHashMap<>();
        usage.forEach((id, forType) -> definitions.put(id, forType.values().stream()
            .map(value -> new AttributeDefinition(value.first.name(), value.first.kind(), List.copyOf(value.options.values())))
            .toList()));
        return new ObjectCatalog(List.copyOf(types.values()), Map.copyOf(definitions));
    }

    public List<ObjectType> types() {
        return types;
    }

    public List<AttributeDefinition> attributes(ObjectType type) {
        return type == null ? List.of() : attributes.getOrDefault(type.id(), List.of());
    }

    public static String key(String text) {
        return text.strip().replaceAll("(?U)\\s+", " ").toLowerCase(Locale.ROOT);
    }
}

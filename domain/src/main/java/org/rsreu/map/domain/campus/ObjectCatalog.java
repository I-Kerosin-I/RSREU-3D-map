package org.rsreu.map.domain.campus;

import static java.util.stream.Collectors.toUnmodifiableList;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Справочник типов объектов, атрибутов и вариантов ENUM для редактора.
 * Строится по текущим помещениям кампуса и содержит только используемые данные.
 */
public final class ObjectCatalog {

    /** Описание атрибута; options содержит встречающиеся варианты ENUM и пуст для остальных видов. */
    public record AttributeDefinition(String name, ObjectAttribute.Kind kind, List<String> options) {
        public AttributeDefinition {
            options = List.copyOf(options);
        }
    }

    /** Собирает сведения об одном атрибуте в пределах одного типа объекта. */
    private static final class AttributeUsage {
        /** Первый найденный атрибут задаёт отображаемое имя и вид значения. */
        final ObjectAttribute first;
        /** Уникальные варианты ENUM: ключ для сравнения → исходный текст первого варианта. */
        final Map<String, String> options = new LinkedHashMap<>();

        AttributeUsage(ObjectAttribute first) {
            this.first = first;
        }
    }

    /** Типы объектов в порядке первого появления в кампусе. */
    private final List<ObjectType> types;
    /** Идентификатор типа объекта → описания его атрибутов. */
    private final Map<String, List<AttributeDefinition>> attributes;

    private ObjectCatalog(List<ObjectType> types, Map<String, List<AttributeDefinition>> attributes) {
        this.types = types;
        this.attributes = attributes;
    }

    /**
     * Собирает справочник, обходя все помещения; повторяющиеся имена и варианты объединяются.
     *
     * @throws IllegalArgumentException если у одного атрибута в пределах типа объекта разные виды значений
     */
    public static ObjectCatalog from(Campus campus) {
        Map<String, ObjectType> types = new LinkedHashMap<>();
        Map<String, Map<String, AttributeUsage>> usage = new LinkedHashMap<>();
        for (Space space : campus.getAllSpaces()) {
            ObjectType type = space.objectType();
            if (type == null) continue;
            ObjectType existing = types.putIfAbsent(type.id(), type);
            if (existing != null && !existing.equals(type)) {
                throw new IllegalArgumentException("Conflicting object type definition: " + type.id());
            }
            Map<String, AttributeUsage> forType = usage.computeIfAbsent(type.id(), id -> new LinkedHashMap<>());
            for (ObjectAttribute attribute : space.objectAttributes()) {
                AttributeUsage assigned = forType.computeIfAbsent(attribute.key(), key -> new AttributeUsage(attribute));
                if (assigned.first.kind() != attribute.kind()) {
                    throw new IllegalArgumentException("Attribute '" + attribute.name()
                        + "' of object type '" + type.name() + "' has inconsistent value kinds");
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
            .collect(toUnmodifiableList())));
        return new ObjectCatalog(List.copyOf(types.values()), Map.copyOf(definitions));
    }

    /** Возвращает неизменяемый список используемых типов объектов. */
    public List<ObjectType> types() {
        return types;
    }

    /** Возвращает атрибуты типа объекта; для неизвестного типа или null — пустой список. */
    public List<AttributeDefinition> attributes(ObjectType type) {
        return type == null ? List.of() : attributes.getOrDefault(type.id(), List.of());
    }

    /** Убирает крайние и повторные пробелы, переводит в нижний регистр. */
    public static String key(String text) {
        return text.strip().replaceAll("[\\s\\p{Z}\\u0085]+", " ").toLowerCase(Locale.ROOT);
    }
}

package org.rsreu.map.domain.campus;

/**
 * Атрибут объекта карты: имя, тип и заданное значение, например «Количество мест» — 30.
 * Объект хранит свои атрибуты в {@link Space#objectAttributes()}; если значение
 * не задано, соответствующего атрибута в списке нет. Значение {@code null} недопустимо.
 *
 * @param name непустое имя атрибута; пробелы по краям удаляются
 * @param kind тип значения: {@code INTEGER}, {@code BOOLEAN} или {@code ENUM}
 * @param value значение: {@link Integer}, {@link Boolean} или непустая {@link String}
 *              соответственно типу; для {@code ENUM} строка содержит выбранный вариант
 */
public record ObjectAttribute(String name, Kind kind, Object value) {

    public enum Kind {
        INTEGER, BOOLEAN, ENUM
    }

    public ObjectAttribute {
        if (name == null || name.isBlank() || kind == null) {
            throw new IllegalArgumentException("Attribute name and kind must be specified");
        }
        name = name.strip();
        boolean valid = switch (kind) {
            case INTEGER -> value instanceof Integer;
            case BOOLEAN -> value instanceof Boolean;
            case ENUM -> value instanceof String text && !text.isBlank();
        };
        if (!valid) {
            throw new IllegalArgumentException("Invalid value for attribute «" + name + "»");
        }
    }

    public String key() {
        return ObjectCatalog.key(name);
    }

    /** Текст значения для карточки и названия группы; false и ноль также отображаются. */
    public String displayValue() {
        return kind == Kind.BOOLEAN ? ((Boolean) value ? "Да" : "Нет") : value.toString();
    }
}

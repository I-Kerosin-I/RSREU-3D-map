package org.rsreu.map.domain.campus;

/** Одно назначенное значение. Отсутствие представляется пропуском атрибута. */
public record ObjectAttribute(String name, Kind kind, Object value) {

    public static final String DEPARTMENT = "Кафедра";
    public static final String GENDER = "Пол";
    public static final String SEATS = "Количество мест";

    public enum Kind {
        INTEGER, BOOLEAN, ENUM
    }

    public ObjectAttribute {
        if (name == null || name.isBlank() || kind == null) {
            throw new IllegalArgumentException("Укажите имя и вид атрибута");
        }
        name = name.strip();
        boolean valid = switch (kind) {
            case INTEGER -> value instanceof Integer;
            case BOOLEAN -> value instanceof Boolean;
            case ENUM -> value instanceof String text && !text.isBlank();
        };
        if (!valid) {
            throw new IllegalArgumentException("Недопустимое значение атрибута «" + name + "»");
        }
    }

    public String key() {
        return ObjectCatalog.key(name);
    }
}

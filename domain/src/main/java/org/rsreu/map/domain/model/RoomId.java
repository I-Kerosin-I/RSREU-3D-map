package org.rsreu.map.domain.model;

/**
 * Уникальный идентификатор помещения (аудитории, коридора и т. д.).
 */
public record RoomId(String value) {

    public RoomId {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("RoomId value cannot be null or blank");
        }
    }
}

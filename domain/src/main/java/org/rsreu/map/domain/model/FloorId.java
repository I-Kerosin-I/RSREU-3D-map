package org.rsreu.map.domain.model;

/**
 * Уникальный идентификатор этажа внутри корпуса.
 */
public record FloorId(String value) {

    public FloorId {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("FloorId value cannot be null or blank");
        }
    }
}

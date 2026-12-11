package org.rsreu.map.domain.geometry;

/**
 * Представляет 3D-точку с координатами в метрах.
 * Ось Y направлена вверх.
 */
public record Point3(float x, float y, float z) {

    public Point3 {
        // Записи record уже неизменяемы; этот блок оставлен для возможной будущей проверки.
    }

    /**
     * Прибавляет другую точку к этой.
     */
    public Point3 add(Point3 other) {
        return new Point3(x + other.x, y + other.y, z + other.z);
    }

    /**
     * Вычитает другую точку из этой.
     */
    public Point3 subtract(Point3 other) {
        return new Point3(x - other.x, y - other.y, z - other.z);
    }

    /**
     * Вычисляет расстояние до другой точки.
     */
    public float distanceTo(Point3 other) {
        float dx = other.x - x;
        float dy = other.y - y;
        float dz = other.z - z;
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}

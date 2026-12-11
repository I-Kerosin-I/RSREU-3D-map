package org.rsreu.map.domain.geometry;

import java.util.Objects;

/**
 * Представляет ограничивающий параллелепипед, выровненный по осям в 3D-пространстве.
 */
public record Bounds3(Point3 min, Point3 max) {

    public Bounds3 {
        Objects.requireNonNull(min, "min point cannot be null");
        Objects.requireNonNull(max, "max point cannot be null");
    }

    /**
     * Возвращает центральную точку ограничивающего параллелепипеда.
     */
    public Point3 center() {
        return new Point3(
            (min.x() + max.x()) / 2f,
            (min.y() + max.y()) / 2f,
            (min.z() + max.z()) / 2f
        );
    }

    /**
     * Проверяет, содержит ли ограничивающий параллелепипед точку.
     */
    public boolean contains(Point3 p) {
        return p.x() >= min.x() && p.x() <= max.x()
            && p.y() >= min.y() && p.y() <= max.y()
            && p.z() >= min.z() && p.z() <= max.z();
    }

    /**
     * Проверяет пересечение с другим ограничивающим параллелепипедом.
     */
    public boolean intersects(Bounds3 other) {
        return min.x() <= other.max.x() && max.x() >= other.min.x()
            && min.y() <= other.max.y() && max.y() >= other.min.y()
            && min.z() <= other.max.z() && max.z() >= other.min.z();
    }

    /**
     * Возвращает ширину ограничивающего параллелепипеда (измерение X).
     */
    public float width() {
        return max.x() - min.x();
    }

    /**
     * Возвращает высоту ограничивающего параллелепипеда (измерение Y).
     */
    public float height() {
        return max.y() - min.y();
    }

    /**
     * Возвращает глубину ограничивающего параллелепипеда (измерение Z).
     */
    public float depth() {
        return max.z() - min.z();
    }
}

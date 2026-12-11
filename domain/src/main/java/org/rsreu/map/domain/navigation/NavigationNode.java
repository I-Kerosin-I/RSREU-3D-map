package org.rsreu.map.domain.navigation;

import org.rsreu.map.domain.geometry.Point3;
import org.rsreu.map.domain.model.FloorId;

/**
 * Точка навигационного графа.
 * Обычно находится в коридорах и переходах, не обязательно внутри аудиторий.
 */
public record NavigationNode(
    String id,
    FloorId floorId,
    Point3 position
) {

    public NavigationNode {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("NavigationNode id cannot be null or blank");
        }
        if (floorId == null) throw new IllegalArgumentException("NavigationNode floorId cannot be null");
        if (position == null) throw new IllegalArgumentException("NavigationNode position cannot be null");
    }
}

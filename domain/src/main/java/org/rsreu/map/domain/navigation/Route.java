package org.rsreu.map.domain.navigation;

import java.util.List;

/**
 * Результат поиска пути. Содержит упорядоченный список узлов и общее расстояние.
 */
public record Route(
    List<NavigationNode> nodes,
    float totalDistanceMeters
) {

    public Route {
        if (nodes == null) throw new IllegalArgumentException("Route nodes cannot be null");
    }

    /**
     * Возвращает число узлов в маршруте.
     */
    public int nodeCount() {
        return nodes.size();
    }

    /**
     * Проверяет, пуст ли маршрут.
     */
    public boolean isEmpty() {
        return nodes.isEmpty();
    }
}
package org.rsreu.map.domain.navigation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Навигационный граф с узлами и рёбрами для поиска пути.
 */
public record NavigationGraph(
    List<NavigationNode> nodes,
    List<NavigationEdge> edges
) {

    public NavigationGraph {
        if (nodes == null) throw new IllegalArgumentException("NavigationGraph nodes cannot be null");
        if (edges == null) throw new IllegalArgumentException("NavigationGraph edges cannot be null");
    }

    /**
     * Возвращает все узлы, смежные с указанным.
     */
    public List<NavigationNode> adjacent(NavigationNode node) {
        List<NavigationNode> result = new ArrayList<>();
        for (NavigationEdge edge : edges) {
            if (edge.from().equals(node)) {
                result.add(edge.to());
            } else if (edge.bidirectional() && edge.to().equals(node)) {
                result.add(edge.from());
            }
        }
        return result;
    }

    /**
     * Находит узел по его идентификатору.
     */
    public Optional<NavigationNode> findNodeById(String nodeId) {
        return nodes.stream()
            .filter(node -> node.id().equals(nodeId))
            .findFirst();
    }

    /**
     * Возвращает карту идентификаторов узлов в идентификаторы смежных узлов для быстрого поиска.
     */
    public Map<String, List<NavigationNode>> buildAdjacencyMap() {
        Map<String, List<NavigationNode>> map = new HashMap<>();
        for (NavigationNode node : nodes) {
            map.put(node.id(), new ArrayList<>());
        }
        for (NavigationEdge edge : edges) {
            map.get(edge.from().id()).add(edge.to());
            if (edge.bidirectional()) {
                map.get(edge.to().id()).add(edge.from());
            }
        }
        return map;
    }
}
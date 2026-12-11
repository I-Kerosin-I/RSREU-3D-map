package org.rsreu.map.application.usecase;

import org.rsreu.map.application.port.CampusRepository;
import org.rsreu.map.domain.campus.Campus;
import org.rsreu.map.domain.campus.Space;
import org.rsreu.map.domain.model.RoomId;
import org.rsreu.map.domain.navigation.NavigationEdge;
import org.rsreu.map.domain.navigation.NavigationGraph;
import org.rsreu.map.domain.navigation.NavigationNode;
import org.rsreu.map.domain.navigation.Route;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Сценарий поиска маршрута между двумя аудиториями.
 */
public class FindRouteUseCase {

    private final CampusRepository campusRepository;

    public FindRouteUseCase(CampusRepository campusRepository) {
        this.campusRepository = campusRepository;
    }

    /**
     * Находит маршрут между двумя аудиториями с помощью алгоритма A*.
     *
     * @param from идентификатор начальной аудитории
     * @param to   идентификатор конечной аудитории
     * @return маршрут, если он найден
     */
    public Optional<Route> execute(RoomId from, RoomId to) {
        if (from == null || to == null) {
            return Optional.empty();
        }

        Optional<Space> fromSpace = campusRepository.findSpace(from);
        Optional<Space> toSpace = campusRepository.findSpace(to);

        if (fromSpace.isEmpty() || toSpace.isEmpty()) {
            return Optional.empty();
        }

        Campus campus = campusRepository.getCampus();
        NavigationGraph graph = findGraphForBuilding(campus, fromSpace.get());

        if (graph == null || graph.nodes().isEmpty()) {
            return Optional.empty();
        }

        return findPath(graph, fromSpace.get(), toSpace.get());
    }

    private NavigationGraph findGraphForBuilding(Campus campus, Space space) {
        // Пока возвращаем навигационный граф первого корпуса.
        // В полной реализации здесь нужно находить корпус, содержащий помещение.
        if (campus.buildings().isEmpty()) {
            return null;
        }
        return null; // Навигационный граф пока не входит в Building — заглушка.
    }

    private Optional<Route> findPath(NavigationGraph graph, Space fromSpace, Space toSpace) {
        // Упрощённая реализация A*.
        // В полной реализации нужно:
        // 1. Найти или создать навигационные узлы для начального и конечного помещений.
        // 2. Выполнить поиск A* в навигационном графе.
        // 3. Вернуть полученный маршрут.

        // Пока возвращаем пустой результат: навигационный граф нужно связать с Building.
        return Optional.empty();
    }
}
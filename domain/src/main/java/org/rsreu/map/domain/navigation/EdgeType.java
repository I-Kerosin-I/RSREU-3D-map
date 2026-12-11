package org.rsreu.map.domain.navigation;

/**
 * Тип навигационного ребра, соединяющего два узла.
 */
public enum EdgeType {
    DOOR,        // через дверь
    CORRIDOR,    // движение по коридору
    STAIRS,      // лестница между этажами
    ELEVATOR     // лифт между этажами
}

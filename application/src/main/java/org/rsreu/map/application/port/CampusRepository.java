package org.rsreu.map.application.port;

import org.rsreu.map.domain.campus.Building;
import org.rsreu.map.domain.campus.Campus;
import org.rsreu.map.domain.campus.Floor;
import org.rsreu.map.domain.campus.Space;
import org.rsreu.map.domain.model.BuildingId;
import org.rsreu.map.domain.model.FloorId;
import org.rsreu.map.domain.model.RoomId;

import java.util.Optional;

/**
 * Интерфейс репозитория для доступа к данным кампуса.
 * Реализация находится в слое core.
 */
public interface CampusRepository {

    /**
     * Возвращает все данные кампуса.
     */
    Campus getCampus();

    /**
     * Находит помещение по имени узла модели glTF.
     */
    Optional<Space> findSpaceByNodeName(String modelNodeName);

    /**
     * Находит корпус по его идентификатору.
     */
    Optional<Building> findBuilding(BuildingId id);

    /**
     * Находит этаж по его идентификатору.
     */
    Optional<Floor> findFloor(FloorId id);

    /**
     * Находит помещение (аудиторию) по его идентификатору.
     */
    Optional<Space> findSpace(RoomId id);
}
package org.rsreu.map.application.usecase;

import org.rsreu.map.application.port.CampusRepository;
import org.rsreu.map.domain.campus.Space;
import org.rsreu.map.domain.model.RoomId;

import java.util.Optional;

/**
 * Сценарий выбора конкретной аудитории.
 */
public class SelectRoomUseCase {

    private final CampusRepository campusRepository;

    public SelectRoomUseCase(CampusRepository campusRepository) {
        this.campusRepository = campusRepository;
    }

    /**
     * Выбирает аудиторию по её идентификатору.
     *
     * @param roomId идентификатор выбираемой аудитории
     * @return выбранное помещение, если оно найдено
     */
    public Optional<Space> execute(RoomId roomId) {
        if (roomId == null) {
            return Optional.empty();
        }
        return campusRepository.findSpace(roomId);
    }
}
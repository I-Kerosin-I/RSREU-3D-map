package org.rsreu.map.schedule;

import static java.util.stream.Collectors.toUnmodifiableList;

import org.rsreu.map.domain.campus.Campus;
import org.rsreu.map.domain.campus.Space;

import java.util.List;
import java.util.Optional;

/** Связывает ссылки на аудитории сайта с метаданными манифеста, не смешивая разные корпуса. */
public final class ScheduleRoomResolver {
    public Optional<Space> find(Campus campus, ScheduleRoom room) {
        if (!"C".equals(room.building()) || room.number().isBlank()) return Optional.empty();
        List<Space> spaces = campus.buildings().stream().filter(building -> building.id().value().equals("main"))
            .flatMap(building -> building.floors().stream()).flatMap(floor -> floor.spaces().stream()).collect(toUnmodifiableList());
        String number = RsreuScheduleService.normalize(room.number());
        // Постоянные идентификаторы работают и после смены отображаемого названия аудитории в редакторе.
        List<Space> byId = spaces.stream().filter(space -> RsreuScheduleService.normalize(space.id().value())
            .equals("main_room_" + number)).collect(toUnmodifiableList());
        if (byId.size() == 1) return Optional.of(byId.get(0));
        List<Space> byName = spaces.stream().filter(space -> RsreuScheduleService.normalize(space.displayName()
            .replaceFirst("(?iu)^(?:а\\.|ауд\\.|аудитория)\\s*", "")).equals(number)).collect(toUnmodifiableList());
        return byName.size() == 1 ? Optional.of(byName.get(0)) : Optional.empty();
    }
}

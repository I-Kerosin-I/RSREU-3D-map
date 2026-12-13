package org.rsreu.map.application.usecase;

import static java.util.stream.Collectors.toUnmodifiableList;

import org.rsreu.map.application.port.CampusRepository;
import org.rsreu.map.domain.campus.Campus;
import org.rsreu.map.domain.campus.ObjectCatalog;
import org.rsreu.map.domain.campus.Space;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Сценарий поиска аудиторий и помещений по запросу или категории.
 */
public class FindRoomsUseCase {

    private final CampusRepository campusRepository;

    public FindRoomsUseCase(CampusRepository campusRepository) {
        this.campusRepository = campusRepository;
    }

    /**
     * Ищет помещения по отображаемому названию и необязательному описанию без учёта регистра.
     *
     * @param query строка поискового запроса
     * @return список подходящих помещений, упорядоченный по отображаемому названию
     */
    public List<Space> findByQuery(String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }

        Campus campus = campusRepository.getCampus();
        String lowerQuery = query.toLowerCase(Locale.ROOT).trim();

        return campus.getAllSpaces().stream()
            .filter(space -> matchesQuery(space, lowerQuery))
            .sorted(Comparator.comparing(Space::displayName))
            .collect(toUnmodifiableList());
    }

    /**
     * Возвращает объекты типа, при необходимости ограничивая выборку значением атрибута группировки.
     *
     * @param typeId идентификатор типа
     * @param group значение группы (регистр и лишние пробелы не учитываются) или {@code null} для всего типа
     */
    public List<Space> findByType(String typeId, String group) {
        if (typeId == null) {
            return List.of();
        }

        Campus campus = campusRepository.getCampus();
        return campus.getAllSpaces().stream()
            .filter(space -> space.objectType() != null && space.objectType().id().equals(typeId))
            .filter(space -> group == null || (space.objectGroup() != null
                && ObjectCatalog.key(group).equals(ObjectCatalog.key(space.objectGroup()))))
            .sorted(Comparator.comparing(Space::displayName))
            .collect(toUnmodifiableList());
    }

    private boolean matchesQuery(Space space, String lowerQuery) {
        if (space.displayName().toLowerCase(Locale.ROOT).contains(lowerQuery)) {
            return true;
        }
        String description = space.description();
        return description != null && description.toLowerCase(Locale.ROOT).contains(lowerQuery);
    }
}

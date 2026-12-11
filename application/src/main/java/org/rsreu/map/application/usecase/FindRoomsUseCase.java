package org.rsreu.map.application.usecase;

import org.rsreu.map.application.port.CampusRepository;
import org.rsreu.map.domain.campus.Campus;
import org.rsreu.map.domain.campus.Space;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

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
        String lowerQuery = query.toLowerCase().trim();

        return campus.getAllSpaces().stream()
            .filter(space -> matchesQuery(space, lowerQuery))
            .sorted(Comparator.comparing(Space::displayName))
            .toList();
    }

    /**
     * Возвращает все помещения категории, при необходимости ограничивая выборку
     * одной подкатегорией, в порядке отображаемых названий.
     *
     * @param category    идентификатор категории из классификатора манифеста
     * @param subcategory идентификатор подкатегории или {@code null} для всей категории
     */
    public List<Space> findByCategory(String category, String subcategory) {
        if (category == null) {
            return List.of();
        }

        Campus campus = campusRepository.getCampus();
        return campus.getAllSpaces().stream()
            .filter(space -> Objects.equals(space.category(), category))
            .filter(space -> subcategory == null || Objects.equals(space.subcategory(), subcategory))
            .sorted(Comparator.comparing(Space::displayName))
            .toList();
    }

    private boolean matchesQuery(Space space, String lowerQuery) {
        if (space.displayName().toLowerCase().contains(lowerQuery)) {
            return true;
        }
        String description = space.description();
        return description != null && description.toLowerCase().contains(lowerQuery);
    }
}

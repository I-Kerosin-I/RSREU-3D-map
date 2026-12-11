package org.rsreu.map.domain.campus;

import java.util.List;

/**
 * Отображаемая категория объектов карты, например «Кафедры», «WC», «Столовые».
 * Подкатегории необязательны. Только метаданные, задаваемые манифестом.
 */
public record CategoryDef(String id, String name, List<SubcategoryDef> subcategories) {

    public CategoryDef {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("CategoryDef id cannot be null or blank");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("CategoryDef name cannot be null or blank");
        }
        subcategories = subcategories == null ? List.of() : List.copyOf(subcategories);
    }
}

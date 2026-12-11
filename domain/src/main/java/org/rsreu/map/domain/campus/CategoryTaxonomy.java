package org.rsreu.map.domain.campus;

import java.util.List;
import java.util.Optional;

/**
 * Дерево категорий панели объектов: категории, их подкатегории и отображаемые
 * названия. Загружается из манифеста, поэтому добавление категории
 * требует изменения данных, а не кода.
 */
public record CategoryTaxonomy(List<CategoryDef> categories) {

    public static final CategoryTaxonomy EMPTY = new CategoryTaxonomy(List.of());

    public CategoryTaxonomy {
        categories = categories == null ? List.of() : List.copyOf(categories);
    }

    /** Находит определение категории по её постоянному идентификатору. */
    public Optional<CategoryDef> find(String categoryId) {
        return categories.stream()
            .filter(category -> category.id().equals(categoryId))
            .findFirst();
    }
}

package org.rsreu.map.domain.campus;

/**
 * Отображаемая подкатегория объектов карты, например отдельная кафедра
 * в «Кафедры» или М/Ж в «WC». Только метаданные, задаваемые манифестом.
 */
public record SubcategoryDef(String id, String name) {

    public SubcategoryDef {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("SubcategoryDef id cannot be null or blank");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("SubcategoryDef name cannot be null or blank");
        }
    }
}

package org.rsreu.map.domain.campus;

import org.rsreu.map.domain.model.FloorId;
import org.rsreu.map.domain.model.RoomId;

import java.util.List;

/**
 * Представляет любое пространство для навигации: аудиторию, коридор, лестничную клетку, лифтовой холл и т. д.
 * <p>
 * Все назначенные атрибуты хранятся в objectAttributes. У незарегистрированного
 * черновика тип может отсутствовать; при сохранении его нужно выбрать.
 * <p>
 * Флаг {@code edited} отмечает аудитории, зарегистрированные через редактор:
 * дерево объектов показывает только их, а массово импортированные аудитории
 * остаются доступными через поиск и подсказки, не загромождая дерево.
 */
public record Space(
    RoomId id,
    String displayName,
    FloorId floorId,
    String modelNodeName,
    String description,
    boolean edited,
    ObjectType objectType,
    List<ObjectAttribute> objectAttributes
) {

    public Space {
        if (id == null) throw new IllegalArgumentException("Space id cannot be null");
        if (displayName == null || displayName.isBlank()) {
            throw new IllegalArgumentException("Space displayName cannot be null or blank");
        }
        if (floorId == null) throw new IllegalArgumentException("Space floorId cannot be null");
        if (modelNodeName == null || modelNodeName.isBlank()) {
            throw new IllegalArgumentException("Space modelNodeName cannot be null or blank");
        }
        if (edited && objectType == null) throw new IllegalArgumentException("Edited space must have an objectType");
        objectAttributes = List.copyOf(objectAttributes);
    }

    /** Обновляет поля редактора, не меняя идентификатор и геометрию помещения. */
    public Space withObjectDetails(String name, String description, ObjectType type,
                                   List<ObjectAttribute> values) {
        return new Space(id, name, floorId, modelNodeName, description, edited, type, values);
    }

    /** Значение выбранного для типа атрибута; объекты без него остаются непосредственно под типом. */
    public String objectGroup() {
        if (objectType == null || objectType.groupBy() == null) return null;
        String key = ObjectCatalog.key(objectType.groupBy());
        return objectAttributes.stream()
            .filter(attribute -> attribute.key().equals(key))
            .map(ObjectAttribute::displayValue).findFirst().orElse(null);
    }
}

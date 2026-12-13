package org.rsreu.map.domain.campus;

import static java.util.stream.Collectors.toUnmodifiableList;

import org.rsreu.map.domain.model.BuildingId;
import org.rsreu.map.domain.model.RoomId;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Корневой агрегат, содержащий все корпуса.
 */
public record Campus(List<Building> buildings) {

    public Campus {
        if (buildings == null) throw new IllegalArgumentException("Campus buildings cannot be null");
    }

    /**
     * Находит корпус по его идентификатору.
     */
    public Optional<Building> findBuilding(BuildingId buildingId) {
        return buildings.stream()
            .filter(building -> building.id().equals(buildingId))
            .findFirst();
    }

    /**
     * Находит все помещения во всех корпусах.
     */
    public List<Space> getAllSpaces() {
        return buildings.stream()
            .flatMap(building -> building.floors().stream())
            .flatMap(floor -> floor.spaces().stream())
            .collect(toUnmodifiableList());
    }

    /** Проверяет уникальность помещений и согласованность типов и атрибутов во всём кампусе. */
    public void validate() {
        Set<RoomId> ids = new HashSet<>();
        Set<String> nodes = new HashSet<>();
        for (Building building : buildings) {
            for (Floor floor : building.floors()) {
                for (Space space : floor.spaces()) {
                    if (!space.floorId().equals(floor.id())) {
                        throw new IllegalArgumentException("Object floor does not match its containing floor");
                    }
                    if (!ids.add(space.id()) || !nodes.add(space.modelNodeName())) {
                        throw new IllegalArgumentException("Duplicate object ID or hitbox: " + space.id().value());
                    }
                    Set<String> keys = new HashSet<>();
                    for (ObjectAttribute attribute : space.objectAttributes()) {
                        if (!keys.add(attribute.key())) {
                            throw new IllegalArgumentException("Duplicate attribute: " + attribute.name());
                        }
                    }
                }
            }
        }
        Set<String> names = new HashSet<>();
        for (ObjectType type : ObjectCatalog.from(this).types()) {
            if (!names.add(ObjectCatalog.key(type.name()))) {
                throw new IllegalArgumentException("Duplicate object type name: " + type.name());
            }
        }
    }

    /**
     * Возвращает кампус с заменёнными или добавленными помещениями, сохраняя их идентичность и этаж.
     * Настройка изменённого типа распространяется на все его объекты. Исходный кампус не меняется.
     */
    public Campus withUpdatedSpaces(List<Space> changes) {
        Map<RoomId, Space> originals = new HashMap<>();
        Map<String, Space> byNode = new HashMap<>();
        for (Space space : getAllSpaces()) {
            originals.put(space.id(), space);
            byNode.put(space.modelNodeName(), space);
        }
        Map<RoomId, Space> updates = new LinkedHashMap<>();
        Map<String, ObjectType> changedTypes = new HashMap<>();
        for (Space space : changes) {
            ObjectType type = space.objectType();
            if (type == null) throw new IllegalArgumentException("Object type must be specified");
            if (updates.putIfAbsent(space.id(), space) != null) {
                throw new IllegalArgumentException("Duplicate object in the update batch");
            }
            ObjectType previous = changedTypes.putIfAbsent(type.id(), type);
            if (previous != null && !previous.equals(type)) {
                throw new IllegalArgumentException("Conflicting object type definitions in the update batch: " + type.name());
            }
            Space original = originals.get(space.id());
            Space sameNode = byNode.get(space.modelNodeName());
            if ((original != null && (!original.floorId().equals(space.floorId())
                    || !original.modelNodeName().equals(space.modelNodeName())))
                    || (sameNode != null && !sameNode.id().equals(space.id()))) {
                throw new IllegalArgumentException("Object ID or hitbox is already used by another object");
            }
            if (original == null && buildings.stream().flatMap(building -> building.floors().stream())
                    .filter(floor -> floor.id().equals(space.floorId())).count() != 1) {
                throw new IllegalArgumentException("Could not determine the object floor: " + space.floorId().value());
            }
        }
        List<Building> nextBuildings = new ArrayList<>();
        for (Building building : buildings) {
            List<Floor> nextFloors = new ArrayList<>();
            for (Floor floor : building.floors()) {
                List<Space> spaces = new ArrayList<>();
                for (Space original : floor.spaces()) {
                    spaces.add(updates.getOrDefault(original.id(), original));
                }
                updates.values().stream().filter(space -> !originals.containsKey(space.id())
                    && space.floorId().equals(floor.id())).forEach(spaces::add);
                List<Space> normalized = spaces.stream().map(space -> {
                    ObjectType type = space.objectType();
                    ObjectType updated = type == null ? null : changedTypes.getOrDefault(type.id(), type);
                    return space.withObjectDetails(space.displayName(), space.description(), updated, space.objectAttributes());
                }).collect(toUnmodifiableList());
                nextFloors.add(new Floor(floor.id(), floor.buildingId(), floor.level(), floor.heightMeters(), normalized));
            }
            nextBuildings.add(new Building(building.id(), building.name(), List.copyOf(nextFloors)));
        }
        Campus next = new Campus(List.copyOf(nextBuildings));
        next.validate();
        return next;
    }
}

package org.rsreu.map.schedule;

import java.util.Locale;

/** A site classroom reference. The building is part of its identity. */
public record ScheduleRoom(String number, String building) {
    public ScheduleRoom {
        number = number == null ? "" : number.strip();
        building = building == null ? "" : building.strip().toUpperCase(Locale.ROOT);
    }

    public String label() { return (number + " " + building).strip(); }

    public String buildingName() {
        return switch (building) {
            case "C" -> "Главный корпус";
            case "L" -> "Лабораторный корпус";
            case "B" -> "Бизнес-инкубатор";
            case "F" -> "Первый корпус";
            default -> building.isBlank() ? "Корпус не указан" : "Корпус " + building;
        };
    }
}

package org.rsreu.map.schedule;

/**
 * One lesson of a classroom or group schedule: a time slot on a specific day with the
 * class type (Упр./Лек./Лаб.), the subject and the remaining details
 * (groups, lecturer).
 */
public record ScheduleLesson(
    String date,
    String weekday,
    String time,
    String type,
    String subject,
    String details,
    java.util.List<ScheduleRoom> rooms
) {
    public ScheduleLesson(String date, String weekday, String time, String type, String subject, String details) {
        this(date, weekday, time, type, subject, details, java.util.List.of());
    }

    public ScheduleLesson {
        rooms = rooms == null ? java.util.List.of() : java.util.List.copyOf(rooms);
    }
}

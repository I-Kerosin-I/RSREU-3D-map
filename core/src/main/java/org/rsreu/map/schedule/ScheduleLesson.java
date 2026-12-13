package org.rsreu.map.schedule;

/**
 * Одно занятие расписания аудитории или группы: интервал времени в конкретный день
 * с видом занятия (Упр./Лек./Лаб.), дисциплиной и остальными сведениями
 * (группы, преподаватель).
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

    /** Сайт иногда включает дату и в название дня недели. */
    public String dayTitle() {
        String day = weekday == null ? "" : weekday.trim();
        if (date == null || date.isBlank()) return day;
        day = day.replace(date.trim(), " ").trim();
        return day.isEmpty() ? date.trim() : day + " · " + date.trim();
    }
}

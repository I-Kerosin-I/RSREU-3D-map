package org.rsreu.map.schedule;

import java.util.List;

/**
 * Результат загрузки расписания: занятия аудитории на текущую неделю
 * или описание ошибки (сбой сети, аудитория не найдена на сайте)
 * вместе с URL для открытия в браузере.
 */
public record ScheduleResult(
    List<ScheduleLesson> lessons,
    String error,
    String url
) {

    public static ScheduleResult ok(List<ScheduleLesson> lessons, String url) {
        return new ScheduleResult(List.copyOf(lessons), null, url);
    }

    public static ScheduleResult fail(String error, String url) {
        return new ScheduleResult(List.of(), error, url);
    }

    public boolean isSuccess() {
        return error == null;
    }
}

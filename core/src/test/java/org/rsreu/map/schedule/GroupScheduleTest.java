package org.rsreu.map.schedule;

import org.rsreu.map.domain.campus.*;
import org.rsreu.map.domain.model.*;

import java.util.List;
import java.util.Map;

/** Разбор страницы группы и сопоставление с манифестом кампуса с учётом корпуса. */
public final class GroupScheduleTest {
    public static void main(String[] args) throws Exception {
        var service = new RsreuScheduleService();
        String header = "<tr><th>Время</th><th><span>7 декабря</span>Понедельник</th><th><span>8 декабря</span>Вторник</th></tr>";
        String monday = lesson("Лаб.", "Программирование, п.г.&nbsp;1", "210&nbsp;C", "210&nbsp;L")
            + lesson("Лаб.", "Программирование, п.г.&nbsp;2", "211&nbsp;C");
        String tuesday = lesson("Упр.", "Математика", "103&nbsp;B");
        String html = "<table>" + header + "<tr><td><div>08:10</div><div>09:45</div></td><td>" + monday
            + "</td><td>" + tuesday + "</td></tr><tr><td><div>09:55</div><div>11:30</div></td><td>"
            + lesson("Лек.", "Физика", "324&nbsp;C") + "</td><td></td></tr></table>";
        List<ScheduleLesson> parsed = service.parseWeekTable(html);
        check(parsed.size() == 4, "subgroup lessons are retained separately");
        check(parsed.get(0).weekday().endsWith("Понедельник") && parsed.get(0).date().equals("7 декабря"),
            "first lesson maps to Monday, not the time header");
        check(parsed.get(2).weekday().endsWith("Понедельник") && parsed.get(3).weekday().endsWith("Вторник"),
            "days retain timetable order before sorting by time");
        check(parsed.get(0).time().equals("08:10–09:45") && parsed.get(0).type().equals("Лаб."), "time and badge parsed");
        check(parsed.get(0).subject().equals("Программирование, п.г. 1") && !parsed.get(0).subject().contains("Лаб."),
            "badge is not duplicated into the subject");
        check(parsed.get(0).details().equals("доц. Иванов И.И."), "teacher separated from subject and classroom");
        check(parsed.get(0).rooms().equals(List.of(new ScheduleRoom("210", "C"), new ScheduleRoom("210", "L"))),
            "several classroom references retain their building identity");
        check(parsed.get(3).rooms().equals(List.of(new ScheduleRoom("103", "B"))), "business-incubator reference parsed");

        Space a = room("main_room_210", "Переименованная аудитория");
        Space suffix = room("main_room_113b", "а.113b");
        Campus campus = campus(a, suffix, room("special324", "а.324"));
        var resolver = new ScheduleRoomResolver();
        check(resolver.find(campus, new ScheduleRoom("210", "C")).orElseThrow().equals(a), "stable ID survives room rename");
        check(resolver.find(campus, new ScheduleRoom("113б", "C")).orElseThrow().equals(suffix), "Cyrillic room suffix matches manifest ID");
        check(resolver.find(campus, new ScheduleRoom("324", "C")).isPresent(), "unique display-number fallback works");
        for (String building : List.of("L", "B", "F", "")) {
            check(resolver.find(campus, new ScheduleRoom("210", building)).isEmpty(), "foreign or unspecified building cannot select main room");
        }
        check(resolver.find(campus, new ScheduleRoom("21", "C")).isEmpty(), "room prefixes do not match");
        check(resolver.find(campus, new ScheduleRoom("999", "C")).isEmpty(), "unknown main-campus room stays unavailable");
        check(resolver.find(campus(room("alias1", "а.201"), room("alias2", "а.201")), new ScheduleRoom("201", "C")).isEmpty(),
            "ambiguous room labels are not guessed");
        if (args.length > 0 && args[0].equals("--live")) {
            ScheduleResult live = service.fetchGroup("645");
            check(live.isSuccess() && live.url().contains("group=") && live.lessons().size() > 5, "real group resolved by numeric site ID");
            check(live.lessons().stream().anyMatch(lesson -> !lesson.rooms().isEmpty()), "real page supplies classroom references");
            check(live.lessons().stream().noneMatch(lesson -> lesson.weekday().equals("Время")), "real page days are aligned");
            System.out.println("GroupScheduleTest: live group 645, " + live.lessons().size() + " lessons, " + live.url());
        }
        System.out.println("GroupScheduleTest: all checks passed");
    }

    private static String lesson(String type, String subject, String... rooms) {
        StringBuilder html = new StringBuilder("<div class=\"schedule-cell-subgroup-item\"><span class=\"schedule-lesson-type-badge\"><i></i>")
            .append(type).append("</span>").append(subject).append(",<br><a href=\"/schedule-frame/lecturer?lecturer=1\">доц. Иванов И.И.</a>");
        for (String room : rooms) html.append(", ауд. <a href=\"/schedule-frame/classroom?classroom=249&amp;date=2026-12-07\">").append(room).append("</a>");
        return html.append("</div>").toString();
    }

    private static Space room(String id, String label) {
        return new Space(new RoomId(id), label, new FloorId("2"), SpaceType.ROOM, id + "_hitbox", null,
            null, null, null, List.of(), Map.of(), true);
    }

    private static Campus campus(Space... rooms) {
        BuildingId id = new BuildingId("main");
        return new Campus(List.of(new Building(id, "Главный", List.of(new Floor(new FloorId("2"), id, 2, 0, List.of(rooms))))));
    }

    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}

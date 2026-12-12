package org.rsreu.map.schedule;

import java.util.List;

/** Идентификаторы справочника, поведение поиска и разбор расписания преподавателя. */
public final class LecturerScheduleTest {
    public static void main(String[] args) throws Exception {
        var source = new RsreuScheduleService();
        String page = """
            <div :options="[{&quot;value&quot;:22,&quot;label&quot;:&quot;ЭВМ&quot;}]" name="subFaculty"></div>
            <div :options="[{&quot;value&quot;:0,&quot;label&quot;:&quot;-- Не выбран --&quot;},{&quot;value&quot;:1294,&quot;label&quot;:&quot;Ефимов Алексей Игоревич&quot;}]" id="field-lecturer" name="lecturer"></div>
            """;
        List<ScheduleOption> options = source.readOptions(page, "lecturer");
        check(options.get(1).id() == 1294 && options.get(1).label().startsWith("Ефимов"), "lecturer field is not confused with preceding department directory");
        check(options.get(1).matches("ЕФИ") && options.get(1).matches("алекс иг"), "search supports case-insensitive partial words");
        check(!options.get(1).matches("Петров"), "unrelated names are filtered out");
        check(new ScheduleOption(1, "544М").matches("544m"), "group suffix accepts Latin and Cyrillic letters");
        check(new ScheduleOption(1, "Семёнов Пётр").matches("семенов петр"), "search treats Russian letters U+0435 and U+0451 consistently");
        String html = """
            <table><tr><th>Время</th><th><span>9 декабря</span>Среда</th></tr>
            <tr><td><div>08:10</div><div>09:45</div></td><td><div>
            <span class="schedule-lesson-type-badge">Лек.</span>Физика,<br>
            гр. <a href="/schedule-frame/group?group=5">645</a>, ауд.
            <a href="/schedule-frame/classroom?classroom=167">403&nbsp;C</a>
            </div></td></tr></table>
            """;
        ScheduleLesson lesson = source.parseWeekTable(html).get(0);
        check(lesson.subject().equals("Физика") && lesson.details().equals("гр. 645"), "lecturer lesson keeps subject and student groups separate");
        check(lesson.rooms().equals(List.of(new ScheduleRoom("403", "C"))), "lecturer lesson retains navigable classroom reference");
        if (args.length > 0 && args[0].equals("--live")) {
            var lecturers = source.directory(ScheduleDirectory.LECTURER);
            check(lecturers.size() > 100 && lecturers.stream().allMatch(option -> option.id() > 0), "live lecturer directory loaded without placeholders");
            ScheduleOption lecturer = lecturers.stream().filter(option -> option.hasLabel("Ефимов Алексей Игоревич")).findFirst().orElseThrow();
            ScheduleResult result = source.fetchSelection(ScheduleDirectory.LECTURER, lecturer);
            check(result.isSuccess() && result.url().contains("lecturer=" + lecturer.id()) && !result.lessons().isEmpty(),
                "real lecturer schedule is requested by selected ID");
            check(result.lessons().stream().anyMatch(item -> !item.rooms().isEmpty()), "real lecturer lessons supply classrooms");
            System.out.println("LecturerScheduleTest: " + lecturers.size() + " lecturers, " + result.lessons().size() + " lessons, " + result.url());
        }
        System.out.println("LecturerScheduleTest: all checks passed");
    }

    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}

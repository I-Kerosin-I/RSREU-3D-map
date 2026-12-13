package org.rsreu.map.schedule;

import static java.util.stream.Collectors.toUnmodifiableList;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/**
 * Загружает расписания аудиторий, групп и преподавателей и их справочники с rasp.rsreu.ru.
 * <p>
 * Сайт формирует недельную сетку на сервере по адресу
 * {@code /schedule-frame/classroom?building=X&classroom=<value>}, где аудитория
 * задаётся числовым {@code value} элемента списка автодополнения, встроенного
 * в страницу корпуса. Номер аудитории сопоставляется с подписями элементов;
 * передача самого номера ищет по префиксу и может незаметно вернуть другую
 * аудиторию ("210" также совпадает с "210 L" в другом корпусе), поэтому
 * только числовое значение однозначно задаёт аудиторию.
 * <p>
 * Загрузка выполняется в фоновом потоке-демоне; результаты передаются в поток
 * отрисовки libGDX через {@link Gdx#app postRunnable}.
 */
public final class RsreuScheduleService implements ScheduleSource {

    private static final String BASE_URL = "https://rasp.rsreu.ru/schedule-frame/classroom";
    private static final String GROUP_URL = "https://rasp.rsreu.ru/schedule-frame/group";
    private static final String LECTURER_URL = "https://rasp.rsreu.ru/schedule-frame/lecturer";
    private static final int TIMEOUT_MS = 10000;
    /** Буквенное обозначение главного корпуса на rasp.rsreu.ru. */
    public static final String MAIN_BUILDING = "C";

    private volatile List<ScheduleOption> groupOptions;
    private volatile List<ScheduleOption> lecturerOptions;

    public String groupBrowserUrl() { return GROUP_URL; }

    public String lecturerBrowserUrl() { return LECTURER_URL; }

    public void fetchDirectoryAsync(ScheduleDirectory directory, Consumer<ScheduleDirectoryResult> callback) {
        Thread thread = new Thread(() -> {
            ScheduleDirectoryResult result;
            try { result = ScheduleDirectoryResult.ok(directory(directory)); }
            catch (Exception e) { result = ScheduleDirectoryResult.fail("Не удалось загрузить список: " + e.getMessage()); }
            ScheduleDirectoryResult delivered = result;
            Gdx.app.postRunnable(() -> callback.accept(delivered));
        }, "rsreu-schedule-directory");
        thread.setDaemon(true);
        thread.start();
    }

    public void fetchSelectionAsync(ScheduleDirectory directory, ScheduleOption option, Consumer<ScheduleResult> callback) {
        Thread thread = new Thread(() -> {
            ScheduleResult result;
            try { result = fetchSelection(directory, option); }
            catch (Exception e) { result = ScheduleResult.fail("Ошибка сети: " + e.getMessage(), directoryUrl(directory)); }
            ScheduleResult delivered = result;
            Gdx.app.postRunnable(() -> callback.accept(delivered));
        }, "rsreu-selected-schedule-fetch");
        thread.setDaemon(true);
        thread.start();
    }

    List<ScheduleOption> directory(ScheduleDirectory directory) throws IOException {
        List<ScheduleOption> options = directory == ScheduleDirectory.GROUP ? groupOptions : lecturerOptions;
        if (options == null) {
            options = readOptions(get(directoryUrl(directory)), directory == ScheduleDirectory.GROUP ? "group" : "lecturer")
                .stream().filter(option -> option.id() > 0).collect(toUnmodifiableList());
            if (directory == ScheduleDirectory.GROUP) groupOptions = options;
            else lecturerOptions = options;
        }
        return options;
    }

    ScheduleResult fetchSelection(ScheduleDirectory directory, ScheduleOption option) throws IOException {
        String base = directoryUrl(directory);
        if (option == null || directory(directory).stream().noneMatch(entry -> entry.id() == option.id())) {
            return ScheduleResult.fail("Выберите значение из списка", base);
        }
        String url = base + (directory == ScheduleDirectory.GROUP ? "?group=" : "?lecturer=") + option.id();
        return ScheduleResult.ok(parseWeekTable(get(url)), url);
    }

    private static String directoryUrl(ScheduleDirectory directory) {
        return directory == ScheduleDirectory.GROUP ? GROUP_URL : LECTURER_URL;
    }

    public void fetchGroupAsync(String groupNumber, Consumer<ScheduleResult> callback) {
        Thread thread = new Thread(() -> {
            ScheduleResult result;
            try { result = fetchGroup(groupNumber); }
            catch (Exception e) { result = ScheduleResult.fail("Ошибка сети: " + e.getMessage(), GROUP_URL); }
            ScheduleResult delivered = result;
            Gdx.app.postRunnable(() -> callback.accept(delivered));
        }, "rsreu-group-schedule-fetch");
        thread.setDaemon(true);
        thread.start();
    }

    ScheduleResult fetchGroup(String groupNumber) throws IOException {
        String target = normalize(groupNumber == null ? "" : groupNumber);
        if (target.isBlank()) return ScheduleResult.fail("Введите номер группы", GROUP_URL);
        List<ScheduleOption> options = directory(ScheduleDirectory.GROUP);
        ScheduleOption option = options.stream().filter(item -> item.id() > 0 && normalize(item.label()).equals(target))
            .findFirst().orElse(null);
        if (option == null) return ScheduleResult.fail("Группа «" + groupNumber + "» не найдена на rasp.rsreu.ru", GROUP_URL);
        String url = GROUP_URL + "?group=" + option.id();
        return ScheduleResult.ok(parseWeekTable(get(url)), url);
    }

    /**
     * Запускает асинхронную загрузку расписания аудитории и передаёт
     * результат в потоке отрисовки.
     *
     * @param building   буква корпуса на сайте ("C" для главного корпуса)
     * @param roomNumber номер аудитории на сайте ("210", "304a")
     * @param callback   получатель результата, вызываемый в потоке отрисовки
     */
    public void fetchAsync(String building, String roomNumber, Consumer<ScheduleResult> callback) {
        Thread thread = new Thread(() -> {
            ScheduleResult result;
            try {
                result = fetch(building, roomNumber);
            } catch (Exception e) {
                result = ScheduleResult.fail("Ошибка сети: " + e.getMessage(), browserUrl(building));
            }
            ScheduleResult delivered = result;
            Gdx.app.postRunnable(() -> callback.accept(delivered));
        }, "rsreu-schedule-fetch");
        thread.setDaemon(true);
        thread.start();
    }

    /** URL для открытия в системном браузере и ручного выбора аудитории. */
    public String browserUrl(String building) {
        return BASE_URL + "?building=" + building;
    }

    private ScheduleResult fetch(String building, String roomNumber) throws IOException {
        List<ScheduleOption> options = fetchScheduleOptions(building);
        ScheduleOption option = resolveOption(options, roomNumber, building);
        if (option == null) {
            return ScheduleResult.fail("Аудитория «" + roomNumber + "» не найдена на rasp.rsreu.ru",
                browserUrl(building));
        }

        String url = BASE_URL + "?building=" + building + "&classroom=" + option.id();
        String html = get(url);
        List<ScheduleLesson> lessons = parseWeekTable(html);
        if (lessons.isEmpty()) {
            return ScheduleResult.fail("Занятия в расписании не найдены", url);
        }
        return ScheduleResult.ok(lessons, url);
    }

    private List<ScheduleOption> fetchScheduleOptions(String building) throws IOException {
        String html = get(BASE_URL + "?building=" + building);
        return readOptions(html, "classroom");
    }

    List<ScheduleOption> readOptions(String html, String field) throws IOException {
        JsonValue options = extractOptionsJson(html, field);
        if (options == null) {
            throw new IOException("Schedule page structure has changed");
        }
        List<ScheduleOption> result = new ArrayList<>();
        for (JsonValue option = options.child(); option != null; option = option.next()) {
            result.add(new ScheduleOption(option.getInt("value", 0), option.getString("label", "")));
        }
        return List.copyOf(result);
    }

    /** Выбирает именованный список автодополнения: на страницах преподавателей сначала идут кафедры. */
    private JsonValue extractOptionsJson(String html, String field) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern
            .compile("<[^>]*:options=\"([^\"]*)\"[^>]*>").matcher(html);
        String encoded = null;
        while (matcher.find()) {
            if (matcher.group().contains("name=\"" + field + "\"")) {
                encoded = matcher.group(1);
                break;
            }
        }
        if (encoded == null) return null;
        String json = encoded.replace("&quot;", "\"").replace("&amp;", "&");
        try {
            return new JsonReader().parse(json);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Сопоставляет номер аудитории с подписями на сайте для указанного корпуса:
     * обе строки приводятся к нижнему регистру, очищаются от пробелов, а похожие
     * кириллические буквы заменяются латинскими. Конечная буква корпуса ("210 C")
     * и окружающие её пробелы исключаются из сопоставления.
     */
    private ScheduleOption resolveOption(List<ScheduleOption> options, String roomNumber,
                                          String building) {
        String target = normalize(roomNumber);
        if (target.isEmpty()) {
            return null;
        }
        String buildingSuffix = " " + building;
        for (ScheduleOption option : options) {
            String label = option.label();
            if (!label.endsWith(buildingSuffix)) {
                continue;
            }
            String room = label.substring(0, label.length() - buildingSuffix.length());
            if (normalize(room).equals(target)) {
                return option;
            }
        }
        return null;
    }

    static String normalize(String value) {
        StringBuilder result = new StringBuilder();
        for (char c : value.toLowerCase(java.util.Locale.ROOT).toCharArray()) {
            if (Character.isWhitespace(c)) {
                continue;
            }
            result.append(transliterate(c));
        }
        return result.toString();
    }

    private static char transliterate(char c) {
        return switch (c) {
            case 'а' -> 'a';
            case 'б' -> 'b';
            case 'в' -> 'v';
            case 'г' -> 'g';
            case 'д' -> 'd';
            case 'е', 'ё' -> 'e';
            case 'ж' -> 'z';
            case 'з' -> 'z';
            case 'и' -> 'i';
            case 'й' -> 'y';
            case 'к' -> 'k';
            case 'л' -> 'l';
            case 'м' -> 'm';
            case 'н' -> 'n';
            case 'о' -> 'o';
            case 'п' -> 'p';
            case 'р' -> 'p';
            case 'с' -> 'c';
            case 'т' -> 't';
            case 'у' -> 'y';
            case 'ф' -> 'f';
            case 'х' -> 'h';
            case 'ц' -> 'c';
            case 'ч' -> 'c';
            case 'ш' -> 's';
            case 'щ' -> 's';
            case 'ы' -> 'i';
            case 'ь' -> 'i';
            case 'э' -> 'e';
            case 'ю' -> 'u';
            case 'я' -> 'a';
            default -> c;
        };
    }

    /**
     * Разбирает недельную сетку: первая строка таблицы содержит дни,
     * остальные — интервалы времени с одним или несколькими div занятий в ячейках.
     */
    List<ScheduleLesson> parseWeekTable(String html) throws IOException {
        String table = findLessonTable(html);
        if (table == null) {
            throw new IOException("Schedule page structure has changed");
        }

        java.util.regex.Matcher rowMatcher = java.util.regex.Pattern
            .compile("<tr[^>]*>(.*?)</tr>", java.util.regex.Pattern.DOTALL).matcher(table);
        List<String> rows = new ArrayList<>();
        while (rowMatcher.find()) {
            rows.add(rowMatcher.group(1));
        }
        if (rows.isEmpty()) {
            throw new IOException("Failed to parse the schedule grid");
        }

        List<String> dates = new ArrayList<>();
        List<String> weekdays = new ArrayList<>();
        java.util.regex.Matcher headerCells = java.util.regex.Pattern
            .compile("<t[dh][^>]*>(.*?)</t[dh]>", java.util.regex.Pattern.DOTALL).matcher(rows.get(0));
        while (headerCells.find()) {
            String cell = headerCells.group(1);
            if (dates.isEmpty() && cleanText(cell).equalsIgnoreCase("Время")) continue;
            java.util.regex.Matcher dateMatch = java.util.regex.Pattern
                .compile("<span[^>]*>(.*?)</span>").matcher(cell);
            dates.add(dateMatch.find() ? cleanText(dateMatch.group(1)) : "");
            weekdays.add(cleanText(stripSpan(cell)));
        }

        List<ScheduleLesson> lessons = new ArrayList<>();
        for (int rowIndex = 1; rowIndex < rows.size(); rowIndex++) {
            java.util.regex.Matcher cells = java.util.regex.Pattern
                .compile("<td[^>]*>(.*?)</td>", java.util.regex.Pattern.DOTALL).matcher(rows.get(rowIndex));
            List<String> rowCells = new ArrayList<>();
            while (cells.find()) {
                rowCells.add(cells.group(1));
            }
            if (rowCells.isEmpty()) {
                continue;
            }

            String time = extractTime(rowCells.get(0));
            for (int dayIndex = 1; dayIndex < rowCells.size() && dayIndex - 1 < weekdays.size(); dayIndex++) {
                List<ParsedLesson> cellLessons = parseLessonDivs(rowCells.get(dayIndex));
                String date = dayIndex - 1 < dates.size() ? dates.get(dayIndex - 1) : "";
                String weekday = dayIndex - 1 < weekdays.size() ? weekdays.get(dayIndex - 1) : "";
                for (ParsedLesson lesson : cellLessons) {
                    lessons.add(new ScheduleLesson(date, weekday, time, lesson.type(), lesson.subject(), lesson.details(), lesson.rooms()));
                }
            }
        }

        lessons.sort(Comparator.comparingInt((ScheduleLesson lesson) -> weekdays.indexOf(lesson.weekday())).thenComparing(ScheduleLesson::time));
        return lessons;
    }

    /** Находит таблицу расписания: первую, содержащую метки видов занятий. */
    private String findLessonTable(String html) {
        java.util.regex.Matcher tables = java.util.regex.Pattern
            .compile("<table[^>]*>.*?</table>", java.util.regex.Pattern.DOTALL).matcher(html);
        while (tables.find()) {
            String candidate = tables.group();
            if (candidate.contains("schedule-lesson-type-badge")) {
                return candidate;
            }
        }
        if (html.contains("Выберите аудиторию")) {
            return null; // состояние сайта: аудитория не выбрана
        }
        tables.reset();
        return tables.find() ? tables.group() : null;
    }

    /**
     * Разделяет ячейку таблицы на занятия подгрупп, сохраняя структурированные ссылки на аудитории.
     */
    private record ParsedLesson(String type, String subject, String details, List<ScheduleRoom> rooms) { }

    private List<ParsedLesson> parseLessonDivs(String cellHtml) {
        List<ParsedLesson> lessons = new ArrayList<>();
        java.util.regex.Matcher divs = java.util.regex.Pattern
            .compile("<div[^>]*>(.*?)</div>", java.util.regex.Pattern.DOTALL).matcher(cellHtml);
        while (divs.find()) {
            String div = divs.group(1);
            java.util.regex.Matcher badge = java.util.regex.Pattern
                .compile("<span class=\"schedule-lesson-type-badge\">(.*?)</span>", java.util.regex.Pattern.DOTALL)
                .matcher(div);
            if (!badge.find()) continue;
            String type = cleanText(badge.group(1));
            String rest = div.substring(badge.end());
            List<ScheduleRoom> rooms = parseRooms(rest);
            String withoutRooms = rest.replaceAll("(?is)(?:,?\\s*ауд\\.\\s*)?<a\\b(?=[^>]*schedule-frame/classroom\\?)[^>]*>.*?</a>", "");
            String[] lines = withoutRooms.split("(?i)<br\\s*/?>", 2);
            String subject = cleanText(lines[0]).replaceFirst(",\\s*$", "");
            String details = lines.length > 1 ? cleanText(lines[1]).replaceFirst(",\\s*$", "") : "";
            if (subject.isEmpty()) continue;
            lessons.add(new ParsedLesson(type, subject, details, rooms));
        }
        return lessons;
    }

    private List<ScheduleRoom> parseRooms(String lessonHtml) {
        var anchors = java.util.regex.Pattern.compile("<a\\b([^>]*)>(.*?)</a>", java.util.regex.Pattern.CASE_INSENSITIVE
            | java.util.regex.Pattern.DOTALL).matcher(lessonHtml);
        List<ScheduleRoom> rooms = new ArrayList<>();
        while (anchors.find()) {
            if (!anchors.group(1).contains("schedule-frame/classroom?")) continue;
            String label = cleanText(anchors.group(2));
            var parts = java.util.regex.Pattern.compile("^(.+?)\\s+([CLBF])$", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(label);
            // Ссылка без корпуса никогда не должна по умолчанию указывать на главный корпус.
            ScheduleRoom room = parts.matches() ? new ScheduleRoom(parts.group(1), parts.group(2)) : new ScheduleRoom(label, "");
            if (!rooms.contains(room)) rooms.add(room);
        }
        return rooms;
    }

    private String extractTime(String timeCell) {
        java.util.regex.Matcher times = java.util.regex.Pattern
            .compile("<div[^>]*>(.*?)</div>", java.util.regex.Pattern.DOTALL).matcher(timeCell);
        List<String> parts = new ArrayList<>();
        while (times.find()) {
            parts.add(cleanText(times.group(1)));
        }
        if (parts.size() >= 2) {
            return parts.get(0) + "–" + parts.get(1);
        }
        return parts.isEmpty() ? "" : parts.get(0);
    }

    private String stripSpan(String html) {
        return html.replaceAll("<span[^>]*>", "").replaceAll("</span>", "");
    }

    private static String cleanText(String html) {
        return html
            .replaceAll("<br\\s*/?>", " ")
            .replaceAll("<[^>]+>", "")
            .replace("&amp;", "&")
            .replace("&nbsp;", " ")
            .replace("&quot;", "\"")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replaceAll("\\s+", " ")
            .trim();
    }

    private static String get(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection)
            new java.net.URL(url).openConnection();
        connection.setConnectTimeout(TIMEOUT_MS);
        connection.setReadTimeout(TIMEOUT_MS);
        connection.setRequestProperty("User-Agent", "Mozilla/5.0 (RSREU 3D Map)");
        int status = connection.getResponseCode();
        if (status != HttpURLConnection.HTTP_OK) {
            connection.disconnect();
            throw new IOException("HTTP " + status);
        }
        try (InputStream stream = connection.getInputStream()) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } finally {
            connection.disconnect();
        }
    }
}

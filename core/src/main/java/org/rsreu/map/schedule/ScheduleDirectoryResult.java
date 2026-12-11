package org.rsreu.map.schedule;

import java.util.List;

public record ScheduleDirectoryResult(List<ScheduleOption> options, String error) {
    public ScheduleDirectoryResult { options = List.copyOf(options); }
    public static ScheduleDirectoryResult ok(List<ScheduleOption> options) { return new ScheduleDirectoryResult(options, null); }
    public static ScheduleDirectoryResult fail(String error) { return new ScheduleDirectoryResult(List.of(), error); }
}

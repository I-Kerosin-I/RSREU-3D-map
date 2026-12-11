package org.rsreu.map.schedule;

import java.util.function.Consumer;

/** Async schedule access, shared by classroom, group and lecturer views. */
public interface ScheduleSource {
    void fetchAsync(String building, String roomNumber, Consumer<ScheduleResult> callback);
    void fetchGroupAsync(String groupNumber, Consumer<ScheduleResult> callback);
    void fetchDirectoryAsync(ScheduleDirectory directory, Consumer<ScheduleDirectoryResult> callback);
    void fetchSelectionAsync(ScheduleDirectory directory, ScheduleOption option, Consumer<ScheduleResult> callback);
    String browserUrl(String building);
    String groupBrowserUrl();
    String lecturerBrowserUrl();
}

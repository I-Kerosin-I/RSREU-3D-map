package org.rsreu.map.schedule;

import java.util.function.Consumer;

/** Async schedule access, shared by classroom and group views. */
public interface ScheduleSource {
    void fetchAsync(String building, String roomNumber, Consumer<ScheduleResult> callback);
    void fetchGroupAsync(String groupNumber, Consumer<ScheduleResult> callback);
    String browserUrl(String building);
    String groupBrowserUrl();
}

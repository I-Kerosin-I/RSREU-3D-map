package org.rsreu.map.schedule;

/** The site's stable numeric ID and its human-readable directory label. */
public record ScheduleOption(int id, String label) {
    @Override public String toString() { return label; }

    public boolean matches(String query) {
        String key = RsreuScheduleService.normalize(label);
        for (String word : query.strip().split("\\s+")) {
            if (!key.contains(RsreuScheduleService.normalize(word))) return false;
        }
        return true;
    }

    public boolean hasLabel(String query) {
        return RsreuScheduleService.normalize(label).equals(RsreuScheduleService.normalize(query));
    }
}

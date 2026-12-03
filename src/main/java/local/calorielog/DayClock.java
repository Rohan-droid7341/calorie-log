package local.calorielog;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

final class DayClock {
    private DayClock() {}

    static long start(LocalDate date, ZoneId zone, int startMinute) {
        return date.atStartOfDay().plusMinutes(startMinute).atZone(zone).toInstant().toEpochMilli();
    }

    static LocalDate day(long millis, ZoneId zone, int startMinute) {
        LocalDate date = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate();
        return millis < start(date, zone, startMinute) ? date.minusDays(1) : date;
    }
}

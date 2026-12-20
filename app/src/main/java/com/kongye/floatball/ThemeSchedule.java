package com.kongye.floatball;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.zone.ZoneOffsetTransition;

/** Local-phone-clock schedule, including ranges that cross midnight. */
public final class ThemeSchedule {
    private ThemeSchedule() {}
    public static boolean isDark(int minute,int start,int end) {
        minute=Math.floorMod(minute,1440);start=Math.floorMod(start,1440);end=Math.floorMod(end,1440);
        if(start==end)return true;
        return start<end ? minute>=start&&minute<end : minute>=start||minute<end;
    }

    /** Delay to the next local boundary, or zero for an all-day schedule. */
    public static long nextCheckMillis(ZonedDateTime now, int start, int end) {
        start = Math.floorMod(start, 1440);
        end = Math.floorMod(end, 1440);
        if (start == end) return 0;
        int minute = now.getHour() * 60 + now.getMinute();
        int next = isDark(minute, start, end) ? end : start;
        long delay = Math.floorMod(next - minute, 1440) * 60_000L
                - now.getSecond() * 1000L - now.getNano() / 1_000_000;
        // A skipped or repeated hour can change the theme before the nominal boundary.
        ZoneOffsetTransition transition = now.getZone().getRules().nextTransition(now.toInstant());
        if (transition != null) {
            long change = Duration.between(now.toInstant(), transition.getInstant()).toMillis();
            delay = Math.min(delay, Math.max(1, change));
        }
        return delay;
    }
}

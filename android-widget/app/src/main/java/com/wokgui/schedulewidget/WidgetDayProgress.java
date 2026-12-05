package com.wokgui.schedulewidget;
import java.util.List;
/** Progress for the selected calendar date, independent of the clock on days without class. */
final class WidgetDayProgress {
    static int value(List<ScheduleData.Course> courses, boolean today, int currentProgress) {
        if (courses == null || courses.stream().noneMatch(c -> !"Annulé".equalsIgnoreCase(c.badge))) return 1000;
        return today ? Math.max(0, Math.min(1000, currentProgress)) : 0;
    }
}

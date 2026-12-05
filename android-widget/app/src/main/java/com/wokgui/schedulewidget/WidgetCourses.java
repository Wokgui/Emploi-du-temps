package com.wokgui.schedulewidget;

import java.util.*;

/** The widgets show only lessons that will actually take place, without editing the calendar. */
final class WidgetCourses {
    static List<ScheduleData.Course> visible(List<ScheduleData.Course> courses) {
        List<ScheduleData.Course> result = new ArrayList<>();
        if (courses == null) return result;
        Set<List<String>> cancelled = new HashSet<>();
        for (ScheduleData.Course course : courses) {
            if ("Annulé".equalsIgnoreCase(course.badge)) cancelled.add(key(course));
        }
        // PRONOTE can export an active-looking copy alongside an explicitly cancelled lesson.
        // Match the complete dated lesson signature, not merely the class or slot.
        for (ScheduleData.Course course : courses) {
            if (!cancelled.contains(key(course))) result.add(course);
        }
        return result;
    }

    private static List<String> key(ScheduleData.Course course) {
        return Arrays.asList(course.start, course.end, normalize(course.label), normalize(course.room));
    }

    private static String normalize(String text) {
        return text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
    }
}

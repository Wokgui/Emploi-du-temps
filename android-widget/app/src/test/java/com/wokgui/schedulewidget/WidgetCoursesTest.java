package com.wokgui.schedulewidget;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;

public class WidgetCoursesTest {
    @Test public void cancelledLessonsAndExactTwinsAreHiddenWithoutChangingSource() {
        ScheduleData.Course cancelled = new ScheduleData.Course("08:00","09:00","5G4 ALL","217",1,false,"","Annulé");
        ScheduleData.Course twin = new ScheduleData.Course("08:00","09:00","5G4 ALL","217");
        ScheduleData.Course otherRoom = new ScheduleData.Course("08:00","09:00","5G4 ALL","218");
        ScheduleData.Course otherTime = new ScheduleData.Course("09:00","10:00","5G4 ALL","217");
        List<ScheduleData.Course> source = Collections.unmodifiableList(Arrays.asList(twin,cancelled,otherRoom,otherTime));
        assertEquals(Arrays.asList(otherRoom,otherTime),WidgetCourses.visible(source));
        assertEquals(4, source.size());
        assertEquals("Annulé", source.get(1).badge);
        assertEquals(1000, WidgetDayProgress.value(Arrays.asList(twin,cancelled),true,0));
        assertEquals(1000, WidgetDayProgress.value(Arrays.asList(twin,cancelled),false,0));
        assertEquals(420, WidgetDayProgress.value(source,true,420));
    }

    @Test public void activeOnlyAndEmptyListsRemainCorrect() {
        ScheduleData.Course active = new ScheduleData.Course("08:00","09:00","5G4 ALL","217");
        assertEquals(Arrays.asList(active),WidgetCourses.visible(Arrays.asList(active)));
        assertTrue(WidgetCourses.visible(Collections.emptyList()).isEmpty());
        assertTrue(WidgetCourses.visible(null).isEmpty());
    }
}

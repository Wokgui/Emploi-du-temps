package com.wokgui.schedulewidget;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
public class WidgetDayProgressTest {
    @Test public void emptyDaysAlwaysFull() {
        for(int progress:new int[]{0,100,1000})for(boolean today:new boolean[]{true,false})
            assertEquals(1000,WidgetDayProgress.value(Collections.emptyList(),today,progress));
    }
    @Test public void cancelledOnlyDaysFull() {
        ScheduleData.Course cancelled=new ScheduleData.Course("08:00","09:00","Cours","Salle",1,false,"","Annulé");
        ScheduleData.Course active=new ScheduleData.Course("10:00","11:00","Cours","Salle");
        assertEquals(1000,WidgetDayProgress.value(Arrays.asList(cancelled),true,0));
        assertEquals(1000,WidgetDayProgress.value(Arrays.asList(cancelled),false,0));
        assertEquals(420,WidgetDayProgress.value(Arrays.asList(cancelled,active),true,420));
        assertEquals(0,WidgetDayProgress.value(Arrays.asList(active),false,1000));
    }
}

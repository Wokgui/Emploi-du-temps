package com.wokgui.schedulewidget;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class PronoteCalendarTest {
    private static String calendar(String... events) {
        return "BEGIN:VCALENDAR\r\nVERSION:2.0\r\n"+String.join("",events)+"END:VCALENDAR\r\n";
    }
    private static String event(String uid,String start,String end,String fields) {
        return "BEGIN:VEVENT\r\nUID:"+uid+"\r\nDTSTART:"+start+"\r\nDTEND:"+end+"\r\n"+fields+"END:VEVENT\r\n";
    }
    private static JSONObject first(JSONObject data,String day) throws Exception {
        return data.getJSONObject("days").getJSONArray(day).getJSONObject(0);
    }
    @Test public void utcAndParisTimeWithClassAndRoom() throws Exception {
        JSONObject data=PronoteCalendar.parse(calendar(event("a","20261204T070000Z","20261204T080000Z",
            "SUMMARY:Allemand\r\nDESCRIPTION:Classe(s): 4G1 ALL\\nSalle(s): 217\r\n")));
        JSONObject row=first(data,"2026-12-04");
        assertEquals("08:00",row.getString("start")); assertEquals("09:00",row.getString("end"));
        assertEquals("4G1 ALL",row.getString("label")); assertEquals("217",row.getString("room"));
    }
    @Test public void summerTimezoneAndFoldedLine() throws Exception {
        JSONObject data=PronoteCalendar.parse(calendar(event("a","20260615T060000Z","20260615T070000Z",
            "SUMMARY:4G1 ALL · 4G2\r\n  ALL\r\nLOCATION:216\r\n")));
        JSONObject row=first(data,"2026-06-15");
        assertEquals("08:00",row.getString("start")); assertEquals("4G1 ALL · 4G2 ALL",row.getString("label"));
        assertEquals("216",row.getString("room"));
    }
    @Test public void cancelledCourseIsPreservedAndFlagged() throws Exception {
        JSONObject data=PronoteCalendar.parse(calendar(
            event("a","20261204T080000","20261204T090000","SUMMARY:Allemand\r\nSTATUS:CANCELLED\r\n"),
            event("b","20261204T090000","20261204T100000","SUMMARY:Conseil\r\n")));
        JSONArray rows=data.getJSONObject("days").getJSONArray("2026-12-04");
        assertEquals(2,rows.length());JSONObject cancelled=rows.getJSONObject(0);assertEquals("Allemand",cancelled.getString("label"));assertEquals("08:00",cancelled.getString("start"));assertEquals("09:00",cancelled.getString("end"));assertTrue(cancelled.getBoolean("cancelled"));assertEquals("Conseil",rows.getJSONObject(1).getString("label"));assertFalse(rows.getJSONObject(1).optBoolean("cancelled"));
    }
    @Test public void updatedRoomAndTimeReplaceSnapshot() throws Exception {
        JSONObject before=PronoteCalendar.parse(calendar(event("a","20261204T080000","20261204T090000","SUMMARY:4G1 ALL\r\nLOCATION:217\r\n")));
        JSONObject after=PronoteCalendar.parse(calendar(event("a","20261204T100000","20261204T110000","SUMMARY:4G1 ALL\r\nLOCATION:218\r\n")));
        assertNotEquals(before.toString(),after.toString());
        assertEquals("218",first(after,"2026-12-04").getString("room"));
        assertEquals("10:00",first(after,"2026-12-04").getString("start"));
    }
    @Test public void frenchMarkersAndHomonyms() throws Exception {
        JSONObject data=PronoteCalendar.parse(calendar(
            event("a","20261204T080000","20261204T090000","SUMMARY:Allemand (Cours annulé)\r\nDESCRIPTION:Classe(s): 4G1\\nSalle(s): 217\r\n"),
            event("b","20261204T100000","20261204T110000","SUMMARY:Allemand\r\nDESCRIPTION:Classe(s): 4G1\\nSalle(s): 218\\nStatut : Déplacé\r\n")));
        JSONArray rows=data.getJSONObject("days").getJSONArray("2026-12-04");
        assertEquals("4G1",rows.getJSONObject(0).getString("label"));
        assertEquals("217",rows.getJSONObject(0).getString("room"));
        assertTrue(rows.getJSONObject(0).getBoolean("cancelled"));
        assertEquals("218",rows.getJSONObject(1).getString("room"));
        assertTrue(rows.getJSONObject(1).getBoolean("moved"));
        assertFalse(rows.getJSONObject(1).optBoolean("cancelled"));
    }
    @Test public void stableUidMoveAcrossDaysAndNoInventedCancellation() throws Exception {
        JSONObject before=PronoteCalendar.parse(calendar(
            event("same","20261204T080000","20261204T090000","SUMMARY:Allemand\r\n"),
            event("absent","20261204T090000","20261204T100000","SUMMARY:Allemand\r\n")));
        JSONObject next=PronoteCalendar.parse(calendar(event("same","20261205T100000","20261205T110000","SUMMARY:Allemand\r\n")));
        PronoteCalendar.markMoved(next,before);
        JSONObject row=first(next,"2026-12-05");
        assertTrue(row.getBoolean("moved"));
        assertFalse(row.optBoolean("cancelled"));
        assertFalse(next.getJSONObject("days").has("2026-12-04"));
        JSONObject unchanged=PronoteCalendar.parse(calendar(event("same","20261205T100000","20261205T110000","SUMMARY:Allemand\r\n")));
        PronoteCalendar.markMoved(unchanged,next);
        assertTrue(first(unchanged,"2026-12-05").getBoolean("moved"));
    }
    @Test public void noticesIgnoreUidNoisePastEventsAndOrderButDetectRealChanges() throws Exception {
        java.time.LocalDate today=java.time.LocalDate.of(2026,12,5);
        JSONObject before=PronoteCalendar.parse(calendar(
            event("past","20261204T080000","20261204T090000","SUMMARY:Allemand\r\n"),
            event("a","20261205T080000","20261205T090000","SUMMARY:Allemand\r\nLOCATION:217\r\n"),
            event("b","20261205T100000","20261205T110000","SUMMARY:Allemand\r\nLOCATION:218\r\n")));
        JSONObject unchanged=PronoteCalendar.parse(calendar(
            event("newB","20261205T100000","20261205T110000","SUMMARY:Allemand\r\nLOCATION:218\r\n"),
            event("newA","20261205T080000","20261205T090000","SUMMARY:Allemand\r\nLOCATION:217\r\n")));
        assertFalse(PronoteCalendar.visibleScheduleChanged(before,unchanged,today));
        assertFalse(PronoteCalendar.visibleScheduleChanged(null,unchanged,today));
        JSONObject change=PronoteCalendar.parse(calendar(
            event("a","20261205T080000","20261205T090000","SUMMARY:Allemand\r\nLOCATION:219\r\n"),
            event("b","20261205T100000","20261205T110000","SUMMARY:Allemand\r\nLOCATION:218\r\n")));
        assertTrue(PronoteCalendar.visibleScheduleChanged(before,change,today));
        JSONObject cancelled=PronoteCalendar.parse(calendar(
            event("a","20261205T080000","20261205T090000","SUMMARY:Allemand\r\nLOCATION:217\r\nSTATUS:CANCELLED\r\n"),
            event("b","20261205T100000","20261205T110000","SUMMARY:Allemand\r\nLOCATION:218\r\n")));
        assertTrue(PronoteCalendar.visibleScheduleChanged(before,cancelled,today));
    }
    @Test(expected=IllegalArgumentException.class) public void emptyFeedRejected() throws Exception {
        PronoteCalendar.parse(calendar());
    }
    @Test(expected=IllegalArgumentException.class) public void recurrenceRejectedInsteadOfSilentlyDropping() throws Exception {
        PronoteCalendar.parse(calendar(event("a","20261204T080000","20261204T090000","SUMMARY:Allemand\r\nRRULE:FREQ=WEEKLY\r\n")));
    }
}

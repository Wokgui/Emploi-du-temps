package com.wokgui.schedulewidget;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.*;
import org.json.*;
/** Parser for dated, non-recurring VEVENTs. Unsupported feeds fail without replacing the cache. */
final class PronoteCalendar {
    static final ZoneId PARIS=ZoneId.of("Europe/Paris");
    private static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter HHMM=DateTimeFormatter.ofPattern("HH:mm");
    static final class Property {
        final String header,value;
        Property(String h,String v){header=h;value=v;}
        String param(String key){for(String s:header.split(";")){int i=s.indexOf('=');if(i>0&&s.substring(0,i).equalsIgnoreCase(key))return s.substring(i+1).replace("\"", "");}return "";}
    }
    static String unescape(String s){
        StringBuilder out=new StringBuilder();
        for(int i=0;i<s.length();i++){char ch=s.charAt(i);if(ch=='\\'&&i+1<s.length()){char n=s.charAt(++i);out.append(n=='n'||n=='N'?'\n':n);}else out.append(ch);}
        return out.toString().trim();
    }
    static ZonedDateTime time(Property p){
        String s=p.value.trim();
        if(s.endsWith("Z"))return LocalDateTime.parse(s.substring(0,s.length()-1),TIME).atZone(ZoneOffset.UTC).withZoneSameInstant(PARIS);
        String zone=p.param("TZID");return LocalDateTime.parse(s,TIME).atZone(zone.isEmpty()?PARIS:ZoneId.of(zone)).withZoneSameInstant(PARIS);
    }
    static String value(Map<String,Property> e,String key){return e.containsKey(key)?unescape(e.get(key).value):"";}
    private static String normalized(String value) {
        return java.text.Normalizer.normalize(value,java.text.Normalizer.Form.NFD)
            .replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).trim();
    }
    // Only explicit status markers; a missing event is not proof of cancellation.
    private static boolean marked(String summary,String description,String status,String marker) {
        String st=normalized(status);
        if(st.equals(marker)||st.equals("cours "+marker))return true;
        String title=normalized(summary);
        if(title.equals(marker)||title.equals("cours "+marker)||title.startsWith(marker+" :")||
            title.startsWith("cours "+marker+" :")||title.endsWith("("+marker+")")||
            title.endsWith("(cours "+marker+")")||title.endsWith(" - "+marker)||
            title.endsWith(" - cours "+marker)||title.startsWith(marker+" - ")||title.startsWith("cours "+marker+" - ")||title.endsWith("["+marker+"]"))return true;
        for(String line:description.split("\\n")){
            String v=normalized(line);
            if(v.equals(marker)||v.equals("cours "+marker)||v.matches("(statut|etat)\\s*:\\s*(cours )?"+marker))return true;
        }
        return false;
    }
    // A stable UID is required to compare snapshots. Never infer a cancellation from absence.
    static JSONObject markMoved(JSONObject next,JSONObject previous)throws JSONException {
        if(previous==null)return next;
        Map<String,JSONObject> old=new HashMap<>();
        JSONObject oldDays=previous.optJSONObject("days"),newDays=next.optJSONObject("days");
        if(oldDays==null||newDays==null)return next;
        for(Iterator<String> keys=oldDays.keys();keys.hasNext();){
            JSONArray rows=oldDays.optJSONArray(keys.next());if(rows==null)continue;
            for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row!=null&&!row.optString("uid").isEmpty())old.put(row.optString("uid"),row);}
        }
        for(Iterator<String> keys=newDays.keys();keys.hasNext();){
            JSONArray rows=newDays.optJSONArray(keys.next());if(rows==null)continue;
            for(int i=0;i<rows.length();i++){
                JSONObject row=rows.optJSONObject(i);if(row==null||row.optBoolean("cancelled"))continue;
                JSONObject before=old.get(row.optString("uid"));if(before==null||before.optBoolean("cancelled"))continue;
                if(before.optBoolean("moved")||!before.optString("date").equals(row.optString("date"))||
                    !before.optString("start").equals(row.optString("start"))||!before.optString("end").equals(row.optString("end")))row.put("moved",true);
            }
        }
        return next;
    }
    // Compare only actual visible lessons, without UID/order noise or expired lessons disappearing.
    static boolean visibleScheduleChanged(JSONObject previous,JSONObject next,LocalDate from)throws JSONException {
        return previous!=null&&!visibleLessons(previous,from).equals(visibleLessons(next,from));
    }
    private static List<String> visibleLessons(JSONObject data,LocalDate from)throws JSONException {
        List<String> result=new ArrayList<>();
        JSONObject days=data.optJSONObject("days");if(days==null)return result;
        for(Iterator<String> it=days.keys();it.hasNext();){
            String day=it.next();if(day.compareTo(from.toString())<0)continue;
            JSONArray rows=days.optJSONArray(day);if(rows==null)continue;
            for(int i=0;i<rows.length();i++){
                JSONObject c=rows.optJSONObject(i);if(c==null)continue;
                result.add(new JSONArray().put(day).put(c.optString("start")).put(c.optString("end"))
                    .put(c.optString("label")).put(c.optString("room")).put(c.optBoolean("cancelled")).put(c.optBoolean("moved")).toString());
            }
        }
        Collections.sort(result);return result;
    }
    static JSONObject parse(String raw)throws Exception{
        String[] lines=raw.replace("\r\n","\n").replace('\r','\n').replaceAll("\n[ \\t]","").split("\n");
        boolean calendar=false,closed=false;Map<String,Property> e=null;
        TreeMap<String,List<JSONObject>> byDate=new TreeMap<>();Map<String,JSONObject> unique=new HashMap<>();Set<String> cancelled=new HashSet<>();
        LocalDate first=null,last=null;
        for(String line:lines){
            if(line.equalsIgnoreCase("BEGIN:VCALENDAR")){calendar=true;continue;}
            if(line.equalsIgnoreCase("END:VCALENDAR")){closed=true;continue;}
            if(line.equalsIgnoreCase("BEGIN:VEVENT")){if(e!=null)throw new IllegalArgumentException();e=new HashMap<>();continue;}
            if(line.equalsIgnoreCase("END:VEVENT")){
                if(e==null)throw new IllegalArgumentException();
                if(e.containsKey("RRULE")||e.containsKey("RDATE")||e.containsKey("EXDATE")||e.containsKey("RECURRENCE-ID"))throw new IllegalArgumentException("Récurrence non prise en charge");
                Property start=e.get("DTSTART"),end=e.get("DTEND");
                if(start==null)throw new IllegalArgumentException();
                if(start.value.matches("[0-9]{8}")||"DATE".equalsIgnoreCase(start.param("VALUE"))){e=null;continue;}
                ZonedDateTime a=time(start),b;LocalDate date=a.toLocalDate();
                if(first==null||date.isBefore(first))first=date;if(last==null||date.isAfter(last))last=date;
                String id=value(e,"UID");if(id.isEmpty())throw new IllegalArgumentException("UID manquant");
                String eventStatus=value(e,"STATUS");
                boolean isCancelled="CANCELLED".equalsIgnoreCase(eventStatus)||marked(value(e,"SUMMARY"),value(e,"DESCRIPTION"),eventStatus,"annule");if(isCancelled)cancelled.add(id);
                boolean moved=marked(value(e,"SUMMARY"),value(e,"DESCRIPTION"),eventStatus,"deplace")||marked(value(e,"SUMMARY"),value(e,"DESCRIPTION"),eventStatus,"reporte");
                if(end!=null)b=time(end);else if(e.containsKey("DURATION"))b=a.plus(Duration.parse(e.get("DURATION").value));else throw new IllegalArgumentException("Fin manquante");
                if(!b.isAfter(a)||!date.equals(b.toLocalDate()))throw new IllegalArgumentException("Créneau non pris en charge");
                String label=value(e,"SUMMARY"),room=value(e,"LOCATION"),desc=value(e,"DESCRIPTION");
                for(String part:desc.split("\n")){
                    int colon=part.indexOf(':');if(colon<0)continue;
                    String k=part.substring(0,colon).trim().toLowerCase(Locale.ROOT),v=part.substring(colon+1).trim();
                    if(!v.isEmpty()&&(k.equals("classe")||k.equals("classes")||k.equals("groupe")||k.equals("groupes")||k.equals("classe(s)")||k.equals("groupe(s)")))label=v;
                    if(room.isEmpty()&&(k.equals("salle")||k.equals("salles")||k.equals("salle(s)")))room=v;
                }
                if(label.isEmpty())throw new IllegalArgumentException("Intitulé manquant");
                JSONObject item=new JSONObject().put("uid",id).put("date",date.toString()).put("start",HHMM.format(a)).put("end",HHMM.format(b)).put("label",label).put("room",room);
                if(moved&&!isCancelled)item.put("moved",true);
                if(unique.containsKey(id)&&!cancelled.contains(id)&&!unique.get(id).toString().equals(item.toString()))throw new IllegalArgumentException("UID ambigu");
                unique.put(id,item);e=null;continue;
            }
            if(e!=null){int colon=line.indexOf(':');if(colon<1)continue;String h=line.substring(0,colon);e.put(h.split(";",2)[0].toUpperCase(Locale.ROOT),new Property(h,line.substring(colon+1)));}
        }
        if(!calendar||!closed||e!=null||first==null||last==null)throw new IllegalArgumentException("Flux vide ou incomplet");
        for(Map.Entry<String,JSONObject> entry:unique.entrySet()){JSONObject item=entry.getValue();if(cancelled.contains(entry.getKey()))item.put("cancelled",true);byDate.computeIfAbsent(item.getString("date"),k->new ArrayList<>()).add(item);}
        JSONObject days=new JSONObject();
        for(Map.Entry<String,List<JSONObject>> entry:byDate.entrySet()){entry.getValue().sort(Comparator.comparing(o->o.optString("start")+"|"+o.optString("end")+"|"+o.optString("label")+"|"+o.optString("room")));days.put(entry.getKey(),new JSONArray(entry.getValue()));}
        return new JSONObject().put("first",first.toString()).put("last",last.toString()).put("days",days);
    }
}

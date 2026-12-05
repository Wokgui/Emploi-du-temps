package com.wokgui.schedulewidget;
import android.app.*;
import android.app.job.*;
import android.content.*;
import android.os.Build;
import android.text.InputType;
import android.util.AtomicFile;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

final class PronoteSync {
    static final String CHANGED="com.wokgui.schedulewidget.PRONOTE_CHANGED";
    static final ExecutorService EXEC=Executors.newSingleThreadExecutor();
    private static final int PERIODIC=78101,NOW=78102,CHANGE_NOTICE=78103;
    private static final long AUTO_COOLDOWN_MS=10*60*1000L;
    private static final Map<String,JSONObject> states=new HashMap<>();
    private static String key(Context c){return ProfileStore.currentId(c);}
    private static AtomicFile file(Context c,String key){return new AtomicFile(new File(c.getNoBackupFilesDir(),"pronote781-"+android.util.Base64.encodeToString(key.getBytes(StandardCharsets.UTF_8),android.util.Base64.URL_SAFE|android.util.Base64.NO_WRAP)+".json"));}
    private static synchronized JSONObject read(Context c,String key){
        JSONObject x=states.get(key);
        if(x==null){try{x=new JSONObject(new String(file(c,key).readFully(),StandardCharsets.UTF_8));}catch(Exception e){x=new JSONObject();}states.put(key,x);}
        return x;
    }
    private static synchronized void write(Context c,String key,JSONObject x)throws Exception{
        AtomicFile f=file(c,key);FileOutputStream stream=f.startWrite();
        try{stream.write(x.toString().getBytes(StandardCharsets.UTF_8));f.finishWrite(stream);states.put(key,x);}
        catch(Exception e){f.failWrite(stream);throw e;}
    }
    private static boolean enabled(JSONObject x){return x.optBoolean("selected")&&!x.optString("url").isEmpty();}
    static boolean selected(Context c){return enabled(read(c,key(c)));}
    static List<ScheduleData.Course> courses(Context c,Calendar d){
        JSONObject s=read(c,key(c));if(!enabled(s))return null;
        List<ScheduleData.Course> out=new ArrayList<>();
        JSONObject cache=s.optJSONObject("cache");if(cache==null)return out;
        String date=String.format(Locale.ROOT,"%04d-%02d-%02d",d.get(Calendar.YEAR),d.get(Calendar.MONTH)+1,d.get(Calendar.DAY_OF_MONTH));
        JSONObject days=cache.optJSONObject("days");JSONArray arr=days==null?null:days.optJSONArray(date);if(arr==null)return out;
        List<ScheduleData.Course> manual=ScheduleStore.getStoredCourses(c,d.get(Calendar.DAY_OF_WEEK),ScheduleStore.getWeekLetter(c,d));
        for(int i=0;i<arr.length();i++){
            JSONObject o=arr.optJSONObject(i);if(o==null)continue;
            String label=o.optString("label"),start=o.optString("start"),end=o.optString("end"),room=o.optString("room");
            int slot=0;String color="",badge="";
            for(ScheduleData.Course old:manual){if(old.start.equals(start)&&old.end.equals(end))slot=old.slot;if(old.label.equalsIgnoreCase(label)){color=old.color;badge=old.badge;}}
            if("Annulé".equals(badge)||"Déplacé".equals(badge))badge="";
            if(o.optBoolean("cancelled")){badge="Annulé";color="";}
            else if(o.optBoolean("moved"))badge="Déplacé";
            out.add(new ScheduleData.Course(start,end,label,room,slot,false,color,badge));
        }
        return out;
    }
    private static URL validate(String raw)throws Exception{
        URI uri=new URI(raw.trim());String host=uri.getHost();
        if(!"https".equalsIgnoreCase(uri.getScheme())||host==null||!host.toLowerCase(Locale.ROOT).endsWith(".index-education.net")||
           uri.getUserInfo()!=null||uri.getFragment()!=null||(uri.getPort()!=-1&&uri.getPort()!=443)||
           uri.getPath()==null||!uri.getPath().toLowerCase(Locale.ROOT).endsWith(".ics")||uri.getRawQuery()==null)throw new IllegalArgumentException();
        return uri.toURL();
    }
    static void schedule(Context c){
        JobScheduler js=c.getSystemService(JobScheduler.class);if(js==null)return;
        if(!selected(c)){js.cancel(PERIODIC);js.cancel(NOW);return;}
        if(js.getPendingJob(PERIODIC)==null)js.schedule(new JobInfo.Builder(PERIODIC,new ComponentName(c,PronoteJobService.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(15*60*1000L).setPersisted(true).build());
    }
    static void refreshSoon(Context c){
        if(!selected(c))return;
        JSONObject current=read(c,key(c));
        if(recentAttempt(current))return;
        JobScheduler js=c.getSystemService(JobScheduler.class);if(js==null||js.getPendingJob(NOW)!=null)return;
        js.schedule(new JobInfo.Builder(NOW,new ComponentName(c,PronoteJobService.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build());
    }
    private static boolean recentAttempt(JSONObject current){
        long elapsed=System.currentTimeMillis()-Math.max(current.optLong("last",0),current.optLong("lastAttempt",0));
        return elapsed>=0&&elapsed<AUTO_COOLDOWN_MS;
    }
    static boolean sync(Context c,boolean force){
        String id=key(c);JSONObject old=read(c,id);if(!enabled(old)||(!force&&recentAttempt(old)))return true;String raw=old.optString("url");
        HttpURLConnection conn=null;
        try{
            conn=(HttpURLConnection)validate(raw).openConnection();conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(12000);conn.setReadTimeout(15000);conn.setRequestProperty("Accept","text/calendar");
            int response=conn.getResponseCode();if(response!=200)throw new SyncProblem("Le serveur PRONOTE répond HTTP "+response+".");
            ByteArrayOutputStream data=new ByteArrayOutputStream();
            try(InputStream in=conn.getInputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted()||data.size()+n>8*1024*1024)throw new IOException();data.write(b,0,n);}}
            JSONObject parsed;
            try { parsed=PronoteCalendar.parse(new String(data.toByteArray(),StandardCharsets.UTF_8)); }
            catch (Exception problem) { throw new SyncProblem("Le calendrier reçu n’a pas pu être lu ("+problem.getClass().getSimpleName()+")."); }
            boolean changed,notify,refreshNeeded;
            synchronized(PronoteSync.class){
                JSONObject current=read(c,id);if(!enabled(current)||!raw.equals(current.optString("url"))||Thread.currentThread().isInterrupted())return true;
                JSONObject previous=current.optJSONObject("cache");
                parsed=PronoteCalendar.markMoved(parsed,previous);
                changed=previous==null||!previous.toString().equals(parsed.toString());
                refreshNeeded=force||changed||current.has("error");
                JSONObject next=new JSONObject(current.toString()).put("cache",parsed).put("last",System.currentTimeMillis()).put("lastAttempt",System.currentTimeMillis());next.remove("error");write(c,id,next);
                notify=next.optBoolean("notify")&&PronoteCalendar.visibleScheduleChanged(previous,parsed,java.time.LocalDate.now(PronoteCalendar.PARIS));
            }
            if(id.equals(key(c))){if(notify)notifyChange(c);if(refreshNeeded)refresh(c);}
            return true;
        }catch(Exception e){
            synchronized(PronoteSync.class){try{JSONObject current=read(c,id);if(enabled(current)&&raw.equals(current.optString("url"))){JSONObject next=new JSONObject(current.toString());next.put("lastAttempt",System.currentTimeMillis());next.put("error",e instanceof SyncProblem?e.getMessage():e instanceof java.net.SocketTimeoutException?"Délai de réponse dépassé.":e instanceof IOException?"Connexion à PRONOTE impossible.":"Échec de la synchronisation.");write(c,id,next);}}catch(Exception ignored){}}
            if(id.equals(key(c)))refresh(c);
            return false;
        }finally{if(conn!=null)conn.disconnect();}
    }
    private static void refresh(Context c){
        // Dispatch the fresh snapshot to every widget before a background job finishes.
        // Keep the UI notification independent of a launcher-specific widget failure.
        Context app=c.getApplicationContext();
        try{ScheduleWidgetProvider.refreshAfterScheduleChange(app);}
        catch(RuntimeException failure){android.util.Log.w("PronoteSync","Widget refresh failed",failure);}
        finally{app.sendBroadcast(new Intent(CHANGED).setPackage(app.getPackageName()));}
    }
    static void clearChangeNotification(Context c){
        try{NotificationManager m=c.getSystemService(NotificationManager.class);if(m!=null)m.cancel(CHANGE_NOTICE);}catch(Exception ignored){}
    }
    private static void notifyChange(Context c){
        try{
            if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return;
            NotificationManager m=c.getSystemService(NotificationManager.class);m.createNotificationChannel(new NotificationChannel("pronote781","Modifications PRONOTE",NotificationManager.IMPORTANCE_DEFAULT));
            PendingIntent pi=PendingIntent.getActivity(c,78103,new Intent(c,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            m.notify(CHANGE_NOTICE,new Notification.Builder(c,"pronote781").setSmallIcon(R.drawable.ic_pronote_change).setContentTitle("Emploi du temps modifié").setContentText("De nouvelles données sont disponibles.").setContentIntent(pi).setAutoCancel(true).setOnlyAlertOnce(true).setTimeoutAfter(45000L).build());
        }catch(Exception ignored){}
    }
    private static final class SyncProblem extends IOException {
        SyncProblem(String message){super(message);}
    }
    private static int count(JSONObject cache){
        if(cache==null)return 0;JSONObject days=cache.optJSONObject("days");if(days==null)return 0;int total=0;
        Iterator<String> keys=days.keys();while(keys.hasNext()){JSONArray rows=days.optJSONArray(keys.next());if(rows!=null)total+=rows.length();}
        return total;
    }
    static String status(Context c){
        JSONObject x=read(c,key(c));if(!enabled(x))return "Saisie manuelle";
        JSONObject cache=x.optJSONObject("cache");
        if(x.has("error"))return x.optString("error")+(cache==null?" Aucun cours importé.":" Dernier emploi du temps conservé.");
        if(cache==null)return "PRONOTE : aucune synchronisation réussie pour le moment.";
        return "PRONOTE : "+count(cache)+" cours reçus, du "+cache.optString("first")+" au "+cache.optString("last")+". Dernière actualisation : "+java.text.DateFormat.getDateTimeInstance().format(new Date(x.optLong("last")));
    }
    static void showDialog(Activity a,Runnable onChanged){
        String id=key(a);JSONObject old=read(a,id);
        LinearLayout layout=new LinearLayout(a);layout.setOrientation(LinearLayout.VERTICAL);int p=(int)(16*a.getResources().getDisplayMetrics().density);layout.setPadding(p,p,p,0);
        RadioGroup group=new RadioGroup(a);RadioButton manual=new RadioButton(a),pronote=new RadioButton(a);manual.setId(android.view.View.generateViewId());pronote.setId(android.view.View.generateViewId());manual.setText("Saisie manuelle (semaines types)");pronote.setText("PRONOTE (synchronisation automatique)");group.addView(manual);group.addView(pronote);group.check(enabled(old)?pronote.getId():manual.getId());layout.addView(group);
        TextView status=new TextView(a);status.setText(old.optString("url").isEmpty()?"Copie le lien iCal depuis PRONOTE.":status(a));layout.addView(status);
        EditText url=new EditText(a);url.setSingleLine(true);url.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);url.setHint(old.optString("url").isEmpty()?"Coller le lien iCal HTTPS":"Lien enregistré (laisser vide pour le conserver)");layout.addView(url);
        CheckBox notify=new CheckBox(a);notify.setText("Notifier les modifications");notify.setChecked(old.optBoolean("notify",true));layout.addView(notify);
        Runnable visibility=()->{boolean show=group.getCheckedRadioButtonId()==pronote.getId();status.setVisibility(show?android.view.View.VISIBLE:android.view.View.GONE);url.setVisibility(status.getVisibility());notify.setVisibility(status.getVisibility());};
        group.setOnCheckedChangeListener((g,checked)->visibility.run());visibility.run();
        TextView heading=new TextView(a);heading.setText("Source de l’emploi du temps");heading.setGravity(android.view.Gravity.CENTER);heading.setTextSize(20);heading.setTypeface(null,android.graphics.Typeface.BOLD);heading.setPadding(p,p,p,0);
        AlertDialog dialog=new AlertDialog.Builder(a).setCustomTitle(heading).setView(layout).setNegativeButton("Fermer",null).setPositiveButton("Enregistrer",null).create();
        dialog.setOnShowListener(v->{
            android.widget.Button save=dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            group.setOnCheckedChangeListener((g,checked)->{visibility.run();save.setText(checked==pronote.getId()?"Synchroniser maintenant":"Enregistrer");});
            save.setText(group.getCheckedRadioButtonId()==pronote.getId()?"Synchroniser maintenant":"Enregistrer");
            save.setOnClickListener(w->{
                boolean use=group.getCheckedRadioButtonId()==pronote.getId();String value=url.getText().toString().trim();
                try{
                    synchronized(PronoteSync.class){JSONObject current=read(a,id);if(value.isEmpty()||!use)value=current.optString("url");if(use)validate(value);
                        JSONObject next=value.equals(current.optString("url"))?new JSONObject(current.toString()):new JSONObject();next.put("url",value).put("selected",use).put("notify",notify.isChecked());write(a,id,next);}
                    if(!use||!notify.isChecked())clearChangeNotification(a);
                    schedule(a);
                    if(!use){refresh(a);dialog.dismiss();onChanged.run();return;}
                    if(notify.isChecked()&&Build.VERSION.SDK_INT>=33&&a.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)a.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},781);
                    status.setText("Synchronisation en cours…");save.setEnabled(false);manual.setEnabled(false);pronote.setEnabled(false);url.setEnabled(false);url.setText("");
                    Context app=a.getApplicationContext();
                    EXEC.execute(()->{
                        boolean ok=sync(app,true);
                        a.runOnUiThread(()->{
                            if(a.isFinishing()||a.isDestroyed())return;
                            if(dialog.isShowing()){
                                status.setText(status(a));save.setEnabled(true);manual.setEnabled(true);pronote.setEnabled(true);url.setEnabled(true);
                            }else Toast.makeText(a,ok?"PRONOTE actualisé":"Échec PRONOTE : voir les réglages",Toast.LENGTH_LONG).show();
                            onChanged.run();
                        });
                    });
                }catch(Exception e){url.setError("Lien iCal PRONOTE HTTPS invalide");}
            });
        });dialog.show();
    }
}


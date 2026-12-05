package com.wokgui.schedulewidget;

import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import java.util.Calendar;

final class WidgetModeStore {
    private static final String PREFS = "widget_display_modes_v1";
    private static final String PREFIX = "day_mode_";
    private static final String HIDDEN_PREFIX = "mode_button_hidden_";

    private WidgetModeStore() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean isDayMode(Context context, int widgetId) {
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            Bundle options = AppWidgetManager.getInstance(context).getAppWidgetOptions(widgetId);
            int minHeight = options == null ? 180 : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 180);
            if (minHeight > 0 && minHeight <= 210) return false;
        }
        return prefs(context).getBoolean(PREFIX + widgetId, false);
    }

    static boolean isModeButtonHidden(Context context, int widgetId) {
        return prefs(context).getBoolean(HIDDEN_PREFIX + widgetId, false);
    }

    static boolean toggle(Context context, int widgetId) {
        boolean next = !isDayMode(context, widgetId);
        prefs(context).edit().putBoolean(PREFIX + widgetId, next).apply();
        return next;
    }

    static boolean toggleAndHide(Context context, int widgetId) {
        boolean next = !isDayMode(context, widgetId);
        prefs(context).edit()
                .putBoolean(PREFIX + widgetId, next)
                .putBoolean(HIDDEN_PREFIX + widgetId, true)
                .apply();
        return next;
    }

    static final int DATE_HEADER_DP = 28;
    private static String todayKey(Calendar now) {
        return now.get(Calendar.YEAR)+"-"+now.get(Calendar.DAY_OF_YEAR);
    }
    static int dayOffset(Context context, int widgetId, Calendar now) {
        if (!todayKey(now).equals(prefs(context).getString("date_anchor_"+widgetId,""))) return 0;
        return Math.max(0,prefs(context).getInt("date_offset_"+widgetId,0));
    }
    static Calendar displayDate(Context context,int widgetId,Calendar now) {
        Calendar date=(Calendar)now.clone();
        date.add(Calendar.DAY_OF_YEAR,dayOffset(context,widgetId,now));
        return date;
    }
    static void navigate(Context context,int widgetId,boolean reset) {
        Calendar now=Calendar.getInstance();
        int offset=reset?0:Math.min(3660,dayOffset(context,widgetId,now)+1);
        prefs(context).edit().putString("date_anchor_"+widgetId,todayKey(now))
                .putInt("date_offset_"+widgetId,offset).apply();
    }
    static void clear(Context context, int widgetId) {
        prefs(context).edit()
                .remove(PREFIX + widgetId)
                .remove(HIDDEN_PREFIX + widgetId)
                .remove("date_anchor_"+widgetId)
                .remove("date_offset_"+widgetId)
                .apply();
    }
}


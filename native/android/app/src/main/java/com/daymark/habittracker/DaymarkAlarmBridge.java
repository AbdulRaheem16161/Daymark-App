package com.daymark.habittracker;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.database.Cursor;
import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class DaymarkAlarmBridge {
    private static final int NOTIFICATION_REQUEST = 7412;
    private static final String PREFS = "daymark_daily_alarms";
    private static final String KEY_ACTIVE_ID = "active_alarm_id";
    private static final String KEY_ACTIVE_ALARM = "active_alarm_json";
    private final Activity activity;

    DaymarkAlarmBridge(Activity activity) { this.activity = activity; }

    @JavascriptInterface
    public String getStatus() {
        boolean notifications = Build.VERSION.SDK_INT < 33 ||
            activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        AlarmManager manager = (AlarmManager) activity.getSystemService(Context.ALARM_SERVICE);
        boolean exact = Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms();
        JSONObject status = new JSONObject();
        try { status.put("notifications", notifications); status.put("exact", exact); }
        catch (JSONException ignored) {}
        return status.toString();
    }

    @JavascriptInterface
    public String requestNextPermission() {
        boolean notifications = Build.VERSION.SDK_INT < 33 ||
            activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        AlarmManager manager = (AlarmManager) activity.getSystemService(Context.ALARM_SERVICE);
        boolean exact = Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms();
        if (!notifications) {
            activity.runOnUiThread(() -> activity.requestPermissions(
                new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATION_REQUEST));
            return "notifications";
        }
        if (!exact) {
            activity.runOnUiThread(() -> {
                Intent intent = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:" + activity.getPackageName()));
                activity.startActivity(intent);
            });
            return "exact";
        }
        return "ready";
    }

    @JavascriptInterface
    public String getTones() {
        JSONArray tones = new JSONArray();
        try {
            JSONObject system = new JSONObject();
            system.put("name", "System default alarm");
            system.put("uri", Settings.System.DEFAULT_ALARM_ALERT_URI.toString());
            tones.put(system);

            RingtoneManager manager = new RingtoneManager(activity);
            manager.setType(RingtoneManager.TYPE_ALARM);
            Cursor cursor = manager.getCursor();
            if (cursor != null) {
                int index = 0;
                while (cursor.moveToNext() && index < 40) {
                    Uri uri = manager.getRingtoneUri(index++);
                    if (uri == null || uri.equals(Settings.System.DEFAULT_ALARM_ALERT_URI)) continue;
                    JSONObject tone = new JSONObject();
                    tone.put("name", cursor.getString(RingtoneManager.TITLE_COLUMN_INDEX));
                    tone.put("uri", uri.toString());
                    tones.put(tone);
                }
                cursor.close();
            }
        } catch (Exception ignored) {}
        return tones.toString();
    }

    @JavascriptInterface
    public String schedule(String alarmJson) {
        try {
            JSONObject alarm = new JSONObject(alarmJson);
            DaymarkAlarmReceiver.saveAlarm(activity, alarm);
            boolean notifications = Build.VERSION.SDK_INT < 33 ||
                activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
            if (!notifications) return "notifications_required";
            AlarmManager manager = (AlarmManager) activity.getSystemService(Context.ALARM_SERVICE);
            if (Build.VERSION.SDK_INT >= 31 && !manager.canScheduleExactAlarms()) return "exact_required";
            DaymarkAlarmReceiver.schedule(activity, alarm);
            return "scheduled";
        } catch (Exception error) { return "error:" + error.getMessage(); }
    }

    @JavascriptInterface
    public String cancel(String id) {
        DaymarkAlarmReceiver.removeAlarm(activity, id);
        return "cancelled";
    }

    @JavascriptInterface
    public String getActiveAlarm() {
        if (!DaymarkAlarmService.isRinging()) return "{}";
        return activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ACTIVE_ALARM, "{}");
    }

    @JavascriptInterface
    public String stopRinging() {
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_ACTIVE_ID).remove(KEY_ACTIVE_ALARM).apply();
        activity.stopService(new Intent(activity, DaymarkAlarmService.class));
        return "stopping";
    }
}


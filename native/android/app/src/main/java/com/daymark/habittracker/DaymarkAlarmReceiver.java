package com.daymark.habittracker;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;

public final class DaymarkAlarmReceiver extends BroadcastReceiver {
    private static final String PREFS = "daymark_daily_alarms";
    private static final String KEY_ALARMS = "alarms";
    private static final String ACTION_ALARM = "com.daymark.habittracker.DAILY_ALARM";
    private static final String ACTION_SNOOZE = "com.daymark.habittracker.SNOOZED_ALARM";

    @Override public void onReceive(Context context, Intent intent) {
        String action = intent == null ? "" : intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action) ||
            Intent.ACTION_TIME_CHANGED.equals(action) || Intent.ACTION_TIMEZONE_CHANGED.equals(action) ||
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED.equals(action)) {
            scheduleAll(context);
            return;
        }
        if (ACTION_ALARM.equals(action) || ACTION_SNOOZE.equals(action)) {
            String id = intent.getStringExtra("id");
            JSONObject alarm = findAlarm(context, id);
            if (alarm == null) return;
            if (ACTION_ALARM.equals(action)) schedule(context, alarm);
            if (!DaymarkAlarmService.startRinging(context, alarm)) showNotification(context, alarm);
        }
    }

    static void saveAlarm(Context context, JSONObject alarm) {
        JSONArray current = readAlarms(context);
        JSONArray updated = new JSONArray();
        String id = alarm.optString("id", "");
        for (int i = 0; i < current.length(); i++) {
            JSONObject old = current.optJSONObject(i);
            if (old != null && !old.optString("id").equals(id)) updated.put(old);
        }
        updated.put(alarm);
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_ALARMS, updated.toString()).apply();
    }

    static void removeAlarm(Context context, String id) {
        cancelAlarm(context, id);
        DaymarkAlarmService.stopIfActive(context, id);
        JSONArray current = readAlarms(context), updated = new JSONArray();
        for (int i = 0; i < current.length(); i++) {
            JSONObject alarm = current.optJSONObject(i);
            if (alarm != null && !alarm.optString("id").equals(id)) updated.put(alarm);
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_ALARMS, updated.toString()).apply();
    }

    private static JSONArray readAlarms(Context context) {
        try { return new JSONArray(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ALARMS, "[]")); }
        catch (Exception ignored) { return new JSONArray(); }
    }

    private static JSONObject findAlarm(Context context, String id) {
        if (id == null) return null;
        JSONArray alarms = readAlarms(context);
        for (int i = 0; i < alarms.length(); i++) {
            JSONObject alarm = alarms.optJSONObject(i);
            if (alarm != null && id.equals(alarm.optString("id")) && alarm.optBoolean("enabled", true)) return alarm;
        }
        return null;
    }

    static void scheduleAll(Context context) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (Build.VERSION.SDK_INT >= 31 && !manager.canScheduleExactAlarms()) return;
        JSONArray alarms = readAlarms(context);
        for (int i = 0; i < alarms.length(); i++) {
            JSONObject alarm = alarms.optJSONObject(i);
            if (alarm != null && alarm.optBoolean("enabled", true)) schedule(context, alarm);
        }
    }

    static void schedule(Context context, JSONObject alarm) {
        String id = alarm.optString("id", "");
        String time = alarm.optString("time", "");
        if (id.isEmpty() || !time.matches("\\d{2}:\\d{2}")) return;
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (Build.VERSION.SDK_INT >= 31 && !manager.canScheduleExactAlarms()) return;
        String[] parts = time.split(":");
        Calendar next = Calendar.getInstance();
        next.set(Calendar.HOUR_OF_DAY, Integer.parseInt(parts[0]));
        next.set(Calendar.MINUTE, Integer.parseInt(parts[1]));
        next.set(Calendar.SECOND, 0);
        next.set(Calendar.MILLISECOND, 0);
        if (next.getTimeInMillis() <= System.currentTimeMillis()) next.add(Calendar.DAY_OF_YEAR, 1);
        Intent operationIntent = new Intent(context, DaymarkAlarmReceiver.class).setAction(ACTION_ALARM).putExtra("id", id);
        PendingIntent operation = PendingIntent.getBroadcast(context, id.hashCode(), operationIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent showIntent = new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent show = PendingIntent.getActivity(context, id.hashCode(), showIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        manager.setAlarmClock(new AlarmManager.AlarmClockInfo(next.getTimeInMillis(), show), operation);
    }

    static boolean scheduleSnooze(Context context, String id, int minutes) {
        if (minutes != 5 && minutes != 10 && minutes != 20) return false;
        JSONObject alarm = findAlarm(context, id);
        if (alarm == null) return false;
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (Build.VERSION.SDK_INT >= 31 && !manager.canScheduleExactAlarms()) return false;
        cancelSnooze(context, id);
        Calendar next = Calendar.getInstance();
        next.add(Calendar.MINUTE, minutes);
        Intent operationIntent = new Intent(context, DaymarkAlarmReceiver.class)
            .setAction(ACTION_SNOOZE).putExtra("id", id);
        PendingIntent operation = PendingIntent.getBroadcast(context, snoozeRequestCode(id), operationIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent showIntent = new Intent(context, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent show = PendingIntent.getActivity(context, snoozeRequestCode(id), showIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        manager.setAlarmClock(new AlarmManager.AlarmClockInfo(next.getTimeInMillis(), show), operation);
        return true;
    }

    private static int snoozeRequestCode(String id) { return id.hashCode() ^ 0x5A00A11; }

    private static void cancelSnooze(Context context, String id) {
        if (id == null || id.isEmpty()) return;
        Intent intent = new Intent(context, DaymarkAlarmReceiver.class).setAction(ACTION_SNOOZE).putExtra("id", id);
        PendingIntent operation = PendingIntent.getBroadcast(context, snoozeRequestCode(id), intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        ((AlarmManager) context.getSystemService(Context.ALARM_SERVICE)).cancel(operation);
        operation.cancel();
    }

    private static void cancelAlarm(Context context, String id) {
        if (id == null || id.isEmpty()) return;
        Intent intent = new Intent(context, DaymarkAlarmReceiver.class).setAction(ACTION_ALARM).putExtra("id", id);
        PendingIntent operation = PendingIntent.getBroadcast(context, id.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        ((AlarmManager) context.getSystemService(Context.ALARM_SERVICE)).cancel(operation);
        operation.cancel();
        cancelSnooze(context, id);
    }

    private static void showNotification(Context context, JSONObject alarm) {
        String id = alarm.optString("id", "daymark"), label = alarm.optString("label", "Daily reminder");
        Uri sound = Uri.parse(alarm.optString("soundUri", Settings.System.DEFAULT_ALARM_ALERT_URI.toString()));
        String channelId = "daymark_alarm_" + Math.abs(id.hashCode()) + "_" + Math.abs(sound.toString().hashCode());
        NotificationManager notifications = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && notifications.getNotificationChannel(channelId) == null) {
            NotificationChannel channel = new NotificationChannel(channelId, "Daymark alarms", NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("Daily reminders set in Daymark");
            channel.enableVibration(true);
            channel.setVibrationPattern(new long[]{0, 500, 250, 500});
            channel.setSound(sound, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            notifications.createNotificationChannel(channel);
        }
        Intent open = new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent content = PendingIntent.getActivity(context, id.hashCode(), open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(context, channelId) : new Notification.Builder(context);
        Notification notification = builder.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Daymark reminder").setContentText(label).setCategory(Notification.CATEGORY_ALARM)
            .setPriority(Notification.PRIORITY_MAX).setAutoCancel(true).setContentIntent(content)
            .setVibrate(new long[]{0, 500, 250, 500}).setSound(sound).build();
        notifications.notify(id.hashCode(), notification);
    }
}


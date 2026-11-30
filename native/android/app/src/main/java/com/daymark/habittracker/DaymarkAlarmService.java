package com.daymark.habittracker;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;

import org.json.JSONObject;

public final class DaymarkAlarmService extends Service {
    static final String ACTION_START = "com.daymark.habittracker.START_RINGING_ALARM";
    static final String ACTION_STOP = "com.daymark.habittracker.STOP_RINGING_ALARM";
    static final String ACTION_SNOOZE = "com.daymark.habittracker.SNOOZE_RINGING_ALARM";
    private static final String PREFS = "daymark_daily_alarms";
    private static final String KEY_ACTIVE_ID = "active_alarm_id";
    private static final String KEY_ACTIVE_ALARM = "active_alarm_json";
    private static final String CHANNEL_ID = "daymark_active_alarm";
    private static final int NOTIFICATION_ID = 74121;

    private MediaPlayer player;
    private String activeId = "";
    private static volatile boolean ringing;

    static boolean isRinging() { return ringing; }

    static boolean startRinging(Context context, JSONObject alarm) {
        Intent intent = new Intent(context, DaymarkAlarmService.class)
            .setAction(ACTION_START)
            .putExtra("alarm", alarm.toString());
        try {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent);
            else context.startService(intent);
            return true;
        } catch (RuntimeException error) {
            return false;
        }
    }

    static void stopIfActive(Context context, String id) {
        String active = context.getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_ACTIVE_ID, "");
        if (id != null && id.equals(active)) context.stopService(new Intent(context, DaymarkAlarmService.class));
    }

    @Override public void onCreate() {
        super.onCreate();
        createChannel();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? "" : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            String requestedId = intent.getStringExtra("id");
            if (requestedId == null || requestedId.equals(activeId)) stopRinging();
            return START_NOT_STICKY;
        }
        if (ACTION_SNOOZE.equals(action)) {
            String requestedId = intent.getStringExtra("id");
            int minutes = intent.getIntExtra("minutes", 0);
            if (requestedId != null && requestedId.equals(activeId) &&
                DaymarkAlarmReceiver.scheduleSnooze(this, activeId, minutes)) {
                stopRinging();
            } else {
                updateNotification("Could not snooze · check Alarms & reminders access");
            }
            return START_NOT_STICKY;
        }

        JSONObject alarm = readAlarm(intent);
        if (alarm == null) {
            stopRinging();
            return START_NOT_STICKY;
        }
        activeId = alarm.optString("id", "");
        ringing = true;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(KEY_ACTIVE_ID, activeId)
            .putString(KEY_ACTIVE_ALARM, alarm.toString())
            .apply();
        startAsForeground(alarm, null);
        play(alarm.optString("soundUri", Settings.System.DEFAULT_ALARM_ALERT_URI.toString()), false);
        return START_STICKY;
    }

    private JSONObject readAlarm(Intent intent) {
        try {
            String json = intent == null ? null : intent.getStringExtra("alarm");
            if (json == null || json.isEmpty()) {
                json = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_ACTIVE_ALARM, "");
            }
            return json == null || json.isEmpty() ? null : new JSONObject(json);
        } catch (Exception ignored) {
            return null;
        }
    }

    private void startAsForeground(JSONObject alarm, String message) {
        Notification notification = buildNotification(alarm, message);
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private Notification buildNotification(JSONObject alarm, String message) {
        String label = alarm.optString("label", "Daily reminder");
        Intent open = new Intent(this, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent content = PendingIntent.getActivity(this, NOTIFICATION_ID, open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(this, CHANNEL_ID) : new Notification.Builder(this);
        builder.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Daymark alarm")
            .setContentText(message == null ? label + " · snooze 5, 10 or 20 minutes" : message)
            .setCategory(Notification.CATEGORY_ALARM)
            .setPriority(Notification.PRIORITY_MAX)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setContentIntent(content);
        for (int minutes : new int[]{5, 10, 20}) {
            Intent snoozeIntent = new Intent(this, DaymarkAlarmService.class)
                .setAction(ACTION_SNOOZE).putExtra("id", activeId).putExtra("minutes", minutes);
            PendingIntent snooze = PendingIntent.getService(this, NOTIFICATION_ID + minutes, snoozeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            builder.addAction(new Notification.Action.Builder(android.R.drawable.ic_lock_idle_alarm,
                "Snooze " + minutes + "m", snooze).build());
        }
        if (Build.VERSION.SDK_INT < 26) builder.setVibrate(new long[]{0, 500, 250, 500, 250, 500});
        return builder.build();
    }

    private void updateNotification(String message) {
        JSONObject alarm = readAlarm(null);
        if (alarm == null) return;
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        manager.notify(NOTIFICATION_ID, buildNotification(alarm, message));
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Ringing Daymark alarms", NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("Shown while a Daymark alarm is ringing");
        channel.enableVibration(true);
        channel.setVibrationPattern(new long[]{0, 500, 250, 500, 250, 500});
        channel.setSound(null, null);
        manager.createNotificationChannel(channel);
    }

    private void play(String sound, boolean usingFallback) {
        releasePlayer();
        try {
            MediaPlayer next = new MediaPlayer();
            next.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build());
            Uri uri = Uri.parse(sound);
            next.setDataSource(this, uri);
            next.setLooping(true);
            next.setOnPreparedListener(prepared -> {
                if (prepared == player && !prepared.isPlaying()) prepared.start();
            });
            next.setOnErrorListener((failed, what, extra) -> {
                if (!usingFallback) play(Settings.System.DEFAULT_ALARM_ALERT_URI.toString(), true);
                return true;
            });
            player = next;
            next.prepareAsync();
        } catch (Exception error) {
            releasePlayer();
            if (!usingFallback) play(Settings.System.DEFAULT_ALARM_ALERT_URI.toString(), true);
        }
    }

    private void releasePlayer() {
        if (player == null) return;
        try { if (player.isPlaying()) player.stop(); } catch (Exception ignored) {}
        try { player.reset(); player.release(); } catch (Exception ignored) {}
        player = null;
    }

    private void stopRinging() {
        releasePlayer();
        ringing = false;
        stopForeground(true);
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .remove(KEY_ACTIVE_ID).remove(KEY_ACTIVE_ALARM).apply();
        stopSelf();
    }

    @Override public void onDestroy() {
        releasePlayer();
        ringing = false;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .remove(KEY_ACTIVE_ID).remove(KEY_ACTIVE_ALARM).apply();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}


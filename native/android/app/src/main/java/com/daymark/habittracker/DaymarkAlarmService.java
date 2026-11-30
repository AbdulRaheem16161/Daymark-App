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
    private static final String PREFS = "daymark_daily_alarms";
    private static final String KEY_ACTIVE_ID = "active_alarm_id";
    private static final String KEY_ACTIVE_ALARM = "active_alarm_json";
    private static final String CHANNEL_ID = "daymark_active_alarm";
    private static final int NOTIFICATION_ID = 74121;

    private MediaPlayer player;
    private String activeId = "";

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

        JSONObject alarm = readAlarm(intent);
        if (alarm == null) {
            stopRinging();
            return START_NOT_STICKY;
        }
        activeId = alarm.optString("id", "");
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(KEY_ACTIVE_ID, activeId)
            .putString(KEY_ACTIVE_ALARM, alarm.toString())
            .apply();
        startAsForeground(alarm);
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

    private void startAsForeground(JSONObject alarm) {
        Notification notification = buildNotification(alarm);
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private Notification buildNotification(JSONObject alarm) {
        String label = alarm.optString("label", "Daily reminder");
        Intent open = new Intent(this, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent content = PendingIntent.getActivity(this, NOTIFICATION_ID, open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stopIntent = new Intent(this, DaymarkAlarmService.class)
            .setAction(ACTION_STOP).putExtra("id", activeId);
        PendingIntent stop = PendingIntent.getService(this, NOTIFICATION_ID, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(this, CHANNEL_ID) : new Notification.Builder(this);
        builder.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Daymark alarm")
            .setContentText(label + " · tap Stop to silence")
            .setCategory(Notification.CATEGORY_ALARM)
            .setPriority(Notification.PRIORITY_MAX)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setContentIntent(content)
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_pause, "Stop", stop).build());
        if (Build.VERSION.SDK_INT < 26) builder.setVibrate(new long[]{0, 500, 250, 500, 250, 500});
        return builder.build();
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
        stopForeground(true);
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .remove(KEY_ACTIVE_ID).remove(KEY_ACTIVE_ALARM).apply();
        stopSelf();
    }

    @Override public void onDestroy() {
        releasePlayer();
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .remove(KEY_ACTIVE_ID).remove(KEY_ACTIVE_ALARM).apply();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}


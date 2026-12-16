package com.example.virtualgps;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

import java.util.Locale;

/**
 * 前台服务：在应用界面退出、锁屏后继续按秒推送测试坐标。
 * 走 Android 官方测试位置接口，保留系统模拟标记，不注入第三方应用。
 */
public class MockLocationService extends Service {
    public static final String ACTION_START = "com.example.virtualgps.START";
    public static final String ACTION_UPDATE = "com.example.virtualgps.UPDATE";
    public static final String ACTION_STOP = "com.example.virtualgps.STOP";

    public static final String EXTRA_LAT = "lat";
    public static final String EXTRA_LON = "lon";
    public static final String EXTRA_ACC = "acc";
    public static final String EXTRA_SPEED = "speed";
    public static final String EXTRA_BEARING = "bearing";

    private static final int NOTIF_ID = 1001;
    private static final String CH_ID = "mock_gps_service";

    public static volatile boolean active = false;

    private LocationManager lm;
    private Handler handler;
    private boolean running = false;

    private double lat = 39.9042;
    private double lon = 116.4074;
    private float accuracy = 5f;
    private float speed = 0f;
    private float bearing = 0f;

    private PowerManager.WakeLock wakeLock;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (!running) return;
            pushLocation();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        handler = new Handler(Looper.getMainLooper());
        LogStore.get().attach(this);

        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mockgps:wakelock");
        wakeLock.acquire();

        createChannel();
        LogStore.get().log("Service", "前台服务已创建");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START;

        if (ACTION_STOP.equals(action)) {
            stopSimulation();
            return START_NOT_STICKY;
        }

        if (intent != null) {
            lat = intent.getDoubleExtra(EXTRA_LAT, lat);
            lon = intent.getDoubleExtra(EXTRA_LON, lon);
            accuracy = intent.getFloatExtra(EXTRA_ACC, accuracy);
            speed = intent.getFloatExtra(EXTRA_SPEED, speed);
            bearing = intent.getFloatExtra(EXTRA_BEARING, bearing);
        }

        if (ACTION_UPDATE.equals(action)) {
            if (running) pushLocation();
            return START_STICKY;
        }

        startAsForeground();
        try {
            try { lm.removeTestProvider(LocationManager.GPS_PROVIDER); } catch (Exception ignored) {}
            lm.addTestProvider(LocationManager.GPS_PROVIDER, false, false, false, false,
                    true, true, true, 1, 1);
            lm.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true);
            running = true;
            active = true;
            LogStore.get().log("Service", "模拟启动：" +
                    String.format(Locale.US, "%.6f, %.6f 精度 %.1fm", lat, lon, accuracy));
            pushLocation();
            handler.postDelayed(ticker, 1000);
        } catch (SecurityException e) {
            LogStore.get().log("Service", "权限被拒：" + e.getMessage());
            stopSimulation();
        } catch (Exception e) {
            LogStore.get().log("Service", "启动失败：" + e.getClass().getSimpleName() + " " + e.getMessage());
            stopSimulation();
        }
        return START_STICKY;
    }

    private void pushLocation() {
        try {
            Location loc = new Location(LocationManager.GPS_PROVIDER);
            loc.setLatitude(lat);
            loc.setLongitude(lon);
            loc.setAccuracy(accuracy);
            loc.setTime(System.currentTimeMillis());
            loc.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
            loc.setSpeed(speed);
            loc.setBearing(bearing);
            loc.setAltitude(0);
            lm.setTestProviderLocation(LocationManager.GPS_PROVIDER, loc);
            updateNotification();
        } catch (Exception e) {
            LogStore.get().log("Service", "推送失败：" + e.getClass().getSimpleName() + " " + e.getMessage());
            stopSimulation();
        }
    }

    private void startAsForeground() {
        Notification n = buildNotification("虚拟 GPS 助手运行中");
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CH_ID, "虚拟 GPS 服务",
                    NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("模拟位置前台运行通知");
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification(String title) {
        Intent stopIntent = new Intent(this, MockLocationService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 0, stopIntent, PendingIntent.FLAG_IMMUTABLE);

        String body = running
                ? String.format(Locale.US, "坐标 %.6f, %.6f 每秒更新", lat, lon)
                : "服务已就绪";

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, CH_ID);
        } else {
            b = new Notification.Builder(this);
        }
        b.setContentTitle(title)
                .setContentText(body)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setOngoing(true)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "停止模拟", stopPi);
        return b.build();
    }

    private void updateNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_ID, buildNotification("虚拟 GPS 助手运行中"));
    }

    private void stopSimulation() {
        running = false;
        active = false;
        if (handler != null) handler.removeCallbacks(ticker);
        try { lm.setTestProviderEnabled(LocationManager.GPS_PROVIDER, false); } catch (Exception ignored) {}
        try { lm.removeTestProvider(LocationManager.GPS_PROVIDER); } catch (Exception ignored) {}
        LogStore.get().log("Service", "模拟已停止，测试位置已清理");
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        stopForeground(true);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        if (running) stopSimulation();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}

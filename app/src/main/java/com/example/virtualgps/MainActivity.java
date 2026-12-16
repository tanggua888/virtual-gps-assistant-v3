package com.example.virtualgps;

import android.app.Activity;
import android.app.AppOpsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.provider.Settings;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

public class MainActivity extends Activity {
    private WebView map;
    private EditText latBox, lonBox, accuracyBox, speedBox, bearingBox;
    private TextView status, logView;
    private Button startButton;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            renderLog();
            syncServiceState();
            ui.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LogStore.get().attach(this);
        buildUi();

        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{
                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
        }
        ui.postDelayed(refresh, 1000);
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(12, 8, 12, 8);
        page.setBackgroundColor(Color.WHITE);
        scroll.addView(page);

        TextView heading = new TextView(this);
        heading.setText("虚拟 GPS 助手 3.0（后台持续定位）");
        heading.setTextSize(20);
        heading.setTextColor(Color.BLACK);
        heading.setPadding(4, 4, 4, 8);
        page.addView(heading);

        status = new TextView(this);
        status.setText("状态：未启动。请先在开发者选项中选择本应用为模拟位置信息应用。");
        status.setTextColor(Color.DKGRAY);
        status.setPadding(4, 4, 4, 8);
        page.addView(status);

        map = new WebView(this);
        map.getSettings().setJavaScriptEnabled(true);
        map.getSettings().setDomStorageEnabled(true);
        map.setWebChromeClient(new WebChromeClient());
        map.setWebViewClient(new WebViewClient());
        map.addJavascriptInterface(new MapBridge(), "AndroidMap");
        page.addView(map, new LinearLayout.LayoutParams(-1, 330));
        map.loadUrl("file:///android_asset/map.html");

        LinearLayout coords = new LinearLayout(this);
        coords.setOrientation(LinearLayout.HORIZONTAL);
        latBox = field("纬度", "39.9042");
        lonBox = field("经度", "116.4074");
        coords.addView(latBox, new LinearLayout.LayoutParams(0, -2, 1));
        coords.addView(lonBox, new LinearLayout.LayoutParams(0, -2, 1));
        page.addView(coords);

        LinearLayout params = new LinearLayout(this);
        params.setOrientation(LinearLayout.HORIZONTAL);
        accuracyBox = field("精度(m)", "5");
        speedBox = field("速度(m/s)", "0");
        bearingBox = field("方向(°)", "0");
        params.addView(accuracyBox, new LinearLayout.LayoutParams(0, -2, 1));
        params.addView(speedBox, new LinearLayout.LayoutParams(0, -2, 1));
        params.addView(bearingBox, new LinearLayout.LayoutParams(0, -2, 1));
        page.addView(params);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);

        Button apply = new Button(this);
        apply.setText("应用坐标");
        apply.setOnClickListener(v -> applyCoords());
        actions.addView(apply, new LinearLayout.LayoutParams(0, -2, 1));

        startButton = new Button(this);
        startButton.setText("开始模拟");
        startButton.setOnClickListener(v -> toggleSimulation());
        actions.addView(startButton, new LinearLayout.LayoutParams(0, -2, 1));

        Button dev = new Button(this);
        dev.setText("开发者设置");
        dev.setOnClickListener(v -> {
            try { startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)); }
            catch (Exception e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
        });
        actions.addView(dev, new LinearLayout.LayoutParams(0, -2, 1));
        page.addView(actions);

        TextView logLabel = new TextView(this);
        logLabel.setText("运行状态与异常日志");
        logLabel.setTextSize(12);
        logLabel.setPadding(4, 10, 4, 4);
        page.addView(logLabel);

        logView = new TextView(this);
        logView.setTextSize(12);
        logView.setPadding(8, 8, 8, 8);
        logView.setBackgroundColor(0xFFF2F4F7);
        logView.setMinLines(6);
        page.addView(logView);

        TextView note = new TextView(this);
        note.setText("仅用于自有或获授权设备测试。模拟位置带系统标记，第三方应用可能拒绝使用；本工具不隐藏标记、不绕过风控或到场校验。");
        note.setTextSize(11);
        note.setTextColor(Color.GRAY);
        note.setPadding(4, 10, 4, 4);
        page.addView(note);

        setContentView(scroll);
    }

    private EditText field(String hint, String value) {
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setText(value);
        e.setTextSize(13);
        e.setHint(hint);
        e.setInputType(8194 | 4096);
        return e;
    }

    private boolean mockAllowed() {
        try {
            AppOpsManager ops = (AppOpsManager) getSystemService(Context.APP_OPS_SERVICE);
            int mode = ops.checkOpNoThrow("android:mock_location", Process.myUid(), getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean readFields(double[] out) {
        try {
            double a = Double.parseDouble(latBox.getText().toString().trim());
            double o = Double.parseDouble(lonBox.getText().toString().trim());
            float acc = Float.parseFloat(accuracyBox.getText().toString().trim());
            float spd = Float.parseFloat(speedBox.getText().toString().trim());
            float brg = Float.parseFloat(bearingBox.getText().toString().trim());
            if (a < -90 || a > 90 || o < -180 || o > 180 || acc <= 0 || spd < 0) throw new Exception();
            out[0] = a; out[1] = o; out[2] = acc; out[3] = spd; out[4] = brg;
            return true;
        } catch (Exception e) {
            status.setText("输入无效：请检查经纬度、精度和速度。");
            return false;
        }
    }

    private void putExtras(Intent i, double[] p) {
        i.putExtra(MockLocationService.EXTRA_LAT, p[0]);
        i.putExtra(MockLocationService.EXTRA_LON, p[1]);
        i.putExtra(MockLocationService.EXTRA_ACC, (float) p[2]);
        i.putExtra(MockLocationService.EXTRA_SPEED, (float) p[3]);
        i.putExtra(MockLocationService.EXTRA_BEARING, (float) p[4]);
    }

    private void toggleSimulation() {
        if (MockLocationService.active) {
            Intent stop = new Intent(this, MockLocationService.class);
            stop.setAction(MockLocationService.ACTION_STOP);
            startService(stop);
            status.setText("已请求停止模拟，正在清理测试位置。");
            return;
        }

        double[] p = new double[5];
        if (!readFields(p)) return;

        if (!mockAllowed()) {
            status.setText("尚未获得模拟位置授权：开发者选项 → 选择模拟位置信息应用 → 虚拟 GPS 助手。");
            LogStore.get().log("UI", "未检测到模拟位置授权，启动取消");
            return;
        }

        Intent i = new Intent(this, MockLocationService.class);
        i.setAction(MockLocationService.ACTION_START);
        putExtras(i, p);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
        status.setText("模拟已在前台服务中启动，退出界面后继续运行。");
    }

    private void applyCoords() {
        double[] p = new double[5];
        if (!readFields(p)) return;
        Intent i = new Intent(this, MockLocationService.class);
        i.setAction(MockLocationService.ACTION_UPDATE);
        putExtras(i, p);
        startService(i);
        status.setText(String.format(Locale.US, "坐标已应用：%.6f, %.6f", p[0], p[1]));
        map.evaluateJavascript("setPin(" + p[0] + "," + p[1] + ")", null);
    }

    private void syncServiceState() {
        if (MockLocationService.active) {
            startButton.setText("停止模拟");
        } else {
            startButton.setText("开始模拟");
        }
    }

    private void renderLog() {
        StringBuilder sb = new StringBuilder();
        for (String line : LogStore.get().lines()) {
            sb.append(line).append("\n");
        }
        logView.setText(sb.length() == 0 ? "暂无日志。" : sb.toString().trim());
    }

    private class MapBridge {
        @JavascriptInterface
        public void selectPoint(double a, double b) {
            runOnUiThread(() -> {
                latBox.setText(String.format(Locale.US, "%.6f", a));
                lonBox.setText(String.format(Locale.US, "%.6f", b));
                status.setText(String.format(Locale.US, "地图选点：%.6f, %.6f", a, b));
            });
        }
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacks(refresh);
        if (map != null) { map.destroy(); map = null; }
        super.onDestroy();
    }
}

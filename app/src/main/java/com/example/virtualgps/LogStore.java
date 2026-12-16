package com.example.virtualgps;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 运行状态与异常日志的内存记录，附带持久化最近一条。
 * 仅用于自有或获授权设备的测试诊断。
 */
public class LogStore {
    private static final int MAX_LINES = 200;
    private static LogStore instance;

    private final List<String> lines = new ArrayList<>();
    private final Object lock = new Object();
    private SharedPreferences prefs;

    private LogStore() {}

    public static synchronized LogStore get() {
        if (instance == null) instance = new LogStore();
        return instance;
    }

    public void attach(Context ctx) {
        if (prefs == null) {
            prefs = ctx.getSharedPreferences("mock_log", Context.MODE_PRIVATE);
        }
    }

    public void log(String tag, String msg) {
        String ts = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        String line = "[" + ts + "] " + tag + " " + msg;
        synchronized (lock) {
            lines.add(line);
            while (lines.size() > MAX_LINES) lines.remove(0);
        }
        if (prefs != null) prefs.edit().putString("last", line).apply();
    }

    public List<String> lines() {
        synchronized (lock) {
            return new ArrayList<>(lines);
        }
    }

    public void clear() {
        synchronized (lock) {
            lines.clear();
        }
    }
}

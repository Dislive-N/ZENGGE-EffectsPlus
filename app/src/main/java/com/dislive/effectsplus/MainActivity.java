package com.dislive.effectsplus;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class MainActivity extends Activity {
    private final int[] palette = new int[] {
            Color.BLUE, Color.GREEN, Color.RED, 0xFFFF8800
    };
    private TextView scanStatus;
    private BluetoothLeScanner scanner;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Set<String> foundDevices = new LinkedHashSet<>();

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(22, 24, 22, 20);
        root.setBackgroundColor(Color.rgb(16, 21, 29));

        root.addView(label("ZENGGE Effects+", 26, Color.WHITE));
        root.addView(label("Дополнительные эффекты LED", 14, 0xFF9EADBD));

        LinearLayout preview = new LinearLayout(this);
        preview.setOrientation(LinearLayout.HORIZONTAL);
        preview.setGravity(Gravity.CENTER);
        preview.setPadding(0, 26, 0, 26);
        for (int i = 0; i < 24; i++) {
            View led = new View(this);
            led.setBackgroundColor(palette[(i / 2) % palette.length]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 30, 1f);
            lp.setMargins(2, 0, 2, 0);
            preview.addView(led, lp);
        }
        root.addView(preview);

        root.addView(label("Режим эффекта", 14, Color.WHITE));
        Spinner modes = new Spinner(this);
        String[] modeNames = {
                "Цветные группы", "Синхронное мерцание", "Независимые группы",
                "Попеременное включение", "Шахматное мерцание",
                "Случайные вспышки", "Пульсация"
        };
        modes.setAdapter(new ArrayAdapter<String>(
                this, android.R.layout.simple_spinner_dropdown_item, modeNames));
        root.addView(modes);

        root.addView(slider("Ширина группы", 1, 12, 2));
        root.addView(slider("Промежуток", 0, 10, 0));
        root.addView(slider("Скорость", 1, 100, 50));
        root.addView(slider("Яркость", 1, 100, 100));

        Button scan = new Button(this);
        scan.setText("Найти BLE-контроллер");
        scan.setOnClickListener(v -> startBleScan());
        root.addView(scan);

        scanStatus = label("Контроллер не подключён. Пока доступен предпросмотр.",
                13, 0xFFB7C4D2);
        root.addView(scanStatus);
        root.addView(label(
                "Важно: команды управления лентой пока не отправляются. " +
                "Сначала нужно подтвердить BLE-протокол именно контроллера 3F54.",
                12, 0xFFFFC078));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
    }

    private TextView label(String text, int size, int color) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setPadding(0, 8, 0, 8);
        return view;
    }

    private View slider(String title, int min, int max, int initial) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, 6, 0, 4);
        box.addView(label(title, 14, Color.WHITE));
        SeekBar bar = new SeekBar(this);
        bar.setMax(max - min);
        bar.setProgress(initial - min);
        box.addView(bar);
        return box;
    }

    private void startBleScan() {
        BluetoothManager manager =
                (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = manager != null ? manager.getAdapter() : null;
        if (adapter == null || !adapter.isEnabled()) {
            scanStatus.setText("Включи Bluetooth на телефоне.");
            return;
        }

        if (Build.VERSION.SDK_INT >= 31) {
            List<String> missing = new ArrayList<>();
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)
                    != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.BLUETOOTH_SCAN);
            }
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                    != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.BLUETOOTH_CONNECT);
            }
            if (!missing.isEmpty()) {
                requestPermissions(missing.toArray(new String[0]), 77);
                return;
            }
        } else if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 77);
            return;
        }

        scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) {
            scanStatus.setText("BLE-сканирование недоступно на этом телефоне.");
            return;
        }

        foundDevices.clear();
        scanStatus.setText("Поиск устройств…");
        try {
            scanner.startScan(scanCallback);
            handler.postDelayed(() -> {
                try {
                    if (scanner != null) scanner.stopScan(scanCallback);
                } catch (SecurityException ignored) { }
                if (foundDevices.isEmpty()) {
                    scanStatus.setText(
                            "Устройства не найдены. Поднеси контроллер ближе и повтори поиск.");
                } else {
                    StringBuilder text = new StringBuilder("Найдено:\n");
                    for (String item : foundDevices) text.append(item).append("\n");
                    scanStatus.setText(text.toString());
                }
            }, 10000);
        } catch (SecurityException e) {
            scanStatus.setText("Нет разрешения Bluetooth: " + e.getMessage());
        }
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            try {
                String name = result.getDevice().getName();
                if (name == null || name.trim().isEmpty()) name = "Без имени";
                foundDevices.add(name + " — " + result.getDevice().getAddress()
                        + " (RSSI " + result.getRssi() + ")");
                scanStatus.setText("Найдено устройств: " + foundDevices.size());
            } catch (SecurityException ignored) { }
        }
    };

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 77 && grantResults.length > 0) {
            boolean granted = true;
            for (int result : grantResults) {
                if (result != PackageManager.PERMISSION_GRANTED) granted = false;
            }
            if (granted) startBleScan();
            else if (scanStatus != null) scanStatus.setText(
                    "Разрешение Bluetooth не выдано.");
        }
    }

    @Override
    protected void onDestroy() {
        try {
            if (scanner != null) scanner.stopScan(scanCallback);
        } catch (SecurityException ignored) { }
        super.onDestroy();
    }
}

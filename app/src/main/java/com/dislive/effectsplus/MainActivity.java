package com.dislive.effectsplus;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothStatusCodes;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public class MainActivity extends Activity {
    private static final int BG = 0xFF111116;
    private static final int PANEL = 0xFF1B1B22;
    private static final int ROW = 0xFF17171D;
    private static final int BLUE = 0xFF2196F3;
    private static final int TEXT = 0xFFF5F5F7;
    private static final int MUTED = 0xFFB4B4BC;
    private static final int DIVIDER = 0xFF303038;
    private static final String TARGET_MAC = "0865F0BE3F54";
    private static final String TARGET_NAME = "Контроллер 3F54";
    private static final int REQUEST_BLUETOOTH = 77;
    // UUIDs verified against the original ZENGGE 1.5.7 BLE code.
    private static final UUID ZENGGE_SERVICE_UUID = UUID.fromString("0000ffff-0000-1000-8000-00805f9b34fb");
    private static final UUID ZENGGE_WRITE_UUID = UUID.fromString("0000ff01-0000-1000-8000-00805f9b34fb");
    private static final UUID ZENGGE_READ_UUID = UUID.fromString("0000ff02-0000-1000-8000-00805f9b34fb");
    private static final long SCAN_DURATION_MS = 25000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, String> foundDevices = new LinkedHashMap<>();
    private BluetoothLeScanner scanner;
    private BluetoothDevice targetDevice;
    private BluetoothGatt bluetoothGatt;
    private boolean connecting = false;
    private boolean gattConnected = false;
    private boolean connectAfterPermission = false;
    private boolean connectKnownMacAfterPermission = false;
    private boolean scanning = false;
    private boolean targetFound = false;
    private BluetoothGattCharacteristic writeCharacteristic;
    private final List<byte[]> pendingBleFrames = new ArrayList<>();
    private boolean commandWritePending = false;
    private byte[] activeWriteFrame;
    private int transportSequence = 1;
    private int selectedEffectId = -1;
    private int effectSpeed = 50;
    private int effectBrightness = 100;
    private TextView effectStatus;

    private LinearLayout content;
    private LinearLayout tabs;
    private TextView statusTitle;
    private TextView statusSubtitle;
    private TextView resultList;
    private Button scanButton;
    private int selectedTab = 2;

    private final Runnable stopScanTask = new Runnable() {
        @Override public void run() {
            stopBleScan();
            if (targetFound) {
                setConnectionStatus("Контроллер найден", "MAC совпадает с устройством 3F54", true);
            } else if (foundDevices.isEmpty()) {
                setConnectionStatus("Устройства не обнаружены",
                        "Проверь питание контроллера и повтори поиск рядом с ним.", false);
            } else {
                setConnectionStatus("Контроллер 3F54 пока не найден",
                        "Ниже показаны все BLE-устройства поблизости. Ищи адрес 08:65:F0:BE:3F:54.", false);
            }
            updateResultList();
            updateDeviceButton();
        }
    };

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(Color.BLACK);
        getWindow().getDecorView().setSystemUiVisibility(0);
        buildShell();
        showTab(2);
    }

    private void buildShell() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(20), dp(12), dp(20), dp(8));
        toolbar.setOrientation(LinearLayout.VERTICAL);

        TextView title = text("ZENGGE", 25, TEXT, true);
        toolbar.addView(title);
        TextView subtitle = text("EFFECTS+", 11, BLUE, true);
        subtitle.setLetterSpacing(0.18f);
        toolbar.addView(subtitle);
        root.addView(toolbar);

        tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(dp(12), dp(4), dp(12), dp(8));
        root.addView(tabs);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(8), dp(18), dp(28));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        rebuildTabs();
    }

    private void rebuildTabs() {
        tabs.removeAllViews();
        String[] names = {"Цвет", "DIY", "Устройство"};
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            TextView tab = text(names[i], 14, selectedTab == i ? BLUE : MUTED, selectedTab == i);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(8), dp(12), dp(8), dp(12));
            if (selectedTab == i) {
                GradientDrawable bg = rounded(0x222196F3, 10, 0x662196F3);
                tab.setBackground(bg);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(3), 0, dp(3), 0);
            tabs.addView(tab, lp);
            tab.setOnClickListener(v -> showTab(index));
        }
    }

    private void showTab(int index) {
        selectedTab = index;
        rebuildTabs();
        content.removeAllViews();
        if (index == 0) showColorPage();
        else if (index == 1) showDiyPage();
        else showDevicePage();
    }

    private void showDevicePage() {
        addSection("Информация об устройстве");
        LinearLayout statusCard = card();
        LinearLayout statusLine = new LinearLayout(this);
        statusLine.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(this);
        dot.setBackground(rounded(targetFound ? 0xFF35C77A : 0xFFFFB74D, 50, Color.TRANSPARENT));
        statusLine.addView(dot, new LinearLayout.LayoutParams(dp(10), dp(10)));
        LinearLayout statusText = new LinearLayout(this);
        statusText.setOrientation(LinearLayout.VERTICAL);
        statusText.setPadding(dp(12), 0, 0, 0);
        statusTitle = text("Контроллер не подключён", 16, TEXT, true);
        statusSubtitle = text("Найди устройство по Bluetooth LE", 13, MUTED, false);
        statusText.addView(statusTitle);
        statusText.addView(statusSubtitle);
        statusLine.addView(statusText, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        statusCard.addView(statusLine);
        content.addView(statusCard);

        addSection("Основная информация");
        LinearLayout infoCard = card();
        addInfoRow(infoCard, "Имя", TARGET_NAME);
        addDivider(infoCard);
        addInfoRow(infoCard, "Версия прошивки", "80.00AD.1F.0D,V10");
        addDivider(infoCard);
        addInfoRow(infoCard, "MAC-адрес", "08:65:F0:BE:3F:54");
        content.addView(infoCard);

        addSection("Подключение");
        scanButton = primaryButton(deviceActionText());
        scanButton.setOnClickListener(v -> {
            if (scanning) {
                stopBleScan();
            } else if (connecting || gattConnected) {
                disconnectGatt();
            } else if (targetFound && targetDevice != null) {
                connectToTarget();
            } else {
                beginBleScan();
            }
        });
        content.addView(scanButton, fullWidthParams(dp(52)));

        Button knownMacButton = primaryButton("Подключиться по MAC контроллера");
        knownMacButton.setOnClickListener(v -> connectKnownMacAction());
        content.addView(knownMacButton, fullWidthParams(dp(52)));

        TextView scanHint = text("Поиск идёт до 25 секунд. Приложение показывает все найденные BLE-устройства, даже если у них нет имени. Если поиск не видит контроллер, попробуй подключение по его сохранённому MAC.", 12, MUTED, false);
        scanHint.setPadding(dp(2), dp(8), dp(2), dp(8));
        content.addView(scanHint);

        LinearLayout results = card();
        addInfoRow(results, "Результаты поиска", "Устройства появятся здесь");
        resultList = text("", 13, MUTED, false);
        resultList.setPadding(dp(2), dp(8), dp(2), dp(2));
        results.addView(resultList);
        content.addView(results);

        TextView note = text("Если контроллер не появляется: включи питание ленты, поднеси телефон ближе и временно закрой оригинальное приложение ZENGGE. На Android 6–11 также должна быть включена геолокация.", 12, 0xFFFFC078, false);
        note.setPadding(dp(2), dp(12), dp(2), dp(4));
        content.addView(note);
    }

    private void showColorPage() {
        addSection("Цвет и яркость");
        LinearLayout card = card();
        TextView previewLabel = text("Предпросмотр ленты", 15, TEXT, true);
        card.addView(previewLabel);
        LinearLayout strip = new LinearLayout(this);
        strip.setGravity(Gravity.CENTER);
        strip.setPadding(0, dp(22), 0, dp(22));
        int[] colors = {0xFF1769FF, 0xFF19C66A, 0xFFFF3030, 0xFFFF8A00};
        for (int i = 0; i < 24; i++) {
            View led = new View(this);
            led.setBackground(rounded(colors[(i / 2) % colors.length], 4, Color.TRANSPARENT));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(26), 1f);
            lp.setMargins(dp(2), 0, dp(2), 0);
            strip.addView(led, lp);
        }
        card.addView(strip);
        addDivider(card);
        addSlider(card, "Яркость", 100, 100, "%");
        content.addView(card);

        addSection("Быстрые цвета");
        LinearLayout swatches = card();
        int[] swatchColors = {Color.WHITE, 0xFFFF3030, 0xFFFF8A00, 0xFFFFD600,
                0xFF20C66A, 0xFF168BFF, 0xFF8A3FFC, 0xFFFF4FC3};
        LinearLayout swatchRow = new LinearLayout(this);
        swatchRow.setGravity(Gravity.CENTER);
        for (int c : swatchColors) {
            View circle = new View(this);
            circle.setBackground(rounded(c, 50, 0xFF55555D));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(34), 1f);
            lp.setMargins(dp(3), dp(6), dp(3), dp(6));
            swatchRow.addView(circle, lp);
        }
        swatches.addView(swatchRow);
        content.addView(swatches);
        TextView hint = text("Это пока визуальный экран: команды изменения цвета на контроллер ещё не отправляются.", 12, 0xFFFFC078, false);
        hint.setPadding(dp(2), dp(10), dp(2), dp(4));
        content.addView(hint);
    }

    private void showDiyPage() {
        addSection("DIY — эффекты контроллера");
        TextView intro = text(
                "Нажми на эффект — команда отправится на ленту. Скорость и яркость можно менять ниже. " +
                "Первые 18 номеров входят в стандартный диапазон встроенных эффектов; последние 5 — дополнительные номера, их поддержку нужно проверить на этом контроллере.",
                12, MUTED, false);
        intro.setPadding(dp(2), 0, dp(2), dp(12));
        content.addView(intro);

        LinearLayout settings = card();
        settings.addView(text("Параметры эффекта", 15, TEXT, true));
        addEffectSlider(settings, "Скорость", 50, true);
        addEffectSlider(settings, "Яркость", 100, false);
        effectStatus = text(
                gattConnected && writeCharacteristic != null
                        ? "Контроллер готов принимать команды."
                        : "Сначала подключись к контроллеру во вкладке «Устройство».",
                12, gattConnected && writeCharacteristic != null ? 0xFF35C77A : 0xFFFFC078, false);
        effectStatus.setPadding(0, dp(8), 0, dp(2));
        settings.addView(effectStatus);
        content.addView(settings);

        String[] modes = {
                "Волна", "Метеор", "Стример", "Строительные блоки",
                "Проточная вода", "Гнаться", "Скачки", "Цикл",
                "Дышать", "Прыжок", "Строб", "Звёзды мерцают",
                "Звёзды подмигивают", "Предупреждение", "Столкновение",
                "Фейерверк", "Комета", "Градиентный метеор", "Вулкан",
                "Сверхсветовая", "Радужный мост", "Градиент наложения",
                "Статический градиент"
        };

        addSection("Выбери режим");
        LinearLayout list = card();
        for (int i = 0; i < modes.length; i++) {
            final int effectId = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setPadding(dp(4), dp(10), dp(4), dp(10));
            item.addView(text(modes[i], 15, TEXT, true));
            item.addView(text(effectId >= 18
                    ? "Дополнительный ID " + effectId + " · экспериментальный"
                    : "Эффект " + effectId, 11,
                    effectId >= 18 ? 0xFFFFC078 : MUTED, false));
            item.setOnClickListener(v -> {
                selectedEffectId = effectId;
                for (int j = 0; j < list.getChildCount(); j++) {
                    View child = list.getChildAt(j);
                    if (child instanceof LinearLayout) {
                        child.setBackgroundColor(child == item ? 0x332196F3 : Color.TRANSPARENT);
                    }
                }
                applySelectedEffect();
            });
            list.addView(item);
            if (i < modes.length - 1) addDivider(list);
        }
        content.addView(list);

        Button sendAgain = primaryButton("Повторить выбранный эффект");
        sendAgain.setOnClickListener(v -> applySelectedEffect());
        content.addView(sendAgain, fullWidthParams(dp(50)));
    }

    private void addEffectSlider(LinearLayout parent, String labelText, int initial, boolean speed) {
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = text(labelText, 14, TEXT, false);
        TextView value = text(initial + "%", 13, MUTED, true);
        header.addView(label, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(value);
        parent.addView(header);

        SeekBar seek = new SeekBar(this);
        seek.setMax(100);
        seek.setProgress(initial);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                value.setText(progress + "%");
                if (speed) effectSpeed = progress;
                else effectBrightness = progress;
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                if (selectedEffectId >= 0) applySelectedEffect();
            }
        });
        parent.addView(seek);
    }

    private void applySelectedEffect() {
        if (selectedEffectId < 0) {
            setEffectStatus("Сначала выбери эффект.", false);
            return;
        }
        if (!gattConnected || bluetoothGatt == null || writeCharacteristic == null) {
            setEffectStatus("Нет готового BLE-подключения. Открой вкладку «Устройство» и подключись.", false);
            return;
        }

        // ZG BLE UpperTransport command 0x0A wrapping the E0/02 effect payload.
        byte[] payload = new byte[] {
                (byte) 0xE0, 0x02, 0x00, (byte) selectedEffectId,
                (byte) effectSpeed, (byte) effectBrightness
        };
        pendingBleFrames.add(encodeUpperTransport(payload));
        setEffectStatus("Отправляю эффект " + selectedEffectId + " · скорость " +
                effectSpeed + "% · яркость " + effectBrightness + "%…", true);
        drainBleCommandQueue();
    }

    private byte[] encodeUpperTransport(byte[] payload) {
        byte[] body = new byte[payload.length + 1];
        body[0] = 0x0A;
        System.arraycopy(payload, 0, body, 1, payload.length);

        byte[] packet = new byte[7 + body.length];
        packet[0] = 0x00;
        packet[1] = (byte) (transportSequence & 0xFF);
        transportSequence = (transportSequence + 1) & 0xFF;
        packet[2] = (byte) 0x80;
        packet[3] = 0x00;
        packet[4] = (byte) ((payload.length >>> 8) & 0xFF);
        packet[5] = (byte) (payload.length & 0xFF);
        packet[6] = (byte) body.length;
        System.arraycopy(body, 0, packet, 7, body.length);
        return packet;
    }

    private void drainBleCommandQueue() {
        if (commandWritePending || pendingBleFrames.isEmpty() || !gattConnected
                || bluetoothGatt == null || writeCharacteristic == null) return;

        byte[] frame = pendingBleFrames.remove(0);
        int properties = writeCharacteristic.getProperties();
        int writeType = (properties & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
                ? BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                : BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
        if ((properties & (BluetoothGattCharacteristic.PROPERTY_WRITE
                | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) == 0) {
            setEffectStatus("FF01 не поддерживает запись команд.", false);
            pendingBleFrames.clear();
            return;
        }

        activeWriteFrame = frame;
        boolean started;
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                int result = bluetoothGatt.writeCharacteristic(writeCharacteristic, frame, writeType);
                started = result == BluetoothStatusCodes.SUCCESS;
            } else {
                writeCharacteristic.setWriteType(writeType);
                writeCharacteristic.setValue(frame);
                started = bluetoothGatt.writeCharacteristic(writeCharacteristic);
            }
        } catch (SecurityException e) {
            started = false;
            setEffectStatus("Нет разрешения Bluetooth для отправки команды.", false);
        } catch (Exception e) {
            started = false;
            setEffectStatus("Ошибка отправки: " + safeMessage(e), false);
        }

        if (!started) {
            activeWriteFrame = null;
            commandWritePending = false;
            setEffectStatus("Android не принял BLE-команду. Повтори отправку.", false);
            return;
        }

        commandWritePending = true;
        if (writeType == BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) {
            handler.postDelayed(() -> {
                if (commandWritePending && activeWriteFrame == frame) {
                    commandWritePending = false;
                    activeWriteFrame = null;
                    drainBleCommandQueue();
                }
            }, 140);
        }
    }

    private void setEffectStatus(String message, boolean warning) {
        if (effectStatus != null) {
            effectStatus.setText(message);
            effectStatus.setTextColor(warning ? 0xFFFFC078 : 0xFF35C77A);
        }
    }


    private String deviceActionText() {
        if (scanning) return "Остановить поиск";
        if (connecting) return "Отменить подключение";
        if (gattConnected) return "Отключиться";
        if (targetFound && targetDevice != null) return "Подключиться";
        return "Найти контроллер";
    }

    private void updateDeviceButton() {
        if (scanButton != null) scanButton.setText(deviceActionText());
    }

    private void connectKnownMacAction() {
        if (Build.VERSION.SDK_INT >= 31
                && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED) {
            connectKnownMacAfterPermission = true;
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQUEST_BLUETOOTH);
            return;
        }
        connectKnownMacNow();
    }

    private void connectKnownMacNow() {
        try {
            BluetoothManager manager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
            if (adapter == null) {
                setConnectionStatus("Bluetooth недоступен", "Не удалось получить Bluetooth-адаптер телефона.", false);
                return;
            }
            if (!adapter.isEnabled()) {
                setConnectionStatus("Bluetooth выключен", "Включи Bluetooth и повтори подключение.", false);
                return;
            }
            targetDevice = adapter.getRemoteDevice("08:65:F0:BE:3F:54");
            targetFound = true;
            connectToTarget();
        } catch (IllegalArgumentException e) {
            setConnectionStatus("Неверный MAC-адрес", "Проверь сохранённый адрес контроллера 08:65:F0:BE:3F:54.", false);
        } catch (SecurityException e) {
            setConnectionStatus("Нет разрешения Bluetooth", "Разреши приложению доступ к устройствам поблизости.", false);
        } catch (Exception e) {
            setConnectionStatus("Не удалось подключиться по MAC", safeMessage(e), false);
        }
    }

    private void connectToTarget() {
        if (targetDevice == null) {
            setConnectionStatus("Контроллер не выбран", "Сначала найди устройство 3F54.", false);
            return;
        }
        if (Build.VERSION.SDK_INT >= 31
                && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED) {
            connectAfterPermission = true;
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQUEST_BLUETOOTH);
            return;
        }

        stopBleScan();
        closeGattQuietly();
        connecting = true;
        gattConnected = false;
        setConnectionStatus("Подключаемся к 3F54…",
                "Открываю BLE-соединение с " + targetDevice.getAddress(), false);
        updateDeviceButton();

        try {
            bluetoothGatt = targetDevice.connectGatt(
                    this, false, gattCallback, BluetoothDevice.TRANSPORT_LE);
            if (bluetoothGatt == null) {
                connecting = false;
                setConnectionStatus("Не удалось начать подключение",
                        "Android не создал BLE GATT-соединение. Повтори попытку.", false);
                updateDeviceButton();
            }
        } catch (SecurityException e) {
            connecting = false;
            setConnectionStatus("Нет разрешения Bluetooth",
                    "Разреши приложению доступ к устройствам поблизости.", false);
            updateDeviceButton();
        } catch (Exception e) {
            connecting = false;
            setConnectionStatus("Ошибка подключения", safeMessage(e), false);
            updateDeviceButton();
        }
    }

    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt gatt, int status, int newState) {
            if (gatt != bluetoothGatt) {
                try { gatt.close(); } catch (Exception ignored) { }
                return;
            }

            runOnUiThread(() -> {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    connecting = false;
                    gattConnected = false;
                    writeCharacteristic = null;
                    pendingBleFrames.clear();
                    commandWritePending = false;
                    activeWriteFrame = null;
                    bluetoothGatt = null;
                    try { gatt.close(); } catch (Exception ignored) { }
                    setConnectionStatus("Ошибка BLE-подключения",
                            "Код GATT: " + status + ". Закрой оригинальное приложение ZENGGE и повтори.", false);
                    updateDeviceButton();
                    return;
                }

                if (newState == BluetoothGatt.STATE_CONNECTED) {
                    connecting = false;
                    gattConnected = true;
                    setConnectionStatus("Соединение установлено",
                            "Проверяю BLE-службы контроллера 3F54…", true);
                    updateDeviceButton();
                    boolean started;
                    try {
                        started = gatt.discoverServices();
                    } catch (SecurityException e) {
                        started = false;
                    }
                    if (!started) {
                        setConnectionStatus("Не удалось запросить службы",
                                "Соединение есть, но Android не запустил обнаружение GATT-служб.", false);
                    }
                } else if (newState == BluetoothGatt.STATE_DISCONNECTED) {
                    connecting = false;
                    gattConnected = false;
                    writeCharacteristic = null;
                    pendingBleFrames.clear();
                    commandWritePending = false;
                    activeWriteFrame = null;
                    bluetoothGatt = null;
                    try { gatt.close(); } catch (Exception ignored) { }
                    setConnectionStatus("Соединение разорвано",
                            "Контроллер отключился. Нажми «Найти контроллер» и подключись снова.", false);
                    updateDeviceButton();
                }
            });
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt gatt, int status) {
            if (gatt != bluetoothGatt) return;
            runOnUiThread(() -> {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    setConnectionStatus("Ошибка чтения BLE-служб",
                            "Код GATT: " + status + ". Соединение есть, но профиль не прочитан.", false);
                    return;
                }

                BluetoothGattService service = gatt.getService(ZENGGE_SERVICE_UUID);
                if (service == null) {
                    setConnectionStatus("Устройство подключено, служба не найдена",
                            "Связь BLE есть, но служба FFFF отсутствует. Проверь профиль контроллера.", false);
                    return;
                }

                BluetoothGattCharacteristic writeChar = service.getCharacteristic(ZENGGE_WRITE_UUID);
                BluetoothGattCharacteristic readChar = service.getCharacteristic(ZENGGE_READ_UUID);
                writeCharacteristic = writeChar;
                String writeInfo = writeChar == null
                        ? "FF01 не найдена"
                        : "FF01: " + characteristicProperties(writeChar.getProperties());
                String readInfo = readChar == null
                        ? "FF02 не найдена"
                        : "FF02: " + characteristicProperties(readChar.getProperties());

                if (writeChar != null
                        && (writeChar.getProperties() & (BluetoothGattCharacteristic.PROPERTY_WRITE
                        | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0) {
                    setConnectionStatus("Контроллер 3F54 подключён",
                            "BLE готов к отправке команд. " + writeInfo + "; " + readInfo, true);
                } else {
                    setConnectionStatus("Контроллер подключён, профиль неполный",
                            "Служба FFFF найдена, но FF01 отсутствует. " + writeInfo + "; " + readInfo, false);
                }
            });
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic, int status) {
            if (gatt != bluetoothGatt || !ZENGGE_WRITE_UUID.equals(characteristic.getUuid())) return;
            runOnUiThread(() -> {
                if (!commandWritePending) return;
                commandWritePending = false;
                activeWriteFrame = null;
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    pendingBleFrames.clear();
                    setEffectStatus("Контроллер отклонил команду записи (GATT " + status + ").", false);
                    return;
                }
                setEffectStatus("Команда отправлена контроллеру.", false);
                handler.postDelayed(MainActivity.this::drainBleCommandQueue, 70);
            });
        }
    };

    private String characteristicProperties(int properties) {
        List<String> names = new ArrayList<>();
        if ((properties & BluetoothGattCharacteristic.PROPERTY_READ) != 0) names.add("чтение");
        if ((properties & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0) names.add("запись");
        if ((properties & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) names.add("запись без ответа");
        if ((properties & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) names.add("уведомления");
        if ((properties & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0) names.add("индикация");
        return names.isEmpty() ? "без известных свойств" : names.toString();
    }

    private void disconnectGatt() {
        connecting = false;
        gattConnected = false;
        writeCharacteristic = null;
        pendingBleFrames.clear();
        commandWritePending = false;
        activeWriteFrame = null;
        BluetoothGatt oldGatt = bluetoothGatt;
        bluetoothGatt = null;
        if (oldGatt != null) {
            try { oldGatt.disconnect(); } catch (Exception ignored) { }
            try { oldGatt.close(); } catch (Exception ignored) { }
        }
        setConnectionStatus("Отключено",
                "BLE-соединение закрыто. Контроллер можно подключить повторно.", false);
        updateDeviceButton();
    }

    private void closeGattQuietly() {
        writeCharacteristic = null;
        pendingBleFrames.clear();
        commandWritePending = false;
        activeWriteFrame = null;
        BluetoothGatt oldGatt = bluetoothGatt;
        bluetoothGatt = null;
        if (oldGatt != null) {
            try { oldGatt.disconnect(); } catch (Exception ignored) { }
            try { oldGatt.close(); } catch (Exception ignored) { }
        }
    }

    private void beginBleScan() {
        BluetoothManager manager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null) {
            setConnectionStatus("Bluetooth недоступен", "Телефон не поддерживает Bluetooth.", false);
            return;
        }
        if (Build.VERSION.SDK_INT >= 31) {
            List<String> missing = new ArrayList<>();
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED)
                missing.add(Manifest.permission.BLUETOOTH_SCAN);
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
                missing.add(Manifest.permission.BLUETOOTH_CONNECT);
            if (!missing.isEmpty()) {
                requestPermissions(missing.toArray(new String[0]), REQUEST_BLUETOOTH);
                return;
            }
        } else if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQUEST_BLUETOOTH);
            return;
        }

        // On Android 12+ even checking BluetoothAdapter.isEnabled() requires
        // BLUETOOTH_CONNECT, so do not touch the adapter state before permissions.
        try {
            if (!adapter.isEnabled()) {
                setConnectionStatus("Bluetooth выключен", "Включи Bluetooth и нажми поиск ещё раз.", false);
                try { startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)); }
                catch (Exception ignored) { }
                return;
            }
        } catch (SecurityException e) {
            setConnectionStatus("Нет разрешения Bluetooth", "Разреши доступ к устройствам поблизости и повтори поиск.", false);
            return;
        }

        if (Build.VERSION.SDK_INT <= 30 && !isLocationEnabled()) {
            setConnectionStatus("Включи геолокацию", "На Android 6–11 BLE-поиск может не работать при выключенной геолокации.", false);
            return;
        }
        startBleScan();
    }

    private boolean isLocationEnabled() {
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return false;
            if (Build.VERSION.SDK_INT >= 28) return lm.isLocationEnabled();
            return lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
                    || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
        } catch (Exception e) {
            return false;
        }
    }

    private void startBleScan() {
        if (scanning) stopBleScan();
        BluetoothManager manager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null) {
            setConnectionStatus("Bluetooth недоступен", "Не удалось получить Bluetooth-адаптер телефона.", false);
            return;
        }
        try {
            scanner = adapter.getBluetoothLeScanner();
            if (scanner == null) {
                setConnectionStatus("BLE-сканер недоступен", "Проверь, что Bluetooth включён на телефоне.", false);
                return;
            }
            foundDevices.clear();
            targetFound = false;
            targetDevice = null;
            scanning = true;
            if (scanButton != null) scanButton.setText("Остановить поиск");
            setConnectionStatus("Идёт поиск устройств…", "Сканирование BLE в режиме повышенной чувствительности.", false);
            updateResultList();

            ScanSettings settings = new ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .setReportDelay(0)
                    .build();

            // No filters: some LED controllers advertise without a local name or
            // use service data that is not known in advance. Collect every BLE result.
            scanner.startScan(new ArrayList<>(), settings, scanCallback);
            handler.removeCallbacks(stopScanTask);
            handler.postDelayed(stopScanTask, SCAN_DURATION_MS);
        } catch (SecurityException e) {
            scanning = false;
            setConnectionStatus("Нет разрешения Bluetooth", "Разреши доступ к устройствам поблизости в настройках Android.", false);
            updateDeviceButton();
        } catch (Exception e) {
            scanning = false;
            setConnectionStatus("Не удалось запустить BLE-поиск", e.getClass().getSimpleName() + ": " + safeMessage(e), false);
            updateDeviceButton();
        }
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override public void onScanResult(int callbackType, ScanResult result) {
            handleScanResult(result);
        }

        @Override public void onBatchScanResults(List<ScanResult> results) {
            for (ScanResult result : results) handleScanResult(result);
        }

        @Override public void onScanFailed(int errorCode) {
            runOnUiThread(() -> {
                scanning = false;
                handler.removeCallbacks(stopScanTask);
                setConnectionStatus("Ошибка BLE-сканирования",
                        scanErrorText(errorCode) + " (код " + errorCode + ")", false);
                updateDeviceButton();
            });
        }
    };

    private void handleScanResult(ScanResult result) {
        String address = "неизвестный адрес";
        String name = null;
        try {
            address = result.getDevice().getAddress();
            name = result.getDevice().getName();
        } catch (SecurityException ignored) { }

        ScanRecord record = result.getScanRecord();
        if (record != null && (name == null || name.trim().isEmpty())) name = record.getDeviceName();
        if (name == null || name.trim().isEmpty()) name = "Без имени";
        String normalized = address.replace(":", "").replace("-", "").toUpperCase(Locale.ROOT);
        boolean isTarget = TARGET_MAC.equals(normalized)
                || name.toUpperCase(Locale.ROOT).contains("3F54");
        String label = (isTarget ? "★ КОНТРОЛЛЕР 3F54 — " : "") + name
                + "  •  " + address + "  •  RSSI " + result.getRssi() + " dBm";
        String finalAddress = address;
        String finalLabel = label;
        runOnUiThread(() -> {
            foundDevices.put(finalAddress, finalLabel);
            if (isTarget) {
                targetFound = true;
                targetDevice = result.getDevice();
                stopBleScan();
                setConnectionStatus("Контроллер найден", "Обнаружен 3F54. Нажми «Подключиться».", true);
                updateDeviceButton();
            } else if (scanning && !targetFound) {
                setConnectionStatus("Идёт поиск… найдено: " + foundDevices.size(),
                        "Проверяю адрес контроллера 08:65:F0:BE:3F:54.", false);
            }
            updateResultList();
        });
    }

    private void stopBleScan() {
        handler.removeCallbacks(stopScanTask);
        if (scanner != null && scanning) {
            try { scanner.stopScan(scanCallback); }
            catch (SecurityException ignored) { }
            catch (Exception ignored) { }
        }
        scanning = false;
        updateDeviceButton();
    }

    private void updateResultList() {
        if (resultList == null) return;
        if (foundDevices.isEmpty()) {
            resultList.setText(scanning ? "Ожидаю рекламные BLE-пакеты…" : "Пока нет найденных устройств.");
            return;
        }
        StringBuilder builder = new StringBuilder();
        for (String line : foundDevices.values()) {
            builder.append("• ").append(line).append("\n\n");
        }
        resultList.setText(builder.toString().trim());
    }

    private String scanErrorText(int code) {
        switch (code) {
            case ScanCallback.SCAN_FAILED_ALREADY_STARTED: return "Сканирование уже запущено";
            case ScanCallback.SCAN_FAILED_APPLICATION_REGISTRATION_FAILED: return "Android не зарегистрировал приложение в BLE";
            case ScanCallback.SCAN_FAILED_INTERNAL_ERROR: return "Внутренняя ошибка Bluetooth";
            case ScanCallback.SCAN_FAILED_FEATURE_UNSUPPORTED: return "Телефон не поддерживает этот режим BLE";
            case ScanCallback.SCAN_FAILED_OUT_OF_HARDWARE_RESOURCES: return "Не хватает ресурсов Bluetooth";
            case ScanCallback.SCAN_FAILED_SCANNING_TOO_FREQUENTLY: return "Слишком частые попытки сканирования";
            default: return "Неизвестная ошибка Bluetooth";
        }
    }

    private String safeMessage(Exception e) {
        String message = e.getMessage();
        return message == null || message.trim().isEmpty() ? "без подробностей" : message;
    }

    private void setConnectionStatus(String title, String subtitle, boolean success) {
        if (statusTitle != null) statusTitle.setText(title);
        if (statusSubtitle != null) statusSubtitle.setText(subtitle);
    }

    private void addSection(String title) {
        TextView heading = text(title, 16, BLUE, false);
        heading.setPadding(dp(2), dp(18), dp(2), dp(10));
        content.addView(heading);
    }

    private LinearLayout card() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(12), dp(16), dp(12));
        box.setBackground(rounded(PANEL, 12, Color.TRANSPARENT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        box.setLayoutParams(lp);
        return box;
    }

    private void addInfoRow(LinearLayout parent, String title, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(2), dp(9), dp(2), dp(9));
        row.addView(text(title, 15, TEXT, false));
        row.addView(text(value, 14, MUTED, false));
        parent.addView(row);
    }

    private void addDivider(LinearLayout parent) {
        View divider = new View(this);
        divider.setBackgroundColor(DIVIDER);
        parent.addView(divider, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));
    }

    private void addSlider(LinearLayout parent, String name, int maximum, int initial, String suffix) {
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = text(name, 14, TEXT, false);
        TextView value = text(initial + suffix, 13, MUTED, false);
        titleRow.addView(label, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        titleRow.addView(value);
        parent.addView(titleRow);
        SeekBar seek = new SeekBar(this);
        seek.setMax(maximum);
        seek.setProgress(initial);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                value.setText(progress + suffix);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        parent.addView(seek);
    }

    private Button primaryButton(String value) {
        Button button = new Button(this);
        button.setText(value);
        button.setTextColor(Color.WHITE);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setBackground(rounded(BLUE, 12, Color.TRANSPARENT));
        return button;
    }

    private LinearLayout.LayoutParams fullWidthParams(int height) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, height);
        lp.topMargin = dp(4);
        return lp;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private GradientDrawable rounded(int color, int radius, int strokeColor) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        if (strokeColor != Color.TRANSPARENT) drawable.setStroke(dp(1), strokeColor);
        return drawable;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_BLUETOOTH) {
            boolean granted = grantResults.length > 0;
            for (int result : grantResults) {
                if (result != PackageManager.PERMISSION_GRANTED) granted = false;
            }
            if (connectKnownMacAfterPermission) {
                connectKnownMacAfterPermission = false;
                if (granted) connectKnownMacNow();
                else setConnectionStatus("Нет разрешения",
                        "Разреши доступ к устройствам поблизости для подключения.", false);
                updateDeviceButton();
            } else if (connectAfterPermission) {
                connectAfterPermission = false;
                if (granted) connectToTarget();
                else setConnectionStatus("Нет разрешения",
                        "Разреши доступ к устройствам поблизости для подключения.", false);
                updateDeviceButton();
            } else if (granted) {
                beginBleScan();
            } else {
                setConnectionStatus("Нет разрешения",
                        "Разреши Bluetooth / Устройства поблизости в настройках приложения.", false);
            }
        }
    }

    @Override
    protected void onDestroy() {
        stopBleScan();
        closeGattQuietly();
        super.onDestroy();
    }
}

package com.dislive.effectsplus;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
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
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.ParcelUuid;
import android.util.SparseArray;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import org.json.JSONArray;
import org.json.JSONObject;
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
    private static final UUID CCCD_UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    // Firmware string shown by the original app contains 00AD for controller 3F54.
    // Manufacturer/service advertisement data overrides this fallback when scanned.
    private int controllerProductId = 0x00AD;
    private boolean productIdFromAdvert = false;
    private int bleVersion = -1;
    private int ledVersion = -1;
    private int negotiatedMtu = 23;
    private boolean notificationsReady = false;
    private String lastBleNotification = "Пока нет ответа от контроллера";
    private TextView deviceReplyLabel;
    private BluetoothGattCharacteristic writeCharacteristic;
    private BluetoothGattCharacteristic notifyCharacteristic;
    private final List<byte[]> pendingBleFrames = new ArrayList<>();
    private boolean commandWritePending = false;
    private byte[] activeWriteFrame;
    private int transportSequence = 1;
    private int selectedEffectId = 1;
    private int effectSpeed = 50;
    private int effectBrightness = 80;
    private int effectDensity = 25;
    private int effectDirection = 1;
    private int[] customPalette = {0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF};
    private final List<Button> paletteButtons = new ArrayList<>();
    private TextView effectStatus;
    private TextView effectIdLabel;
    private TextView selectedEffectLabel;
    private LinearLayout effectSettingsCard;
    private EffectPreviewView effectPreviewView;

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
        String[] names = {"Цвет", "DIY", "Устройство", "Лента"};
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
        if (content == null) return;
        selectedTab = Math.max(0, Math.min(3, index));
        rebuildTabs();
        content.removeAllViews();
        effectStatus = null; effectIdLabel = null; selectedEffectLabel = null;
        effectSettingsCard = null; effectPreviewView = null; deviceReplyLabel = null;
        statusTitle = null; statusSubtitle = null; resultList = null; scanButton = null;
        try {
            if (selectedTab == 0) showColorPage();
            else if (selectedTab == 1) showDiyPage();
            else if (selectedTab == 2) showDevicePage();
            else showStripPage();
        } catch (RuntimeException error) {
            content.removeAllViews();
            addSection("Не удалось открыть экран");
            LinearLayout panel = card();
            panel.addView(text("Экран не должен исчезать при ошибке. Попробуй открыть его снова.", 14, TEXT, true));
            panel.addView(text(error.getClass().getSimpleName() + ": " +
                    (error.getMessage() == null ? "неизвестная ошибка" : error.getMessage()), 12, 0xFFFFC078, false));
            Button retry = primaryButton("Открыть экран снова");
            retry.setOnClickListener(v -> showTab(selectedTab));
            panel.addView(retry, fullWidthParams(dp(48)));
            content.addView(panel);
        }
    }

    private void showStripPage() {
        addSection("Параметры ленты");
        TextView intro = text("Технические данные контроллера и состояние BLE-соединения. Неизвестные параметры не подменяются предположениями.", 12, MUTED, false);
        intro.setPadding(0, 0, 0, dp(10));
        content.addView(intro);

        LinearLayout info = card();
        addInfoRow(info, "Контроллер", TARGET_NAME);
        addDivider(info);
        addInfoRow(info, "Модель протокола", String.format(Locale.ROOT, "0x%04X", controllerProductId));
        addDivider(info);
        addInfoRow(info, "Версия прошивки", "80.00AD.1F.0D,V10");
        addDivider(info);
        addInfoRow(info, "BLE / LED", (bleVersion < 0 ? "не считана" : String.valueOf(bleVersion))
                + " / " + (ledVersion < 0 ? "не считана" : String.valueOf(ledVersion)));
        addDivider(info);
        addInfoRow(info, "MTU соединения", String.valueOf(negotiatedMtu) + " байт");
        addDivider(info);
        addInfoRow(info, "Сервис управления", "FFFF");
        addDivider(info);
        addInfoRow(info, "Запись / ответ", "FF01 / FF02");
        addDivider(info);
        addInfoRow(info, "Уведомления BLE", notificationsReady ? "Включены" : "Не подтверждены");
        addDivider(info);
        addInfoRow(info, "Количество светодиодов", "Пока не передаётся в распознанном ответе");
        addDivider(info);
        addInfoRow(info, "Тип микросхемы (IC)", "Пока не определён");
        content.addView(info);

        Button refresh = primaryButton("Обновить параметры");
        refresh.setOnClickListener(v -> sendStateQuery());
        content.addView(refresh, fullWidthParams(dp(48)));
        TextView raw = text(lastBleNotification, 11, MUTED, false);
        raw.setPadding(dp(2), dp(10), dp(2), 0);
        content.addView(raw);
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
        addInfoRow(infoCard, "Модель протокола", String.format(Locale.ROOT,
                "0x%04X%s", controllerProductId, productIdFromAdvert ? " · из BLE-рекламы" : " · по данным прошивки"));
        addDivider(infoCard);
        addInfoRow(infoCard, "Версия BLE / LED", (bleVersion < 0 ? "не считана" : String.valueOf(bleVersion))
                + " / " + (ledVersion < 0 ? "не считана" : String.valueOf(ledVersion))
                + (bleVersion < 0 ? " · выполни поиск, не MAC-подключение" : (bleVersion >= 8 ? " · транспорт v1" : " · транспорт v0")));
        addDivider(infoCard);
        addInfoRow(infoCard, "MAC-адрес", "08:65:F0:BE:3F:54");
        content.addView(infoCard);

        addSection("Ответ контроллера");
        LinearLayout replyCard = card();
        deviceReplyLabel = text(lastBleNotification, 12, MUTED, false);
        replyCard.addView(deviceReplyLabel);
        content.addView(replyCard);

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

        Button queryButton = primaryButton("Прочитать состояние контроллера");
        queryButton.setOnClickListener(v -> sendStateQuery());
        content.addView(queryButton, fullWidthParams(dp(48)));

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
        addSection("Цвет ленты");
        LinearLayout panel = card();
        panel.addView(text("Предпросмотр цвета", 15, TEXT, true));
        effectPreviewView = new EffectPreviewView(this);
        effectPreviewView.setScene(102, new int[]{customPalette[0]}, effectSpeed, effectBrightness, 25, 1);
        panel.addView(effectPreviewView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(104)));
        Button choose = primaryButton("Выбрать RGB-цвет");
        choose.setOnClickListener(v -> showColorPickerDialog(0, () ->
                effectPreviewView.setScene(102, new int[]{customPalette[0]},
                        effectSpeed, effectBrightness, 25, 1)));
        panel.addView(choose, fullWidthParams(dp(46)));
        addParameterSlider(panel, "Яркость", effectBrightness, value -> effectBrightness = value, false);
        effectStatus = text(gattConnected ? "Контроллер подключён." : "Сначала подключись к контроллеру.",
                12, gattConnected ? 0xFF35C77A : 0xFFFFC078, false);
        panel.addView(effectStatus);
        Button apply = primaryButton("Применить цвет к ленте");
        apply.setOnClickListener(v -> {
            selectedEffectId = 102;
            applySelectedEffectWithPalette(new int[]{customPalette[0]});
        });
        panel.addView(apply, fullWidthParams(dp(48)));
        content.addView(panel);

        addSection("Быстрые цвета");
        LinearLayout quick = card();
        int[] presets = {Color.WHITE, Color.RED, 0xFFFF8000, Color.YELLOW,
                0xFF00FF00, Color.CYAN, Color.BLUE, Color.MAGENTA};
        for (int i = 0; i < presets.length; i += 4) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER);
            for (int j = i; j < Math.min(i + 4, presets.length); j++) {
                final int color = presets[j];
                Button swatch = new Button(this);
                swatch.setText(" ");
                swatch.setBackground(rounded(color, 50, 0xFF55555D));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(42), 1f);
                lp.setMargins(dp(4), dp(4), dp(4), dp(4));
                row.addView(swatch, lp);
                swatch.setOnClickListener(v -> {
                    customPalette[0] = color;
                    effectPreviewView.setScene(102, new int[]{color}, effectSpeed, effectBrightness, 25, 1);
                });
            }
            quick.addView(row);
        }
        content.addView(quick);
        content.addView(text("Предпросмотр — имитация; физический оттенок зависит от калибровки самой ленты.", 12, MUTED, false));
    }

    private void showDiyPage() {
        addSection("Предпросмотр эффекта");
        LinearLayout previewCard = card();
        selectedEffectLabel = text("Выбери режим", 15, TEXT, true);
        previewCard.addView(selectedEffectLabel);
        effectPreviewView = new EffectPreviewView(this);
        previewCard.addView(effectPreviewView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(104)));
        content.addView(previewCard);

        addSection("Анимации Symphony · контроллер 3F54");
        TextView intro = text(
                "Для твоей модели 0x00AD используется команда E1 01 с типом анимации, настройками и палитрой цветов. Выбери один из режимов.",
                12, MUTED, false);
        intro.setPadding(dp(2), 0, dp(2), dp(12));
        content.addView(intro);

        effectSettingsCard = card();
        content.addView(effectSettingsCard);
        refreshEffectControls();

        String[] names = {
                "Волна", "Метеор", "Стример", "Строительные блоки",
                "Проточная вода", "Гнаться", "Скачки", "Цикл",
                "Дышать", "Прыжок", "Строб", "Звёзды мерцают",
                "Звёзды подмигивают", "Предупреждение", "Столкновение",
                "Фейерверк", "Комета", "Градиентный метеор", "Вулкан",
                "Сверхсветовая", "Радужный мост", "Градиент наложения",
                "Статический градиент"
        };
        int[] models = {
                1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12,
                13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 101
        };

        addSection("Палитра своего эффекта");
        LinearLayout paletteCard = card();
        paletteButtons.clear();
        LinearLayout paletteRow = new LinearLayout(this);
        paletteRow.setGravity(Gravity.CENTER);
        for (int i = 0; i < customPalette.length; i++) {
            final int slot = i;
            Button colorButton = new Button(this);
            colorButton.setText(String.valueOf(i + 1));
            colorButton.setTextColor(Color.WHITE);
            colorButton.setAllCaps(false);
            colorButton.setBackground(rounded(customPalette[i], 10, 0xFF777780));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1f);
            lp.setMargins(dp(3), dp(4), dp(3), dp(4));
            paletteRow.addView(colorButton, lp);
            paletteButtons.add(colorButton);
            colorButton.setOnClickListener(v -> showColorPickerDialog(slot, () -> {
                colorButton.setBackground(rounded(customPalette[slot], 10, 0xFF777780));
            }));
        }
        paletteCard.addView(paletteRow);
        TextView paletteHint = text("Нажми на любой из шести цветов, чтобы изменить его.", 12, MUTED, false);
        paletteCard.addView(paletteHint);
        EditText presetName = new EditText(this);
        presetName.setSingleLine(true);
        presetName.setHint("Название своего эффекта");
        presetName.setTextColor(TEXT);
        presetName.setHintTextColor(MUTED);
        presetName.setTextSize(14);
        presetName.setPadding(dp(10), dp(8), dp(10), dp(8));
        paletteCard.addView(presetName);
        Button applyPalette = primaryButton("Применить палитру к выбранному режиму");
        applyPalette.setOnClickListener(v -> applySelectedEffectWithPalette(customPalette));
        paletteCard.addView(applyPalette, fullWidthParams(dp(46)));
        Button savePreset = primaryButton("Сохранить свой эффект");
        savePreset.setOnClickListener(v -> {
            String name = presetName.getText().toString().trim();
            if (name.isEmpty()) name = "Мой эффект " + (loadCustomEffects().length() + 1);
            saveCustomEffect(name, selectedEffectId, customPalette, effectSpeed, effectBrightness, effectDensity, effectDirection);
            showTab(1);
        });
        paletteCard.addView(savePreset, fullWidthParams(dp(46)));
        content.addView(paletteCard);

        addSection("Мои эффекты");
        LinearLayout saved = card();
        JSONArray savedEffects = loadCustomEffects();
        if (savedEffects.length() == 0) {
            saved.addView(text("Здесь появятся сохранённые палитры и настройки.", 12, MUTED, false));
        } else {
            for (int i = 0; i < savedEffects.length(); i++) {
                JSONObject preset = savedEffects.optJSONObject(i);
                if (preset == null) continue;
                final JSONObject selected = preset;
                Button savedButton = primaryButton(preset.optString("name", "Мой эффект"));
                savedButton.setOnClickListener(v -> applySavedCustomEffect(selected));
                saved.addView(savedButton, fullWidthParams(dp(44)));
            }
        }
        content.addView(saved);

        addSection("Выбери режим");
        LinearLayout list = card();
        for (int i = 0; i < names.length; i++) {
            final int model = models[i];
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setPadding(dp(8), dp(11), dp(8), dp(11));
            item.addView(text(names[i], 15, TEXT, true));
            item.addView(text("Symphony model " + model, 11, MUTED, false));
            item.setOnClickListener(v -> {
                if (selectedEffectId != model) {
                    selectedEffectId = model;
                    EffectSpec spec = effectSpec(model);
                    effectSpeed = spec.defaultSpeed; effectBrightness = 80;
                    effectDensity = spec.defaultDensity; effectDirection = 1;
                }
                refreshEffectControls();
                updateEffectPreview();
                for (int j = 0; j < list.getChildCount(); j++) {
                    View child = list.getChildAt(j);
                    if (child instanceof LinearLayout) {
                        child.setBackgroundColor(child == item ? 0x332196F3 : Color.TRANSPARENT);
                    }
                }
                applySelectedEffect();
            });
            list.addView(item);
            if (i < names.length - 1) addDivider(list);
        }
        content.addView(list);

        addSection("Дополнительные модели · экспериментальные");
        LinearLayout advanced = card();
        advanced.addView(text("Новые модели встречаются в семействе Symphony, но их наличие в твоей прошивке не подтверждено.",12,0xFFFFC078,false));
        for (EffectSpec spec : effectSpecs()) if (spec.experimental) addEffectRow(advanced, spec);
        content.addView(advanced);

        Button query = primaryButton("Прочитать состояние контроллера");
        query.setOnClickListener(v -> sendStateQuery());
        content.addView(query, fullWidthParams(dp(48)));

        TextView note = text(
                "Для этой модели отправляется E1 01, а не 0x42. Команда содержит палитру из шести цветов, направление вправо и стандартную плотность анимации.",
                12, MUTED, false);
        note.setPadding(dp(2), dp(12), dp(2), dp(4));
        content.addView(note);
    }

    private static final class EffectSpec {
        final int model; final String name; final boolean experimental;
        final boolean speed, brightness, direction, density; final int expand, defaultSpeed, defaultDensity;
        EffectSpec(int m,String n,boolean x,boolean s,boolean b,boolean d,boolean den,int e,int sp,int den0){
            model=m;name=n;experimental=x;speed=s;brightness=b;direction=d;density=den;expand=e;defaultSpeed=sp;defaultDensity=den0;
        }
    }
    private EffectSpec[] effectSpecs() {
        return new EffectSpec[]{
            new EffectSpec(1,"Волна",false,true,true,true,true,0,50,25),
            new EffectSpec(2,"Метеор",false,true,true,true,true,0,50,25),
            new EffectSpec(3,"Стример",false,true,true,true,true,0,50,25),
            new EffectSpec(4,"Строительные блоки",false,true,true,false,true,0,50,25),
            new EffectSpec(5,"Проточная вода",false,true,true,true,true,0,50,25),
            new EffectSpec(6,"Гнаться",false,true,true,true,true,0,50,25),
            new EffectSpec(7,"Скачки",false,true,true,true,true,0,50,25),
            new EffectSpec(8,"Цикл",false,true,true,false,true,0,50,25),
            new EffectSpec(9,"Дышать",false,true,true,false,false,0,50,25),
            new EffectSpec(10,"Прыжок",false,true,true,true,false,0,50,25),
            new EffectSpec(11,"Строб",false,true,true,false,true,1,50,25),
            new EffectSpec(12,"Звёзды мерцают",false,true,true,false,true,1,50,25),
            new EffectSpec(13,"Звёзды подмигивают",false,true,true,false,true,1,50,25),
            new EffectSpec(14,"Предупреждение",false,true,true,false,false,0,50,25),
            new EffectSpec(15,"Столкновение",false,true,true,false,false,0,50,25),
            new EffectSpec(16,"Фейерверк",false,true,true,false,true,0,50,25),
            new EffectSpec(17,"Комета",false,true,true,true,false,0,50,25),
            new EffectSpec(18,"Градиентный метеор",false,true,true,true,true,0,50,25),
            new EffectSpec(19,"Вулкан",false,true,true,false,true,0,50,25),
            new EffectSpec(20,"Сверхсветовая",false,true,true,true,false,0,50,25),
            new EffectSpec(21,"Радужный мост",false,true,true,true,true,0,50,25),
            new EffectSpec(22,"Градиент наложения",false,true,true,false,true,0,50,25),
            new EffectSpec(101,"Статический градиент",false,false,true,false,false,0,50,25),
            new EffectSpec(102,"Статическая заливка",false,false,true,false,false,0,50,25),
            new EffectSpec(23,"Сияние молнии I",true,true,true,false,true,0,50,40),
            new EffectSpec(24,"Сияние молнии II",true,true,true,false,true,0,50,40),
            new EffectSpec(48,"Погоня мерцания / Спираль",true,true,true,true,true,0,50,40),
            new EffectSpec(49,"Тающий след / Двойная спираль",true,true,true,true,true,0,50,40),
            new EffectSpec(50,"Погоня молнии",true,true,true,true,true,0,50,40),
            new EffectSpec(60,"Тающие мерцания",true,true,true,false,true,0,50,40),
            new EffectSpec(61,"Мерцание звёзд",true,true,true,false,true,0,50,40),
            new EffectSpec(62,"Тающая молния",true,true,true,false,true,0,50,40),
            new EffectSpec(63,"Сияние молнии",true,true,true,false,true,0,50,40),
            new EffectSpec(64,"Молния",true,true,true,false,true,0,50,40),
            new EffectSpec(65,"Таяние",true,true,true,false,true,0,50,40),
            new EffectSpec(66,"Звёздное мерцание",true,true,true,false,true,0,50,40),
            new EffectSpec(67,"Искры",true,true,true,false,true,0,50,40),
            new EffectSpec(68,"Галактика",true,true,true,false,true,0,50,40),
            new EffectSpec(69,"Чередующееся дыхание",true,true,true,false,false,0,50,40),
            new EffectSpec(71,"Мерцание фона",true,true,true,false,true,0,50,40),
            new EffectSpec(72,"Сверкающая дорожка",true,true,true,true,true,0,50,40),
            new EffectSpec(73,"Периодические метеоры",true,true,true,true,true,0,50,40),
            new EffectSpec(74,"Нарастающее свечение",true,true,true,false,true,0,50,40),
            new EffectSpec(75,"Асинхронное дыхание",true,true,true,false,false,0,50,40),
            new EffectSpec(76,"Асинхронный градиент",true,true,true,false,true,0,50,40),
            new EffectSpec(77,"Синхронный градиент",true,true,true,false,true,0,50,40)
        };
    }
    private EffectSpec effectSpec(int id){for(EffectSpec e:effectSpecs())if(e.model==id)return e;return new EffectSpec(id,"Режим "+id,true,true,true,false,false,0,50,40);}
    private void refreshEffectControls(){
        if(effectSettingsCard==null)return; effectSettingsCard.removeAllViews(); EffectSpec spec=effectSpec(selectedEffectId);
        if(selectedEffectLabel!=null)selectedEffectLabel.setText(spec.name);
        effectSettingsCard.addView(text(spec.name,15,TEXT,true));
        if(spec.speed)addParameterSlider(effectSettingsCard,"Скорость",effectSpeed,v->effectSpeed=v,true);
        if(spec.brightness)addParameterSlider(effectSettingsCard,"Яркость",effectBrightness,v->effectBrightness=v,true);
        if(spec.direction){
            Button dir=primaryButton("Направление: "+(effectDirection==1?"вправо →":"← влево"));
            dir.setOnClickListener(v->{effectDirection=effectDirection==1?0:1;dir.setText("Направление: "+(effectDirection==1?"вправо →":"← влево"));updateEffectPreview();applySelectedEffect();});
            effectSettingsCard.addView(dir,fullWidthParams(dp(44)));
        }
        if(spec.density)addParameterSlider(effectSettingsCard,"Плотность",effectDensity,v->effectDensity=v,true);
        effectStatus=text(gattConnected?"Контроллер подключён.":"Предпросмотр доступен без подключения.",12,gattConnected?0xFF35C77A:0xFFFFC078,false);
        effectSettingsCard.addView(effectStatus); updateEffectPreview();
    }
    private interface IntValueCallback {void onValue(int value);}
    private void addParameterSlider(LinearLayout parent,String name,int initial,IntValueCallback callback,boolean sendOnRelease){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        TextView label=text(name,14,TEXT,false),value=text(initial+"%",13,MUTED,true);
        row.addView(label,new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f));row.addView(value);parent.addView(row);
        SeekBar seek=new SeekBar(this);seek.setMax(100);seek.setProgress(Math.max(1,Math.min(100,initial)));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            @Override public void onProgressChanged(SeekBar bar,int progress,boolean fromUser){int v=Math.max(1,progress);value.setText(v+"%");if(callback!=null)callback.onValue(v);updateEffectPreview();}
            @Override public void onStartTrackingTouch(SeekBar bar){}
            @Override public void onStopTrackingTouch(SeekBar bar){if(sendOnRelease&&selectedTab==1&&gattConnected)applySelectedEffect();}
        }); parent.addView(seek);
    }
    private void updateEffectPreview(){if(effectPreviewView!=null)effectPreviewView.setScene(selectedEffectId,customPalette,effectSpeed,effectBrightness,effectDensity,effectDirection);}
    private void addEffectRow(LinearLayout list,EffectSpec spec){
        LinearLayout item=new LinearLayout(this);item.setOrientation(LinearLayout.VERTICAL);item.setPadding(dp(8),dp(10),dp(8),dp(10));
        item.addView(text(spec.name,15,TEXT,true));item.addView(text("Модель "+spec.model+(spec.experimental?" · экспериментально":""),11,spec.experimental?0xFFFFC078:MUTED,false));
        item.setOnClickListener(v->{if(selectedEffectId!=spec.model){selectedEffectId=spec.model;effectSpeed=spec.defaultSpeed;effectBrightness=80;effectDensity=spec.defaultDensity;effectDirection=1;}refreshEffectControls();updateEffectPreview();applySelectedEffect();});
        list.addView(item);addDivider(list);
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
                if (speed) effectSpeed = Math.max(1, progress);
                else effectBrightness = Math.max(1, progress);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                if (selectedEffectId >= 1 && gattConnected && writeCharacteristic != null) {
                    applySelectedEffect();
                }
            }
        });
        parent.addView(seek);
    }

    private void applySelectedEffect() {
        if (!gattConnected || bluetoothGatt == null || writeCharacteristic == null) {
            setEffectStatus("Нет готового BLE-подключения. Открой вкладку «Устройство» и подключись.", true);
            return;
        }
        if (bleVersion < 0) {
            setEffectStatus("Не определена BLE-версия. Выполни обычный поиск контроллера, затем подключись к нему.", true);
            return;
        }

        final byte[] rawCommand;
        final String protocolLabel;
        if (controllerProductId == 0x00AD) {
            rawCommand = buildSymphonyCustomModeCommand(
                    selectedEffectId, effectSpeed, effectBrightness);
            protocolLabel = "E1 01";
        } else if (controllerProductId >= 0xA2 && controllerProductId <= 0xAC
                && selectedEffectId >= 1 && selectedEffectId <= 100) {
            rawCommand = buildSymphonyEffectCommand(
                    selectedEffectId, effectSpeed, effectBrightness);
            protocolLabel = "0x42";
        } else {
            setEffectStatus("Для модели 0x" + String.format(Locale.ROOT, "%04X", controllerProductId)
                    + " формат эффектов пока не определён.", true);
            return;
        }

        pendingBleFrames.add(encodeUpperTransport(rawCommand, 0x0B));
        setEffectStatus("Отправляю " + protocolLabel + " · модель " + selectedEffectId
                + " · скорость " + effectSpeed + "% · яркость " + effectBrightness + "%…", true);
        drainBleCommandQueue();
    }

    private byte[] buildSymphonyCustomModeCommand(int model,int speed,int brightness) {
        return buildSymphonyCustomModeCommand(model,speed,brightness,effectDensity,effectDirection,customPalette);
    }
    private byte[] buildSymphonyCustomModeCommand(int model,int speed,int brightness,int[] colors) {
        return buildSymphonyCustomModeCommand(model,speed,brightness,effectDensity,effectDirection,colors);
    }
    private byte[] buildSymphonyCustomModeCommand(int model,int speed,int brightness,int density,int direction,int[] colors) {
        EffectSpec spec=effectSpec(model);
        int count=Math.max(1,Math.min(6,colors==null?0:colors.length));
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        out.write(0xE1);out.write(0x01);out.write(0x00);
        out.write(Math.max(1,Math.min(100,brightness)));
        out.write(model&0xFF);out.write(spec.expand&0xFF);
        out.write(direction==0?0:1);
        out.write(Math.max(1,Math.min(100,density)));
        out.write(Math.max(1,Math.min(100,speed)));
        out.write(0x00);
        writeSymphonyRgbRecord(out,0xFF000000);
        out.write(count);
        for(int i=0;i<count;i++)writeSymphonyRgbRecord(out,colors[i]);
        return out.toByteArray();
    }
    private void writeSymphonyRgbRecord(ByteArrayOutputStream out,int argb) {
        float[] hsv=new float[3];Color.colorToHSV(argb,hsv);
        int hue=Math.max(0,Math.min(359,Math.round(hsv[0])));
        int saturation=Math.max(0,Math.min(100,Math.round(hsv[1]*100f)));
        int value=Math.max(0,Math.min(100,Math.round(hsv[2]*100f)));
        int hs=((hue&0x1FF)<<7)|(saturation&0x7F);
        out.write(0xA1);out.write((hs>>>8)&0xFF);out.write(hs&0xFF);out.write(value);
    }

    private byte[] buildSymphonyEffectCommand(int effectId, int speed, int brightness) {
        byte[] command = new byte[] {
                0x42,
                (byte) effectId,
                (byte) Math.max(1, Math.min(100, speed)),
                (byte) Math.max(1, Math.min(100, brightness)),
                0x00
        };
        int checksum = 0;
        for (int i = 0; i < command.length - 1; i++) {
            checksum = (checksum + (command[i] & 0xFF)) & 0xFF;
        }
        command[command.length - 1] = (byte) checksum;
        return command;
    }

    private void sendStateQuery() {
        if (!gattConnected || bluetoothGatt == null || writeCharacteristic == null) {
            showDiagnostic("Сначала подключись к контроллеру.", true);
            return;
        }
        // ZENGGE state_upload command: 81 8A 8B + sum8 checksum = 96.
        byte[] query = new byte[] {(byte) 0x81, (byte) 0x8A, (byte) 0x8B, (byte) 0x96};
        pendingBleFrames.add(encodeUpperTransport(query, 0x0A));
        showDiagnostic("Запрашиваю состояние через FF01 (cmdId 0A)…", false);
        drainBleCommandQueue();
    }

    private void showDiagnostic(String message, boolean warning) {
        if (effectStatus != null) {
            setEffectStatus(message, warning);
        } else {
            setConnectionStatus(warning ? "Проверка не выполнена" : "Проверка связи",
                    message, !warning);
        }
    }

    private byte[] encodeUpperTransport(byte[] payload, int commandId) {
        int version = bleVersion >= 8 ? 1 : 0;
        int headerLength = version == 1 ? 9 : 8;
        int bodyLength = payload.length + 1;
        byte[] packet = new byte[headerLength + payload.length];
        packet[0] = (byte) version;
        packet[1] = (byte) (transportSequence & 0xFF);
        transportSequence = (transportSequence + 1) & 0xFF;
        packet[2] = (byte) 0x80;
        packet[3] = 0x00;
        packet[4] = (byte) ((payload.length >>> 8) & 0xFF);
        packet[5] = (byte) (payload.length & 0xFF);
        if (version == 1) {
            packet[6] = (byte) ((bodyLength >>> 8) & 0xFF);
            packet[7] = (byte) (bodyLength & 0xFF);
            packet[8] = (byte) commandId;
        } else {
            packet[6] = (byte) bodyLength;
            packet[7] = (byte) commandId;
        }
        System.arraycopy(payload, 0, packet, headerLength, payload.length);
        return packet;
    }

    private void updateControllerIdentityFromState(String payloadHex) {
        if (payloadHex == null) return;
        String cleaned = payloadHex.replace(" ", "").trim();
        if (cleaned.length() < 54 || !cleaned.startsWith("EA81")) return;
        try {
            byte[] data = new byte[cleaned.length() / 2];
            for (int i = 0; i < data.length; i++) {
                data[i] = (byte) Integer.parseInt(cleaned.substring(i * 2, i * 2 + 2), 16);
            }
            if (data.length < 10 || (data[0] & 0xFF) != 0xEA || (data[1] & 0xFF) != 0x81) return;
            int product = ((data[3] & 0xFF) << 8) | (data[4] & 0xFF);
            if (product != 0) controllerProductId = product;
            ledVersion = data[5] & 0xFF;
            int mode = data[7] & 0xFF;
            int model = data[8] & 0xFF;
            int speed = Math.max(1, Math.min(100, data[9] & 0xFF));
            effectSpeed = speed;
            String summary = "Модель 0x" + String.format(Locale.ROOT, "%04X", controllerProductId)
                    + " · LED v" + ledVersion + " · режим 0x"
                    + String.format(Locale.ROOT, "%02X", mode) + " · эффект " + model
                    + " · скорость " + speed;
            if (deviceReplyLabel != null) {
                deviceReplyLabel.setText(lastBleNotification + "\n" + summary);
            }
        } catch (Exception ignored) { }
    }

    private String extractTransportPayload(byte[] packet) {
        if (packet == null || packet.length < 8) return packet == null ? "" : bytesToHex(packet);
        int control = packet[0] & 0xFF;
        boolean segmented = (control & 0x40) != 0;
        int marker = ((packet[2] & 0xFF) << 8) | (packet[3] & 0xFF);
        if (!segmented && marker == 0x8000) {
            int length = ((packet[4] & 0xFF) << 8) | (packet[5] & 0xFF);
            int start = (control & 0x03) == 1 ? 9 : 8;
            if (packet.length >= start && length > 0 && packet.length >= start + length) {
                byte[] payload = new byte[length];
                System.arraycopy(packet, start, payload, 0, length);
                return bytesToHex(payload);
            }
        }
        return bytesToHex(packet);
    }

    private String bytesToHex(byte[] bytes) {
        StringBuilder builder = new StringBuilder();
        for (byte value : bytes) {
            if (builder.length() > 0) builder.append(' ');
            builder.append(String.format(Locale.ROOT, "%02X", value & 0xFF));
        }
        return builder.toString();
    }

    private void drainBleCommandQueue() {
        if (commandWritePending || pendingBleFrames.isEmpty() || !gattConnected
                || bluetoothGatt == null || writeCharacteristic == null) return;

        byte[] frame = pendingBleFrames.remove(0);
        int properties = writeCharacteristic.getProperties();
        if ((properties & (BluetoothGattCharacteristic.PROPERTY_WRITE
                | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) == 0) {
            setEffectStatus("FF01 не поддерживает запись команд.", true);
            pendingBleFrames.clear();
            return;
        }
        int writeType = (properties & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
                ? BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                : BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT;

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
            setEffectStatus("Нет разрешения Bluetooth для отправки команды.", true);
        } catch (Exception e) {
            started = false;
            setEffectStatus("Ошибка отправки: " + safeMessage(e), true);
        }

        if (!started) {
            activeWriteFrame = null;
            commandWritePending = false;
            setEffectStatus("Android не принял BLE-команду. Повтори отправку.", true);
            return;
        }

        commandWritePending = true;
        if (writeType == BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) {
            handler.postDelayed(() -> {
                if (commandWritePending && activeWriteFrame == frame) {
                    commandWritePending = false;
                    activeWriteFrame = null;
                    setEffectStatus("BLE-запись выполнена. Реакцию ленты нужно подтвердить визуально.", false);
                    drainBleCommandQueue();
                }
            }, 180);
        }
    }

    private static final class EffectPreviewView extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private int model=1,speed=50,brightness=80,density=25,direction=1;
        private int[] palette={Color.RED,Color.YELLOW,Color.BLUE};
        private long started=SystemClock.uptimeMillis();
        EffectPreviewView(Context c){super(c);}
        void setScene(int m,int[] c,int s,int b,int den,int dir){
            if(model!=m)started=SystemClock.uptimeMillis();model=m;
            palette=c==null||c.length==0?new int[]{Color.RED,Color.YELLOW,Color.BLUE}:c.clone();
            speed=Math.max(1,Math.min(100,s));brightness=Math.max(1,Math.min(100,b));
            density=Math.max(1,Math.min(100,den));direction=dir==0?0:1;invalidate();
        }
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);float w=getWidth(),h=getHeight();canvas.drawColor(0xFF080B12);
            if(w<=0||h<=0)return;
            paint.setColor(0xFF171D28);canvas.drawRoundRect(dp(10),dp(10),w-dp(10),h-dp(10),dp(18),dp(18),paint);
            float t=(SystemClock.uptimeMillis()-started)/1000f,rate=.35f+speed/35f;
            int n=Math.max(18,Math.min(42,(int)(w/dp(12))));
            float left=dp(24),step=(w-2*left)/(n-1),y=h/2f,rad=Math.max(dp(3),Math.min(dp(7),step*.3f));
            float breathe=.25f+.75f*((float)Math.sin(t*rate*1.6f)+1f)/2f;
            for(int i=0;i<n;i++){
                float p=(float)i/(n-1),phase=(direction==1?p:1-p)*n,e=.9f;int ci=i%palette.length;
                switch(model){
                    case 1:e=.2f+.8f*((float)Math.sin(phase*.42f-t*rate*2)+1f)/2f;ci=mod(i+(int)(t*rate*2),palette.length);break;
                    case 2:case 17:case 18:case 73:e=tail(phase,t*rate*2.4f,n);ci=0;break;
                    case 3:case 5:e=.3f+.7f*((float)Math.sin(phase*.22f-t*rate)+1f)/2f;ci=mod(i/3+(int)(t*rate),palette.length);break;
                    case 4:case 8:e=mod(i/Math.max(2,density/12),2)==0?1:.18f;ci=mod(i/4+(int)(t*rate),palette.length);break;
                    case 6:case 20:case 48:case 49:case 50:case 72:e=chase(i,n,t*rate*2);ci=mod(i/3,palette.length);break;
                    case 7:case 15:case 23:case 24:e=Math.max(.1f,1-Math.min(1,Math.abs((float)Math.sin(phase*.3f+t*rate))*1.2f));break;
                    case 9:case 26:case 69:case 75:e=breathe;break;
                    case 10:e=(((int)(t*rate*3)&1)==(i&1))?1:.15f;break;
                    case 11:case 14:e=(((int)(t*rate*5)&1)==0)?1:.12f;ci=i%Math.min(2,palette.length);break;
                    case 12:case 13:case 60:case 61:case 65:case 66:case 67:case 68:case 71:e=.12f+.88f*(float)Math.pow((Math.sin((i+1)*7.19+t*rate*3.1)+1f)/2f,3);ci=mod(i+(int)(t*rate),palette.length);break;
                    case 16:case 64:case 76:case 77:e=(float)Math.pow((Math.sin(t*rate*5+i*.45f)+1f)/2f,2);ci=mod(i/2+(int)(t*rate),palette.length);break;
                    case 19:e=Math.max(.15f,(float)Math.pow((Math.sin(t*rate+p*3)+1f)/2f,2));ci=0;break;
                    case 21:case 22:case 74:e=.25f+.75f*((float)Math.sin(p*4+t*rate)+1f)/2f;ci=mod((int)(p*palette.length+t*rate),palette.length);break;
                    case 101:e=1;ci=Math.min(palette.length-1,(int)(p*palette.length));break;
                    case 102:e=1;ci=0;break;
                    default:e=.25f+.75f*((float)Math.sin(p*5+t*rate)+1f)/2f;ci=mod(i+(int)(t*rate),palette.length);
                }
                float intensity=Math.max(.04f,Math.min(1,e*brightness/100f));int c=palette[mod(ci,palette.length)];float x=left+i*step;
                paint.setColor(scale(c,intensity*.3f));canvas.drawCircle(x,y,rad*2.1f,paint);
                paint.setColor(scale(c,intensity));canvas.drawCircle(x,y,rad,paint);
                paint.setColor(scale(Color.WHITE,intensity*.55f));canvas.drawCircle(x,y,rad*.32f,paint);
            }
            postInvalidateDelayed(65);
        }
        private float tail(float p,float head,int n){float d=(p-head)%n;if(d<0)d+=n;d=Math.min(d,n-d);return Math.max(.16f,(float)Math.exp(-d/Math.max(2,n*.12f)));}
        private float chase(int i,int n,float head){float p=(head%n+n)%n,d=Math.abs(i-p);d=Math.min(d,n-d);return Math.max(.08f,1-d/Math.max(2,n*.18f));}
        private int mod(int a,int b){int r=a%b;return r<0?r+b:r;}
        private int scale(int c,float f){f=Math.max(0,Math.min(1,f));return Color.rgb(Math.round(Color.red(c)*f),Math.round(Color.green(c)*f),Math.round(Color.blue(c)*f));}
        private int dp(int v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    }

    private void showColorPickerDialog(int slot, Runnable onChanged) {
        int initial = customPalette[slot];
        int red = Color.red(initial), green = Color.green(initial), blue = Color.blue(initial);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(20), dp(8), dp(20), dp(4));
        View preview = new View(this);
        preview.setBackground(rounded(initial, 12, 0xFF66666F));
        panel.addView(preview, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(42)));
        SeekBar r = new SeekBar(this), g = new SeekBar(this), b = new SeekBar(this);
        addRgbPickerRow(panel, "Красный", r, red);
        addRgbPickerRow(panel, "Зелёный", g, green);
        addRgbPickerRow(panel, "Синий", b, blue);
        Runnable refresh = () -> preview.setBackground(rounded(
                Color.rgb(r.getProgress(), g.getProgress(), b.getProgress()), 12, 0xFF66666F));
        r.setOnSeekBarChangeListener(simpleSeekListener(refresh));
        g.setOnSeekBarChangeListener(simpleSeekListener(refresh));
        b.setOnSeekBarChangeListener(simpleSeekListener(refresh));
        new AlertDialog.Builder(this).setTitle("Выбор цвета " + (slot + 1))
                .setView(panel)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Готово", (dialog, which) -> {
                    customPalette[slot] = Color.rgb(r.getProgress(), g.getProgress(), b.getProgress());
                    if (onChanged != null) onChanged.run();
                    updateEffectPreview();
                    refreshPaletteButtons();
                }).show();
    }

    private void addRgbPickerRow(LinearLayout parent, String label, SeekBar seek, int value) {
        TextView title = text(label + ": " + value, 13, MUTED, false);
        parent.addView(title);
        seek.setMax(255);
        seek.setProgress(value);
        parent.addView(seek);
        seek.setTag(title);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                ((TextView) bar.getTag()).setText(label + ": " + progress);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
    }

    private SeekBar.OnSeekBarChangeListener simpleSeekListener(Runnable action) {
        return new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (bar.getTag() instanceof TextView) {
                    TextView title = (TextView) bar.getTag();
                    String current = title.getText().toString();
                    int separator = current.indexOf(':');
                    String label = separator >= 0 ? current.substring(0, separator) : "Канал";
                    title.setText(label + ": " + progress);
                }
                if (action != null) action.run();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        };
    }

    private JSONArray loadCustomEffects() {
        try {
            String raw = getSharedPreferences("zengge_effects", MODE_PRIVATE)
                    .getString("presets", "[]");
            return new JSONArray(raw);
        } catch (Exception ignored) { return new JSONArray(); }
    }

    private void saveCustomEffect(String name, int model, int[] colors, int speed, int brightness, int density, int direction) {
        try {
            JSONArray all = loadCustomEffects();
            JSONObject preset = new JSONObject();
            preset.put("name", name);
            preset.put("model", model);
            preset.put("speed", speed);
            preset.put("brightness", brightness);
            preset.put("density", density);
            preset.put("direction", direction);
            JSONArray palette = new JSONArray();
            for (int color : colors) palette.put(color);
            preset.put("colors", palette);
            all.put(preset);
            getSharedPreferences("zengge_effects", MODE_PRIVATE).edit()
                    .putString("presets", all.toString()).apply();
            setEffectStatus("Свой эффект «" + name + "» сохранён на телефоне.", false);
        } catch (Exception e) {
            setEffectStatus("Не удалось сохранить эффект: " + e.getMessage(), true);
        }
    }

    private void applySavedCustomEffect(JSONObject preset) {
        try {
            selectedEffectId = preset.optInt("model", 1);
            effectSpeed = preset.optInt("speed", 80);
            effectBrightness = preset.optInt("brightness", 80);
            effectDensity = preset.optInt("density", 25);
            effectDirection = preset.optInt("direction", 1);
            JSONArray colors = preset.optJSONArray("colors");
            if (colors != null) {
                for (int i = 0; i < Math.min(customPalette.length, colors.length()); i++) {
                    customPalette[i] = colors.optInt(i, customPalette[i]);
                }
            }
            showTab(1);
            refreshEffectControls();
            updateEffectPreview();
            applySelectedEffectWithPalette(customPalette);
        } catch (Exception e) {
            setEffectStatus("Не удалось загрузить сохранённый эффект.", true);
        }
    }

    private void applySelectedEffectWithPalette(int[] palette) {
        if (!gattConnected || bluetoothGatt == null || writeCharacteristic == null) {
            setEffectStatus("Сначала подключись к контроллеру во вкладке «Устройство».", true);
            return;
        }
        if (bleVersion < 0) {
            setEffectStatus("Не определена BLE-версия. Переподключись к контроллеру через поиск.", true);
            return;
        }
        if (controllerProductId != 0x00AD) {
            setEffectStatus("Редактор палитры сейчас поддерживает контроллер 0x00AD.", true);
            return;
        }
        byte[] raw = buildSymphonyCustomModeCommand(
                selectedEffectId, effectSpeed, effectBrightness, effectDensity, effectDirection, palette);
        pendingBleFrames.add(encodeUpperTransport(raw, 0x0B));
        setEffectStatus("Отправляю свой эффект · модель " + selectedEffectId
                + " · " + palette.length + " цветов…", false);
        drainBleCommandQueue();
    }

    private void refreshPaletteButtons() {
        for(int i=0;i<paletteButtons.size()&&i<customPalette.length;i++){
            Button b=paletteButtons.get(i);
            if(b!=null&&b.getParent()!=null)b.setBackground(rounded(customPalette[i],10,0xFF777780));
        }
    }
    private void setEffectStatus(String message, boolean warning) {
        if (effectStatus != null && effectStatus.getParent() != null) {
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
                    notifyCharacteristic = null;
                    notificationsReady = false;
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
                            "Запрашиваю BLE-профиль контроллера 3F54…", true);
                    updateDeviceButton();
                    boolean started;
                    try { started = gatt.discoverServices(); }
                    catch (SecurityException e) { started = false; }
                    if (!started) setConnectionStatus("Не удалось запросить службы",
                            "Соединение есть, но Android не запустил обнаружение GATT-служб.", false);
                } else if (newState == BluetoothGatt.STATE_DISCONNECTED) {
                    connecting = false;
                    gattConnected = false;
                    writeCharacteristic = null;
                    notifyCharacteristic = null;
                    notificationsReady = false;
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
                            "Связь BLE есть, но служба FFFF отсутствует.", false);
                    return;
                }
                writeCharacteristic = service.getCharacteristic(ZENGGE_WRITE_UUID);
                notifyCharacteristic = service.getCharacteristic(ZENGGE_READ_UUID);
                if (writeCharacteristic == null) {
                    setConnectionStatus("Профиль неполный",
                            "Служба FFFF найдена, но характеристика записи FF01 отсутствует.", false);
                    return;
                }
                int props = writeCharacteristic.getProperties();
                if ((props & (BluetoothGattCharacteristic.PROPERTY_WRITE
                        | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) == 0) {
                    setConnectionStatus("FF01 не поддерживает запись",
                            "У характеристики FF01 нет свойства записи.", false);
                    return;
                }
                int requestedMtu = bleVersion >= 8 ? 512 : 186;
                setConnectionStatus("BLE-служба найдена",
                        "FF01 готова. Запрашиваю MTU " + requestedMtu
                                + (bleVersion >= 8 ? " (BLE v8+)." : " (BLE v0)."), true);
                try {
                    if (!gatt.requestMtu(requestedMtu)) enableNotifications(gatt);
                } catch (SecurityException e) {
                    enableNotifications(gatt);
                } catch (Exception e) {
                    enableNotifications(gatt);
                }
            });
        }

        @Override
        public void onMtuChanged(BluetoothGatt gatt, int mtu, int status) {
            if (gatt != bluetoothGatt) return;
            runOnUiThread(() -> {
                if (status == BluetoothGatt.GATT_SUCCESS) negotiatedMtu = mtu;
                else negotiatedMtu = 23;
                enableNotifications(gatt);
            });
        }

        @Override
        public void onDescriptorWrite(BluetoothGatt gatt, BluetoothGattDescriptor descriptor, int status) {
            if (gatt != bluetoothGatt || !CCCD_UUID.equals(descriptor.getUuid())) return;
            runOnUiThread(() -> {
                notificationsReady = status == BluetoothGatt.GATT_SUCCESS;
                setConnectionStatus(
                        notificationsReady ? "Контроллер 3F54 подключён" : "Контроллер подключён без уведомлений",
                        "FF01 запись доступна · MTU " + negotiatedMtu
                                + (notificationsReady ? " · FF02 уведомления включены." : " · FF02 не удалось включить."),
                        notificationsReady);
                updateDeviceButton();
            });
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic) {
            if (gatt != bluetoothGatt || !ZENGGE_READ_UUID.equals(characteristic.getUuid())) return;
            byte[] value = characteristic.getValue();
            if (value != null) {
                String received = bytesToHex(value);
                String payload = extractTransportPayload(value);
                updateControllerIdentityFromState(payload);
                String shown = "FF02: " + payload + " (пакет " + received + ")";
                runOnUiThread(() -> {
                    lastBleNotification = shown;
                    if (deviceReplyLabel != null && deviceReplyLabel.getParent() != null) deviceReplyLabel.setText(shown);
                    if (effectStatus != null) setEffectStatus(shown, false);
                    else setConnectionStatus("Получен ответ контроллера", shown, true);
                });
            }
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic, byte[] value) {
            if (gatt != bluetoothGatt || !ZENGGE_READ_UUID.equals(characteristic.getUuid()) || value == null) return;
            String received = bytesToHex(value);
            String payload = extractTransportPayload(value);
                updateControllerIdentityFromState(payload);
            String shown = "FF02: " + payload + " (пакет " + received + ")";
            runOnUiThread(() -> {
                lastBleNotification = shown;
                if (deviceReplyLabel != null && deviceReplyLabel.getParent() != null) deviceReplyLabel.setText(shown);
                if (effectStatus != null) setEffectStatus(shown, false);
                else setConnectionStatus("Получен ответ контроллера", shown, true);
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
                    setEffectStatus("Ошибка записи FF01 (GATT " + status + ").", true);
                    return;
                }
                setEffectStatus("Android подтвердил запись FF01. Реакцию ленты нужно подтвердить визуально.", false);
                handler.postDelayed(MainActivity.this::drainBleCommandQueue, 70);
            });
        }
    };

    private void enableNotifications(BluetoothGatt gatt) {
        if (gatt != bluetoothGatt) return;
        BluetoothGattService service = gatt.getService(ZENGGE_SERVICE_UUID);
        if (service == null) return;
        if (notifyCharacteristic == null) notifyCharacteristic = service.getCharacteristic(ZENGGE_READ_UUID);
        if (notifyCharacteristic == null) {
            notificationsReady = false;
            setConnectionStatus("Контроллер подключён",
                    "FF01 запись готова · MTU " + negotiatedMtu + " · FF02 не найдена.", true);
            updateDeviceButton();
            return;
        }
        int properties = notifyCharacteristic.getProperties();
        boolean canNotify = (properties & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0;
        boolean canIndicate = (properties & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0;
        if (!canNotify && !canIndicate) {
            notificationsReady = false;
            setConnectionStatus("Контроллер подключён",
                    "FF01 запись готова · MTU " + negotiatedMtu + " · FF02 без Notify/Indicate.", true);
            updateDeviceButton();
            return;
        }
        try {
            if (!gatt.setCharacteristicNotification(notifyCharacteristic, true)) {
                notificationsReady = false;
                setConnectionStatus("Уведомления FF02 не включены",
                        "Запись FF01 доступна, MTU " + negotiatedMtu + ".", false);
                return;
            }
            BluetoothGattDescriptor descriptor = notifyCharacteristic.getDescriptor(CCCD_UUID);
            if (descriptor == null) {
                notificationsReady = false;
                setConnectionStatus("Уведомления FF02 недоступны",
                        "CCCD не найден. Запись команд FF01 остаётся доступной.", false);
                return;
            }
            byte[] value = canNotify
                    ? BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    : BluetoothGattDescriptor.ENABLE_INDICATION_VALUE;
            boolean started;
            if (Build.VERSION.SDK_INT >= 33) {
                started = gatt.writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS;
            } else {
                descriptor.setValue(value);
                started = gatt.writeDescriptor(descriptor);
            }
            if (!started) {
                notificationsReady = false;
                setConnectionStatus("Не удалось включить FF02",
                        "Запись FF01 доступна. MTU " + negotiatedMtu + ".", false);
            }
        } catch (SecurityException e) {
            notificationsReady = false;
            setConnectionStatus("Нет разрешения Bluetooth",
                    "Разреши доступ к устройствам поблизости.", false);
        } catch (Exception e) {
            notificationsReady = false;
            setConnectionStatus("Ошибка настройки FF02", safeMessage(e), false);
        }
        updateDeviceButton();
    }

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
        notifyCharacteristic = null;
        notificationsReady = false;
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

    private void readControllerAdvertisement(ScanRecord record) {
        if (record == null) return;

        // Newer ZENGGE firmware puts the identity header into service data under FFFF.
        // Layout: BLE version at byte 3, product ID at 10..11, LED version at 13.
        try {
            byte[] ffff = record.getServiceData(new ParcelUuid(ZENGGE_SERVICE_UUID));
            if (ffff != null && (ffff.length == 16 || ffff.length == 29)) {
                int parsedBleVersion = ffff[3] & 0xFF;
                int parsedProduct = ((ffff[10] & 0xFF) << 8) | (ffff[11] & 0xFF);
                int parsedLedVersion = ffff[13] & 0xFF;
                if (parsedProduct != 0) {
                    bleVersion = parsedBleVersion;
                    controllerProductId = parsedProduct;
                    ledVersion = parsedLedVersion;
                    productIdFromAdvert = true;
                    return;
                }
            }
        } catch (Exception ignored) { }

        // Older ZENGGE devices use a 14-byte service record on 5A00/5B00/5C00.
        try {
            Map<ParcelUuid, byte[]> serviceData = record.getServiceData();
            if (serviceData != null) {
                for (Map.Entry<ParcelUuid, byte[]> entry : serviceData.entrySet()) {
                    String uuid = entry.getKey().getUuid().toString().toUpperCase(Locale.ROOT);
                    if (!(uuid.startsWith("00005A") || uuid.startsWith("00005B")
                            || uuid.startsWith("00005C"))) continue;
                    byte[] data = entry.getValue();
                    if (data != null && data.length == 14) {
                        int parsedProduct = ((data[8] & 0xFF) << 8) | (data[9] & 0xFF);
                        if (parsedProduct != 0) {
                            bleVersion = data[1] & 0xFF;
                            controllerProductId = parsedProduct;
                            ledVersion = data[11] & 0xFF;
                            productIdFromAdvert = true;
                            return;
                        }
                    }
                }
            }
        } catch (Exception ignored) { }

        // Legacy manufacturer-specific record: 27 bytes after the company identifier.
        try {
            SparseArray<byte[]> manufacturer = record.getManufacturerSpecificData();
            if (manufacturer == null) return;
            for (int i = 0; i < manufacturer.size(); i++) {
                int companyId = manufacturer.keyAt(i);
                byte[] data = manufacturer.valueAt(i);
                if (companyId < 0x5A00 || companyId > 0x5CFF || data == null || data.length != 27) continue;
                int parsedProduct = ((data[8] & 0xFF) << 8) | (data[9] & 0xFF);
                if (parsedProduct == 0) continue;
                bleVersion = data[1] & 0xFF;
                controllerProductId = parsedProduct;
                ledVersion = data[11] & 0xFF;
                productIdFromAdvert = true;
                return;
            }
        } catch (Exception ignored) { }
    }

    private void handleScanResult(ScanResult result) {
        String address = "неизвестный адрес";
        String name = null;
        try {
            address = result.getDevice().getAddress();
            name = result.getDevice().getName();
        } catch (SecurityException ignored) { }

        ScanRecord record = result.getScanRecord();
        readControllerAdvertisement(record);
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
        if (statusTitle != null && statusTitle.getParent() != null) statusTitle.setText(title);
        if (statusSubtitle != null && statusSubtitle.getParent() != null) statusSubtitle.setText(subtitle);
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

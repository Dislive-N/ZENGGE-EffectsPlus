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
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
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
    // A MAC connection must scan first so BLE/product versions are known before E1 commands.
    private boolean connectKnownMacAfterScan = false;
    private static final UUID CCCD_UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    // Firmware string shown by the original app contains 00AD for controller 3F54.
    // Manufacturer/service advertisement data overrides this fallback when scanned.
    private int controllerProductId = 0x00AD;
    private String controllerBleName = "";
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
    private static final int MAX_EFFECT_COLORS = 16;
    private int selectedEffectId = 1;
    private int effectSpeed = 50;
    // E1 01 examples use density 100 as the full-strength default.
    private int effectDensity = 100;
    private int effectBrightness = 80;
    private int foregroundPercent = 100;
    private int backgroundPercent = 100;
    private int effectDirection = 1; // E1 01: 1=right, 2=left, 3-6=open/close patterns.
    private int effectBackgroundColor = Color.BLACK;
    private int[] customPalette = {Color.WHITE};
    private final List<Button> paletteButtons = new ArrayList<>();
    private TextView effectStatus;
    private TextView effectIdLabel;
    private TextView selectedEffectLabel;
    private LinearLayout effectSettingsCard;
    private LinearLayout paletteEditorContainer;
    private LinearLayout nativePaletteCard;
    private EffectPreviewView effectPreviewView;
    private int classicCategory = 0; // 0 = 100 factory effects, 1 = 10 colour effects.
    private int classicEffectId = 1;
    private int classicSettledId = 1;
    private HorizontalScrollView classicCarouselScroll;
    private LinearLayout classicCarouselRow;
    private TextView classicSelectionLabel;
    private static final int PROGRAM_BREATHING = 0;
    private static final int PROGRAM_RAINBOW = 1;
    private static final int PROGRAM_COLOR_RUNNER = 2;
    private static final int PROGRAM_PENDULUM = 3;
    private static final int PROGRAM_BEACON = 4;
    private boolean dynamicProgramRunning = false;
    private int dynamicProgramType = -1;
    private int dynamicProgramStep = 0;
    private Runnable dynamicProgramTask;
    private TextView dynamicProgramStatus;
    private Button dynamicProgramStopButton;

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
            if (connectKnownMacAfterScan && !targetFound) {
                connectKnownMacAfterScan = false;
                setConnectionStatus("BLE-реклама не найдена",
                        "Подключаюсь по сохранённому MAC. Для новых встроенных эффектов всё равно потребуется определить BLE-версию обычным поиском.", false);
                connectKnownMacDirect();
                return;
            }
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
        int nextTab = Math.max(0, Math.min(3, index));
        if (dynamicProgramRunning && nextTab != 1) stopDynamicProgram(false);
        selectedTab = nextTab;
        rebuildTabs();
        content.removeAllViews();
        effectStatus = null; effectIdLabel = null; selectedEffectLabel = null;
        effectSettingsCard = null; paletteEditorContainer = null; nativePaletteCard = null;
        effectPreviewView = null; deviceReplyLabel = null;
        dynamicProgramStatus = null; dynamicProgramStopButton = null;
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
        effectPreviewView.setScene(101, new int[]{customPalette[0]}, Color.BLACK,
                100, 100, effectSpeed, 0, 1, effectBrightness);
        panel.addView(effectPreviewView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(104)));
        Button choose = primaryButton("Выбрать RGB-цвет");
        choose.setOnClickListener(v -> showColorPickerDialog(0, () ->
                effectPreviewView.setScene(101, new int[]{customPalette[0]},
                        Color.BLACK, 100, 100, effectSpeed, 0, 1, effectBrightness)));
        panel.addView(choose, fullWidthParams(dp(46)));
        addParameterSlider(panel, "Яркость", effectBrightness, value -> effectBrightness = value, false);
        effectStatus = text(gattConnected ? "Контроллер подключён." : "Сначала подключись к контроллеру.",
                12, gattConnected ? 0xFF35C77A : 0xFFFFC078, false);
        panel.addView(effectStatus);
        Button apply = primaryButton("Применить цвет к ленте");
        apply.setOnClickListener(v ->
                applySelectedEffectWithPalette(101, new int[]{customPalette[0]}));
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
                    effectPreviewView.setScene(101, new int[]{color}, Color.BLACK, 100, 100, effectSpeed, 0, 1, effectBrightness);
                });
            }
            quick.addView(row);
        }
        content.addView(quick);
        content.addView(text("Предпросмотр — имитация; физический оттенок зависит от калибровки самой ленты.", 12, MUTED, false));
    }

    private boolean isIotbtController() {
        return controllerBleName.trim().toUpperCase(Locale.ROOT).startsWith("IOTBT");
    }

    private boolean usesClassicModeLibrary() {
        // Keep the carousel editor available after connection as well.
        // IOTBT devices expose only the E1 01 built-in effects category;
        // the 0x42/0x41 factory and colour commands remain hidden for them.
        return controllerProductId == 0x00AD;
    }


    private void showClassicDiyPage() {
        addSection("Предпросмотр гирлянды");
        LinearLayout previewCard = card();
        selectedEffectLabel = text("Эффект 1", 15, TEXT, true);
        previewCard.addView(selectedEffectLabel);
        effectPreviewView = new EffectPreviewView(this);
        previewCard.addView(effectPreviewView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(118)));
        previewCard.addView(text("Показываются выбранные цвета и схема гирлянды. Точную анимацию заводского режима формирует контроллер.",
                11, MUTED, false));
        content.addView(previewCard);

        addSection("Библиотека эффектов");
        boolean iotbtController = isIotbtController();
        if (iotbtController) classicCategory = 2;
        LinearLayout categories = new LinearLayout(this);
        categories.setOrientation(LinearLayout.HORIZONTAL);
        Button dynamic = primaryButton("Обычные");
        Button colored = primaryButton("Цветовые");
        Button nativeModes = primaryButton("Встроенные");
        // Always show the full category bar. On IOTBT, ordinary 0x42/0x41
        // commands may be unsupported, but hiding the categories makes the editor
        // look incomplete and prevents users from seeing the available sections.
        Button[] categoryButtons = new Button[]{dynamic, colored, nativeModes};
        for (int i = 0; i < categoryButtons.length; i++) {
            final int category = i;
            Button categoryButton = categoryButtons[i];
            categoryButton.setTextSize(11);
            categoryButton.setAlpha(classicCategory == category ? 1f : 0.55f);
            LinearLayout.LayoutParams categoryParams =
                    new LinearLayout.LayoutParams(0, dp(46), 1f);
            categoryParams.setMargins(dp(2), 0, dp(2), 0);
            categories.addView(categoryButton, categoryParams);
            categoryButton.setOnClickListener(v -> {
                if (dynamicProgramRunning) stopDynamicProgram(false);
                classicCategory = category;
                for (int j = 0; j < categoryButtons.length; j++) {
                    categoryButtons[j].setAlpha(j == category ? 1f : 0.55f);
                }
                refreshClassicCarousel();
                refreshClassicControls();
            });
        }
        content.addView(categories);
        if (iotbtController) {
            TextView profileHint = text(
                    "Профиль IOTBT: все категории показаны. Встроенные E1 01 предназначены для этого профиля; команды обычных 0x42 и цветовых 0x41 режимов могут не поддерживаться контроллером.",
                    11, MUTED, false);
            profileHint.setPadding(dp(2), dp(6), dp(2), 0);
            content.addView(profileHint);
        }

        LinearLayout selector = new LinearLayout(this);
        selector.setGravity(Gravity.CENTER_VERTICAL);
        Button previous = primaryButton("‹"); previous.setTextSize(24);
        selector.addView(previous, new LinearLayout.LayoutParams(dp(42), dp(54)));
        classicCarouselScroll = new HorizontalScrollView(this);
        classicCarouselScroll.setHorizontalScrollBarEnabled(false);
        classicCarouselRow = new LinearLayout(this);
        classicCarouselRow.setOrientation(LinearLayout.HORIZONTAL);
        classicCarouselScroll.addView(classicCarouselRow);
        selector.addView(classicCarouselScroll, new LinearLayout.LayoutParams(0, dp(68), 1f));
        Button next = primaryButton("›"); next.setTextSize(24);
        selector.addView(next, new LinearLayout.LayoutParams(dp(42), dp(54)));
        previous.setOnClickListener(v -> changeClassicSelection(-1));
        next.setOnClickListener(v -> changeClassicSelection(1));
        content.addView(selector);
        classicSelectionLabel = text("", 13, BLUE, true);
        classicSelectionLabel.setGravity(Gravity.CENTER);
        classicSelectionLabel.setPadding(0, dp(4), 0, dp(8));
        content.addView(classicSelectionLabel);
        refreshClassicCarousel();

        addSection("Редактор эффекта");
        effectSettingsCard = card();
        content.addView(effectSettingsCard);

        nativePaletteCard = card();
        nativePaletteCard.addView(text("Цвета встроенного эффекта", 14, TEXT, true));
        paletteEditorContainer = new LinearLayout(this);
        paletteEditorContainer.setOrientation(LinearLayout.VERTICAL);
        nativePaletteCard.addView(paletteEditorContainer);
        nativePaletteCard.addView(text(
                "Эффект E1 01 отправляется одной командой прямо в контроллер. После принятия команды анимацию выполняет прошивка, поэтому приложение можно закрыть. Если прошивка не поддерживает этот режим, лента может не переключиться.",
                11, MUTED, false));
        Button nativeApply = primaryButton("Применить встроенный эффект");
        nativeApply.setOnClickListener(v -> applySelectedEffect());
        nativePaletteCard.addView(nativeApply, fullWidthParams(dp(46)));
        nativePaletteCard.setVisibility(View.GONE);
        content.addView(nativePaletteCard);

        refreshClassicControls();

        addSection("Мои эффекты");
        LinearLayout saved = card();
        JSONArray presets = loadCustomEffects();
        int shown = 0;
        for (int i = 0; i < presets.length(); i++) {
            JSONObject preset = presets.optJSONObject(i);
            if (preset == null || !preset.optBoolean("classicEditor", false)) continue;
            final JSONObject selected = preset;
            Button savedButton = primaryButton(preset.optString("name", "Мой эффект"));
            saved.addView(savedButton, fullWidthParams(dp(42)));
            savedButton.setOnClickListener(v -> applySavedCustomEffect(selected));
            shown++;
        }
        if (shown == 0) saved.addView(text("Сохранённые эффекты появятся здесь.", 12, MUTED, false));
        content.addView(saved);

        EditText presetName = new EditText(this);
        presetName.setSingleLine(true); presetName.setHint("Название своего эффекта");
        presetName.setTextColor(TEXT); presetName.setHintTextColor(MUTED);
        presetName.setTextSize(14); presetName.setPadding(dp(10), dp(8), dp(10), dp(8));
        content.addView(presetName);
        Button save = primaryButton("Сохранить настройки эффекта");
        save.setOnClickListener(v -> {
            String name = presetName.getText().toString().trim();
            if (name.isEmpty()) name = "Мой эффект " + (loadCustomEffects().length() + 1);
            saveClassicPreset(name);
            Toast.makeText(this, "Эффект сохранён", Toast.LENGTH_SHORT).show();
            showTab(1);
        });
        content.addView(save, fullWidthParams(dp(46)));

        Button query = primaryButton("Прочитать состояние контроллера");
        query.setOnClickListener(v -> sendStateQuery());
        content.addView(query, fullWidthParams(dp(48)));
    }

    private void addDynamicProgramControls() {
        addSection("Новые динамические эффекты");
        LinearLayout programs = card();
        dynamicProgramStatus = text("Программа не запущена.", 12, MUTED, false);
        programs.addView(dynamicProgramStatus);
        programs.addView(text(
                "Эти режимы создаются приложением из поддерживаемых команд контроллера. Для работы на ленте оставь приложение открытым и подключённым по Bluetooth.",
                11, MUTED, false));
        addProgramButton(programs, "Дыхание", "Плавное изменение яркости", PROGRAM_BREATHING);
        addProgramButton(programs, "Радужное свечение", "Плавная смена сплошного цвета", PROGRAM_RAINBOW);
        addProgramButton(programs, "Цветной бегунок", "Бегущая точка меняет цвет", PROGRAM_COLOR_RUNNER);
        addProgramButton(programs, "Маятник", "Бегущая точка меняет направление", PROGRAM_PENDULUM);
        addProgramButton(programs, "Маяк", "Чередование бегущей точки и сплошного света", PROGRAM_BEACON);
        dynamicProgramStopButton = primaryButton("Остановить программу");
        dynamicProgramStopButton.setEnabled(false);
        dynamicProgramStopButton.setAlpha(0.45f);
        dynamicProgramStopButton.setOnClickListener(v -> stopDynamicProgram(true));
        programs.addView(dynamicProgramStopButton, fullWidthParams(dp(44)));
        content.addView(programs);
    }

    private void addProgramButton(LinearLayout parent, String title, String subtitle, int type) {
        Button button = primaryButton(title + "  ·  " + subtitle);
        button.setTextSize(13);
        button.setAllCaps(false);
        button.setOnClickListener(v -> startDynamicProgram(type));
        parent.addView(button, fullWidthParams(dp(46)));
    }

    private void startDynamicProgram(int type) {
        stopDynamicProgram(false);
        dynamicProgramType = type;
        dynamicProgramStep = 0;
        dynamicProgramRunning = true;
        classicCategory = 1;
        refreshClassicCarousel();
        refreshClassicControls();
        if (dynamicProgramStopButton != null) {
            dynamicProgramStopButton.setEnabled(true);
            dynamicProgramStopButton.setAlpha(1f);
        }
        String name = dynamicProgramName(type);
        if (dynamicProgramStatus != null) {
            dynamicProgramStatus.setText("Запущено: " + name);
            dynamicProgramStatus.setTextColor(0xFF35C77A);
        }
        selectedEffectLabel.setText(name);
        if (classicSelectionLabel != null) classicSelectionLabel.setText("Дополнительная программа · " + name);
        runDynamicProgramStep();
    }

    private String dynamicProgramName(int type) {
        switch (type) {
            case PROGRAM_BREATHING: return "Дыхание";
            case PROGRAM_RAINBOW: return "Радужное свечение";
            case PROGRAM_COLOR_RUNNER: return "Цветной бегунок";
            case PROGRAM_PENDULUM: return "Маятник";
            case PROGRAM_BEACON: return "Маяк";
            default: return "Динамический эффект";
        }
    }

    private void runDynamicProgramStep() {
        if (!dynamicProgramRunning) return;
        int step = dynamicProgramStep++;
        int mode = 1;
        int color = customPalette[0];
        int background = effectBackgroundColor;
        int direction = effectDirection;
        int speed = effectSpeed;
        int brightness = effectBrightness;
        long delayMs = 1000L;

        switch (dynamicProgramType) {
            case PROGRAM_BREATHING: {
                int phase = step % 38;
                int ramp = phase <= 19 ? phase : 38 - phase;
                brightness = 10 + ramp * 4;
                mode = 1;
                delayMs = 240L;
                break;
            }
            case PROGRAM_RAINBOW: {
                float[] hsv = new float[]{(step * 12f) % 360f, 1f, 1f};
                color = Color.HSVToColor(hsv);
                mode = 1;
                brightness = effectBrightness;
                delayMs = 850L;
                break;
            }
            case PROGRAM_COLOR_RUNNER: {
                float[] hsv = new float[]{(step * 30f) % 360f, 1f, 1f};
                color = Color.HSVToColor(hsv);
                mode = 2;
                speed = Math.max(45, effectSpeed);
                delayMs = 1400L;
                break;
            }
            case PROGRAM_PENDULUM:
                mode = 2;
                direction = (step & 1) == 0 ? 1 : 2;
                speed = Math.max(45, effectSpeed);
                delayMs = 2200L;
                break;
            case PROGRAM_BEACON:
                mode = (step & 1) == 0 ? 2 : 1;
                speed = Math.max(45, effectSpeed);
                delayMs = 1700L;
                break;
            default:
                stopDynamicProgram(false);
                return;
        }

        if (effectPreviewView != null) {
            effectPreviewView.setClassicScene(1, mode, new int[]{color}, background,
                    speed, direction, brightness, foregroundPercent, backgroundPercent);
        }
        if (selectedEffectLabel != null) selectedEffectLabel.setText(dynamicProgramName(dynamicProgramType));
        sendDynamicProgramFrame(mode, color, background, speed, direction, brightness);
        dynamicProgramTask = this::runDynamicProgramStep;
        handler.postDelayed(dynamicProgramTask, delayMs);
    }

    private void sendDynamicProgramFrame(int mode, int foregroundColor, int backgroundColor,
                                         int speed, int direction, int brightness) {
        if (!gattConnected || bluetoothGatt == null || writeCharacteristic == null || bleVersion < 0
                || controllerProductId != 0x00AD
                || controllerBleName.trim().toUpperCase(Locale.ROOT).startsWith("IOTBT")) {
            if (dynamicProgramStep == 1 && dynamicProgramStatus != null) {
                dynamicProgramStatus.setText("Предпросмотр работает. Подключи совместимый контроллер, чтобы передавать эффект на ленту.");
                dynamicProgramStatus.setTextColor(0xFFFFC078);
            }
            return;
        }
        byte[] raw = buildSettledEffectCommand(mode, foregroundColor, backgroundColor,
                speed, direction, foregroundPercent, backgroundPercent, brightness);
        // Keep only the newest animation frame if the controller is still processing
        // the previous write. This prevents a slow BLE link from building a stale queue.
        pendingBleFrames.clear();
        pendingBleFrames.add(encodeUpperTransport(raw, 0x0B));
        drainBleCommandQueue();
    }

    private void stopDynamicProgram(boolean userInitiated) {
        if (!dynamicProgramRunning) return;
        dynamicProgramRunning = false;
        if (dynamicProgramTask != null) handler.removeCallbacks(dynamicProgramTask);
        dynamicProgramTask = null;
        pendingBleFrames.clear();
        dynamicProgramType = -1;
        if (dynamicProgramStopButton != null) {
            dynamicProgramStopButton.setEnabled(false);
            dynamicProgramStopButton.setAlpha(0.45f);
        }
        if (dynamicProgramStatus != null) {
            dynamicProgramStatus.setText("Программа остановлена.");
            dynamicProgramStatus.setTextColor(MUTED);
        }
        if (selectedEffectLabel != null) selectedEffectLabel.setText(classicEffectName());
        if (classicSelectionLabel != null) {
            classicSelectionLabel.setText("Режим с цветами · " + classicEffectName());
        }
        if (effectPreviewView != null) updateClassicPreview();
    }

    private int currentClassicId() {
        if (classicCategory == 0) return classicEffectId;
        if (classicCategory == 1) return classicSettledId;
        return selectedEffectId;
    }

    private String classicEffectName() {
        if (classicCategory == 0) return "Эффект " + classicEffectId;
        if (classicCategory == 1) {
            if (classicSettledId == 1) return "Постоянный цвет";
            if (classicSettledId == 2) return "Бегущая точка";
            return "Статический эффект " + classicSettledId;
        }
        return effectSpec(selectedEffectId).name;
    }

    private void changeClassicSelection(int delta) {
        if (dynamicProgramRunning) stopDynamicProgram(false);
        if (classicCategory == 0) {
            classicEffectId = ((classicEffectId - 1 + delta + 100) % 100) + 1;
        } else if (classicCategory == 1) {
            classicSettledId = ((classicSettledId - 1 + delta + 10) % 10) + 1;
        } else {
            selectedEffectId = ((selectedEffectId - 1 + delta + 22) % 22) + 1;
        }
        refreshClassicCarousel();
        refreshClassicControls();
        if (classicCategory == 2) applySelectedEffect(); else applyClassicEffect();
    }

    private void refreshClassicCarousel() {
        if (classicCarouselRow == null) return;
        classicCarouselRow.removeAllViews();
        int selected = currentClassicId();
        int count = classicCategory == 0 ? 100 : (classicCategory == 1 ? 10 : 22);
        for (int i = 1; i <= count; i++) {
            final int itemId = i;
            boolean active = i == selected;
            String label;
            if (classicCategory == 0) {
                label = String.format(Locale.ROOT, "%02d", i);
            } else if (classicCategory == 1) {
                label = i == 1 ? "Цвет" : (i == 2 ? "Точка" : String.valueOf(i));
            } else {
                label = effectSpec(i).name;
            }
            TextView item = text(label, classicCategory == 2 ? 11 : 14,
                    active ? TEXT : MUTED, active);
            item.setGravity(Gravity.CENTER);
            item.setMaxLines(2);
            item.setPadding(dp(6), dp(6), dp(6), dp(6));
            item.setBackground(rounded(active ? 0x442196F3 : ROW, 10, active ? BLUE : DIVIDER));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    dp(classicCategory == 2 ? 126 : 66), dp(50));
            lp.setMargins(dp(3), dp(7), dp(3), dp(7));
            classicCarouselRow.addView(item, lp);
            item.setOnClickListener(v -> {
                if (dynamicProgramRunning) stopDynamicProgram(false);
                if (classicCategory == 0) classicEffectId = itemId;
                else if (classicCategory == 1) classicSettledId = itemId;
                else selectedEffectId = itemId;
                refreshClassicCarousel();
                refreshClassicControls();
                if (classicCategory == 2) applySelectedEffect(); else applyClassicEffect();
            });
        }
        if (selectedEffectLabel != null) selectedEffectLabel.setText(classicEffectName());
        if (classicSelectionLabel != null) {
            String categoryName = classicCategory == 0 ? "Заводской режим · "
                    : (classicCategory == 1 ? "Цветовой режим · " : "Встроенный эффект E1 01 · ");
            classicSelectionLabel.setText(categoryName + classicEffectName());
        }
        if (classicCarouselScroll != null) classicCarouselScroll.post(() -> {
            if (classicCarouselRow != null && selected - 1 < classicCarouselRow.getChildCount()) {
                View child = classicCarouselRow.getChildAt(selected - 1);
                classicCarouselScroll.smoothScrollTo(Math.max(0, child.getLeft()
                        - (classicCarouselScroll.getWidth() - child.getWidth()) / 2), 0);
            }
        });
    }

    private void refreshClassicControls() {
        if (effectSettingsCard == null) return;
        if (classicCategory == 2) {
            if (nativePaletteCard != null) nativePaletteCard.setVisibility(View.VISIBLE);
            refreshEffectControls();
            refreshPaletteEditor();
            return;
        }
        if (nativePaletteCard != null) nativePaletteCard.setVisibility(View.GONE);
        effectSettingsCard.removeAllViews();
        effectSettingsCard.addView(text(classicEffectName(), 16, TEXT, true));
        addParameterSlider(effectSettingsCard, "Скорость", effectSpeed, value -> effectSpeed = value, true);
        addParameterSlider(effectSettingsCard, "Яркость цветов", effectBrightness, value -> effectBrightness = value, true);

        LinearLayout colorRow = new LinearLayout(this);
        colorRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout fg = new LinearLayout(this); fg.setOrientation(LinearLayout.VERTICAL);
        fg.addView(text("Передний цвет", 12, MUTED, false));
        Button fgButton = new Button(this); fgButton.setText(" ");
        fgButton.setBackground(rounded(customPalette[0], 12, 0xFF888888));
        fg.addView(fgButton, new LinearLayout.LayoutParams(dp(72), dp(42)));
        fgButton.setOnClickListener(v -> {
            if (dynamicProgramRunning) stopDynamicProgram(false);
            showRgbColorDialog(customPalette[0], "Передний цвет", value -> {
            customPalette[0] = value; refreshClassicControls(); updateClassicPreview();
            });
        });
        LinearLayout bg = new LinearLayout(this); bg.setOrientation(LinearLayout.VERTICAL);
        bg.setPadding(dp(18), 0, 0, 0);
        bg.addView(text("Фоновый цвет", 12, MUTED, false));
        Button bgButton = new Button(this); bgButton.setText(" ");
        bgButton.setBackground(rounded(effectBackgroundColor, 12, 0xFF888888));
        bg.addView(bgButton, new LinearLayout.LayoutParams(dp(72), dp(42)));
        bgButton.setOnClickListener(v -> {
            if (dynamicProgramRunning) stopDynamicProgram(false);
            showRgbColorDialog(effectBackgroundColor, "Фоновый цвет", value -> {
            effectBackgroundColor = value; refreshClassicControls(); updateClassicPreview();
            });
        });
        colorRow.addView(fg); colorRow.addView(bg); effectSettingsCard.addView(colorRow);
        addParameterSlider(effectSettingsCard, "Интенсивность переднего цвета", foregroundPercent,
                value -> foregroundPercent = value, true);
        addParameterSlider(effectSettingsCard, "Интенсивность фонового цвета", backgroundPercent,
                value -> backgroundPercent = value, true);

        Button direction = primaryButton("Направление: " + (effectDirection == 1 ? "Вперёд →" : "Назад ←"));
        direction.setOnClickListener(v -> {
            if (dynamicProgramRunning) stopDynamicProgram(false);
            effectDirection = effectDirection == 1 ? 2 : 1;
            direction.setText("Направление: " + (effectDirection == 1 ? "Вперёд →" : "Назад ←"));
            updateClassicPreview(); applyClassicEffect();
        });
        effectSettingsCard.addView(direction, fullWidthParams(dp(44)));
        TextView note = text(classicCategory == 0
                ? "Рисунок обычного заводского эффекта создаёт контроллер; выбранные цвета передаются отдельной командой."
                : "Цветовые режимы используют передний и фоновый цвета. Режим 1 — сплошной цвет.",
                11, MUTED, false);
        note.setPadding(0, dp(7), 0, 0); effectSettingsCard.addView(note);
        effectStatus = text(gattConnected && writeCharacteristic != null
                ? "Контроллер подключён." : "Предпросмотр доступен без подключения.",
                12, gattConnected && writeCharacteristic != null ? 0xFF35C77A : 0xFFFFC078, false);
        effectStatus.setPadding(0, dp(8), 0, 0); effectSettingsCard.addView(effectStatus);
        Button apply = primaryButton("Применить эффект и цвета");
        apply.setOnClickListener(v -> {
            if (dynamicProgramRunning) stopDynamicProgram(false);
            applyClassicEffect();
        });
        effectSettingsCard.addView(apply, fullWidthParams(dp(48)));
        updateClassicPreview();
    }

    private void updateClassicPreview() {
        if (classicCategory == 2) {
            updateEffectPreview();
            return;
        }
        if (effectPreviewView != null) effectPreviewView.setClassicScene(classicCategory,
                currentClassicId(), new int[]{customPalette[0]}, effectBackgroundColor,
                effectSpeed, effectDirection, effectBrightness, foregroundPercent, backgroundPercent);
    }

    private void applyClassicEffect() {
        if (classicCategory == 2) {
            applySelectedEffect();
            return;
        }
        if (!gattConnected || bluetoothGatt == null || writeCharacteristic == null) {
            setEffectStatus("Подключись к контроллеру для отправки эффекта.", true); return;
        }
        if (controllerProductId != 0x00AD
                || controllerBleName.trim().toUpperCase(Locale.ROOT).startsWith("IOTBT")) {
            setEffectStatus("Этот редактор предназначен для стандартного профиля 0x00AD. Проверь имя BLE-устройства.", true); return;
        }
        if (classicCategory == 0) {
            byte[] effect = buildSymphonyEffectCommand(classicEffectId, effectSpeed, effectBrightness);
            byte[] colors = buildSettledEffectCommand(0, customPalette[0], effectBackgroundColor,
                    effectSpeed, effectDirection, foregroundPercent, backgroundPercent, effectBrightness);
            pendingBleFrames.add(encodeUpperTransport(effect, 0x0B));
            pendingBleFrames.add(encodeUpperTransport(colors, 0x0B));
        } else {
            byte[] settled = buildSettledEffectCommand(classicSettledId, customPalette[0],
                    effectBackgroundColor, effectSpeed, effectDirection, foregroundPercent,
                    backgroundPercent, effectBrightness);
            pendingBleFrames.add(encodeUpperTransport(settled, 0x0B));
        }
        setEffectStatus("Отправляю " + classicEffectName() + " с выбранными цветами…", false);
        drainBleCommandQueue();
    }

    private byte[] buildSettledEffectCommand(int mode, int foregroundColor, int backgroundColor,
            int speed, int direction, int foregroundIntensity, int backgroundIntensity, int brightness) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0x41); out.write(Math.max(0, Math.min(10, mode)));
        int fg = scaleRgbColor(foregroundColor,
                Math.max(1, foregroundIntensity) * Math.max(1, brightness) / 10000f);
        int bg = mode == 1 ? Color.BLACK : scaleRgbColor(backgroundColor,
                Math.max(1, backgroundIntensity) * Math.max(1, brightness) / 10000f);
        out.write(Color.red(fg)); out.write(Color.green(fg)); out.write(Color.blue(fg));
        out.write(Color.red(bg)); out.write(Color.green(bg)); out.write(Color.blue(bg));
        out.write(Math.max(0, Math.min(100, speed))); out.write(direction == 2 ? 1 : 0);
        out.write(0x00); out.write(0xF0);
        byte[] raw = out.toByteArray(); int checksum = 0;
        for (byte value : raw) checksum = (checksum + (value & 0xFF)) & 0xFF;
        out.write(checksum); return out.toByteArray();
    }

    private int scaleRgbColor(int color, float factor) {
        float safe = Math.max(0f, Math.min(1f, factor));
        return Color.rgb(Math.round(Color.red(color) * safe),
                Math.round(Color.green(color) * safe), Math.round(Color.blue(color) * safe));
    }

    private void saveClassicPreset(String name) {
        try {
            JSONArray all = loadCustomEffects(); JSONObject preset = new JSONObject();
            preset.put("name", name); preset.put("classicEditor", true);
            preset.put("classicCategory", classicCategory); preset.put("classicEffectId", classicEffectId);
            preset.put("classicSettledId", classicSettledId); preset.put("speed", effectSpeed);
            preset.put("brightness", effectBrightness); preset.put("foregroundPercent", foregroundPercent);
            preset.put("backgroundPercent", backgroundPercent); preset.put("background", effectBackgroundColor);
            preset.put("direction", effectDirection);
            JSONArray colors = new JSONArray(); colors.put(customPalette[0]); preset.put("colors", colors);
            all.put(preset);
            getSharedPreferences("zengge_effects", MODE_PRIVATE).edit().putString("presets", all.toString()).apply();
        } catch (Exception e) { setEffectStatus("Не удалось сохранить эффект: " + e.getMessage(), true); }
    }

    private void showDiyPage() {
        if (usesClassicModeLibrary()) {
            showClassicDiyPage();
            return;
        }
        addSection("Предпросмотр эффекта");
        LinearLayout previewCard = card();
        selectedEffectLabel = text("Выбери режим", 15, TEXT, true);
        previewCard.addView(selectedEffectLabel);
        effectPreviewView = new EffectPreviewView(this);
        previewCard.addView(effectPreviewView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(88)));
        content.addView(previewCard);

        addSection("Выбери режим");
        LinearLayout modes = card();
        for (EffectSpec spec : effectSpecs()) {
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setPadding(dp(8), dp(10), dp(8), dp(10));
            item.addView(text(spec.name, 15, TEXT, true));
            item.addView(text("Symphony · модель " + spec.model, 11, MUTED, false));
            item.setOnClickListener(v -> selectEffect(spec.model, true));
            modes.addView(item);
            addDivider(modes);
        }
        content.addView(modes);

        addSection("Настройки выбранного эффекта");
        effectSettingsCard = card();
        content.addView(effectSettingsCard);
        refreshEffectControls();

        addSection("Цвета переднего плана");
        LinearLayout paletteCard = card();
        paletteEditorContainer = new LinearLayout(this);
        paletteEditorContainer.setOrientation(LinearLayout.VERTICAL);
        paletteCard.addView(paletteEditorContainer);
        TextView paletteHint = text(
                "Нажми на цвет, чтобы заменить его. Удерживай цвет, чтобы удалить. Кнопка «+» добавляет цвет.",
                12, MUTED, false);
        paletteHint.setPadding(0, dp(6), 0, 0);
        paletteCard.addView(paletteHint);
        Button applyChanges = primaryButton("Применить изменения на ленту");
        applyChanges.setOnClickListener(v -> applySelectedEffect());
        paletteCard.addView(applyChanges, fullWidthParams(dp(46)));
        content.addView(paletteCard);
        refreshPaletteEditor();

        addSection("Мои эффекты");
        LinearLayout saved = card();
        JSONArray savedEffects = loadCustomEffects();
        if (savedEffects.length() == 0) {
            saved.addView(text("Здесь появятся сохранённые режимы, цвета и настройки.", 12, MUTED, false));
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

        EditText presetName = new EditText(this);
        presetName.setSingleLine(true);
        presetName.setHint("Название своего эффекта");
        presetName.setTextColor(TEXT);
        presetName.setHintTextColor(MUTED);
        presetName.setTextSize(14);
        presetName.setPadding(dp(10), dp(8), dp(10), dp(8));
        content.addView(presetName);

        Button savePreset = primaryButton("Сохранить текущий эффект");
        savePreset.setOnClickListener(v -> {
            String name = presetName.getText().toString().trim();
            if (name.isEmpty()) name = "Мой эффект " + (loadCustomEffects().length() + 1);
            saveCustomEffect(name, selectedEffectId, customPalette, effectSpeed,
                    effectBackgroundColor, effectDirection);
            showTab(1);
        });
        content.addView(savePreset, fullWidthParams(dp(46)));

        Button query = primaryButton("Прочитать состояние контроллера");
        query.setOnClickListener(v -> sendStateQuery());
        content.addView(query, fullWidthParams(dp(48)));
    }

    private static final class EffectSpec {
        final int model;
        final String name;
        final boolean showForeground;
        final boolean showBackground;
        final boolean showDirection;
        final int modelExpand;

        EffectSpec(int model, String name, boolean showForeground, boolean showBackground,
                   boolean showDirection, int modelExpand) {
            this.model = model;
            this.name = name;
            this.showForeground = showForeground;
            this.showBackground = showBackground;
            this.showDirection = showDirection;
            this.modelExpand = modelExpand;
        }
    }

    private EffectSpec[] effectSpecs() {
        return new EffectSpec[] {
                new EffectSpec(1, "Волна", true, true, true, 0),
                new EffectSpec(2, "Метеор", true, true, true, 0),
                new EffectSpec(3, "Стример", true, true, true, 0),
                new EffectSpec(4, "Строительные блоки", true, true, false, 0),
                new EffectSpec(5, "Проточная вода", true, true, false, 0),
                new EffectSpec(6, "Гнаться", true, true, true, 0),
                new EffectSpec(7, "Скачки", true, true, false, 0),
                new EffectSpec(8, "Цикл", true, false, false, 0),
                new EffectSpec(9, "Дышать", true, false, false, 0),
                new EffectSpec(10, "Прыжок", true, false, false, 0),
                new EffectSpec(11, "Строб", true, false, false, 1),
                new EffectSpec(12, "Звёзды мерцают", true, false, false, 1),
                new EffectSpec(13, "Звёзды подмигивают", true, false, false, 1),
                new EffectSpec(14, "Предупреждение", true, true, false, 0),
                new EffectSpec(15, "Столкновение", true, false, false, 0),
                new EffectSpec(16, "Фейерверк", true, false, false, 0),
                new EffectSpec(17, "Комета", true, true, true, 0),
                new EffectSpec(18, "Градиентный метеор", true, true, true, 0),
                new EffectSpec(19, "Вулкан", true, true, true, 0),
                new EffectSpec(20, "Сверхсветовая", true, false, true, 0),
                new EffectSpec(21, "Радужный мост", true, false, true, 0),
                new EffectSpec(22, "Градиент наложения", true, false, true, 0),
                new EffectSpec(101, "Статический градиент", true, false, false, 0)
        };
    }

    private EffectSpec effectSpec(int id) {
        for (EffectSpec spec : effectSpecs()) {
            if (spec.model == id) return spec;
        }
        return effectSpecs()[0];
    }

    private boolean isSupportedEffect(int id) {
        for (EffectSpec spec : effectSpecs()) {
            if (spec.model == id) return true;
        }
        return false;
    }

    private void selectEffect(int model, boolean send) {
        if (!isSupportedEffect(model)) {
            setEffectStatus("Этот режим не входит в список ZENGGE 1.5.7 и не будет отправлен.", true);
            return;
        }
        if (selectedEffectId != model) {
            selectedEffectId = model;
            effectSpeed = 50;
            effectDensity = 25;
            effectDirection = 1;
        }
        refreshEffectControls();
        refreshPaletteEditor();
        updateEffectPreview();
        if (send) applySelectedEffect();
    }

    private void refreshEffectControls() {
        if (effectSettingsCard == null) return;
        effectSettingsCard.removeAllViews();
        EffectSpec spec = effectSpec(selectedEffectId);
        if (selectedEffectLabel != null) selectedEffectLabel.setText(spec.name);

        effectSettingsCard.addView(text(spec.name, 15, TEXT, true));
        addParameterSlider(effectSettingsCard, "Яркость эффекта", effectBrightness,
                value -> effectBrightness = value, true);
        if (spec.model != 101) {
            addParameterSlider(effectSettingsCard, "Скорость", effectSpeed,
                    value -> effectSpeed = value, true);
            addParameterSlider(effectSettingsCard, "Плотность сегментов", effectDensity,
                    value -> effectDensity = value, true, 0);
        }

        if (spec.showBackground) {
            LinearLayout backgroundRow = new LinearLayout(this);
            backgroundRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView label = text("Цвет фона", 14, TEXT, false);
            backgroundRow.addView(label, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            Button colour = new Button(this);
            colour.setText(" ");
            colour.setBackground(rounded(effectBackgroundColor, 14, 0xFF888888));
            colour.setMinimumWidth(dp(56));
            colour.setMinimumHeight(dp(38));
            colour.setOnClickListener(v -> showRgbColorDialog(effectBackgroundColor, "Цвет фона", value -> {
                effectBackgroundColor = value;
                colour.setBackground(rounded(value, 14, 0xFF888888));
                updateEffectPreview();
            }));
            backgroundRow.addView(colour);
            effectSettingsCard.addView(backgroundRow);
            addParameterSlider(effectSettingsCard, "Интенсивность фона", backgroundPercent,
                    value -> backgroundPercent = value, true);
        }

        if (spec.showForeground) {
            addParameterSlider(effectSettingsCard, "Интенсивность переднего плана", foregroundPercent,
                    value -> foregroundPercent = value, true);
        }

        if (spec.showDirection) {
            String[] directions = {
                    "Вправо →", "Влево ←", "От центра наружу", "С краёв к центру",
                    "Вправо-влево", "От центра и обратно"
            };
            Button direction = primaryButton("Направление: " +
                    directions[Math.max(0, Math.min(5, effectDirection - 1))]);
            direction.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle("Направление движения")
                    .setSingleChoiceItems(directions, Math.max(0, Math.min(5, effectDirection - 1)),
                            (dialog, which) -> {
                                effectDirection = which + 1;
                                direction.setText("Направление: " + directions[which]);
                                dialog.dismiss();
                                updateEffectPreview();
                                applySelectedEffect();
                            })
                    .setNegativeButton("Отмена", null)
                    .show());
            effectSettingsCard.addView(direction, fullWidthParams(dp(44)));
        }

        effectStatus = text(gattConnected && writeCharacteristic != null
                        ? "Контроллер подключён."
                        : "Предпросмотр доступен без подключения. Для отправки подключись во вкладке «Устройство».",
                12, gattConnected && writeCharacteristic != null ? 0xFF35C77A : 0xFFFFC078, false);
        effectStatus.setPadding(0, dp(8), 0, 0);
        effectSettingsCard.addView(effectStatus);
        updateEffectPreview();
    }

    private interface IntValueCallback { void onValue(int value); }
    private interface ColorValueCallback { void onColor(int color); }

    private void addParameterSlider(LinearLayout parent, String labelText, int initial,
                                    IntValueCallback callback, boolean sendOnRelease) {
        addParameterSlider(parent, labelText, initial, callback, sendOnRelease, 1);
    }

    private void addParameterSlider(LinearLayout parent, String labelText, int initial,
                                    IntValueCallback callback, boolean sendOnRelease, int minimum) {
        int minValue = Math.max(0, Math.min(100, minimum));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = text(labelText, 14, TEXT, false);
        TextView value = text(initial + "%", 13, MUTED, true);
        row.addView(label, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(value);
        parent.addView(row);

        SeekBar seek = new SeekBar(this);
        seek.setMax(100 - minValue);
        seek.setProgress(Math.max(minValue, Math.min(100, initial)) - minValue);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                int safe = Math.max(minValue, Math.min(100, progress + minValue));
                value.setText(safe + "%");
                if (callback != null) callback.onValue(safe);
                if (selectedTab == 1 && usesClassicModeLibrary() && classicCategory != 2) updateClassicPreview();
                else updateEffectPreview();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                if (sendOnRelease && selectedTab == 1 && gattConnected) {
                    if (usesClassicModeLibrary() && classicCategory != 2) applyClassicEffect();
                    else applySelectedEffect();
                }
            }
        });
        parent.addView(seek);
    }

    private void refreshPaletteEditor() {
        if (paletteEditorContainer == null) return;
        paletteEditorContainer.removeAllViews();
        paletteButtons.clear();
        EffectSpec spec = effectSpec(selectedEffectId);
        if (!spec.showForeground) {
            paletteEditorContainer.addView(text(
                    "Для этого эффекта отдельный цвет переднего плана в оригинальном редакторе скрыт.",
                    12, MUTED, false));
            return;
        }

        paletteEditorContainer.addView(text("Цветов: " + customPalette.length +
                " / " + MAX_EFFECT_COLORS, 12, MUTED, false));

        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        for (int i = 0; i < customPalette.length; i++) {
            final int slot = i;
            Button swatch = new Button(this);
            swatch.setText(String.valueOf(i + 1));
            swatch.setTextColor(Color.WHITE);
            swatch.setAllCaps(false);
            swatch.setBackground(rounded(customPalette[i], 10, 0xFF777780));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(48), dp(46));
            lp.setMargins(dp(3), dp(4), dp(3), dp(4));
            row.addView(swatch, lp);
            paletteButtons.add(swatch);
            swatch.setOnClickListener(v -> showColorPickerDialog(slot, this::refreshPaletteEditor));
            swatch.setOnLongClickListener(v -> {
                if (customPalette.length <= 1) {
                    Toast.makeText(this, "Оставь хотя бы один цвет.", Toast.LENGTH_SHORT).show();
                    return true;
                }
                new AlertDialog.Builder(this)
                        .setTitle("Удалить цвет " + (slot + 1) + "?")
                        .setNegativeButton("Отмена", null)
                        .setPositiveButton("Удалить", (dialog, which) -> {
                            int[] reduced = new int[customPalette.length - 1];
                            for (int from = 0, to = 0; from < customPalette.length; from++) {
                                if (from != slot) reduced[to++] = customPalette[from];
                            }
                            customPalette = reduced;
                            refreshPaletteEditor();
                            updateEffectPreview();
                        }).show();
                return true;
            });
        }

        Button add = primaryButton("+");
        add.setTextSize(20);
        add.setAllCaps(false);
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(dp(48), dp(46));
        addLp.setMargins(dp(3), dp(4), dp(3), dp(4));
        row.addView(add, addLp);
        add.setOnClickListener(v -> {
            if (customPalette.length >= MAX_EFFECT_COLORS) {
                Toast.makeText(this, "Достигнут максимум: " + MAX_EFFECT_COLORS + " цветов.", Toast.LENGTH_SHORT).show();
                return;
            }
            customPalette = Arrays.copyOf(customPalette, customPalette.length + 1);
            customPalette[customPalette.length - 1] = customPalette[customPalette.length - 2];
            int newSlot = customPalette.length - 1;
            refreshPaletteEditor();
            showColorPickerDialog(newSlot, this::refreshPaletteEditor);
        });
        scroll.addView(row);
        paletteEditorContainer.addView(scroll);
    }

    private void updateEffectPreview() {
        if (effectPreviewView != null) {
            effectPreviewView.setScene(selectedEffectId, customPalette,
                    effectBackgroundColor, foregroundPercent, backgroundPercent,
                    effectSpeed, effectDensity, effectDirection, effectBrightness);
        }
    }

    private void applySelectedEffect() {
        if (!isSupportedEffect(selectedEffectId)) {
            setEffectStatus("Этот режим не поддерживается редактором ZENGGE 1.5.7.", true);
            return;
        }
        if (!gattConnected || bluetoothGatt == null || writeCharacteristic == null) {
            setEffectStatus("Предпросмотр доступен без подключения. Для отправки подключись к контроллеру.", true);
            return;
        }
        if (bleVersion < 0) {
            setEffectStatus("Не определена BLE-версия. Выполни обычный поиск контроллера и переподключись.", true);
            return;
        }
        if (controllerProductId != 0x00AD) {
            setEffectStatus("Эти DIY-эффекты предназначены для контроллера 0x00AD.", true);
            return;
        }

        byte[] rawCommand = buildSymphonyCustomModeCommand(selectedEffectId, effectSpeed,
                effectBrightness, effectDensity, effectDirection, customPalette,
                effectBackgroundColor);
        pendingBleFrames.add(encodeUpperTransport(rawCommand, 0x0B));
        setEffectStatus("Отправляю " + effectSpec(selectedEffectId).name
                + " · скорость " + effectSpeed + "% · цветов " + customPalette.length + "…", false);
        drainBleCommandQueue();
    }

    private byte[] buildSymphonyCustomModeCommand(int model, int speed, int brightness) {
        return buildSymphonyCustomModeCommand(model, speed, brightness,
                effectDensity, effectDirection, customPalette,
                effectBackgroundColor);
    }

    private byte[] buildSymphonyCustomModeCommand(int model, int speed, int brightness,
                                                  int[] colors) {
        return buildSymphonyCustomModeCommand(model, speed, brightness,
                effectDensity, effectDirection, colors,
                effectBackgroundColor);
    }

    private byte[] buildSymphonyCustomModeCommand(int model, int speed, int brightness,
                                                  int density, int direction, int[] colors,
                                                  int backgroundColor) {
        if (!isSupportedEffect(model)) {
            throw new IllegalArgumentException("Unsupported ZENGGE DIY model " + model);
        }
        EffectSpec spec = effectSpec(model);
        int safeSpeed = Math.max(1, Math.min(100, speed));
        int safeBrightness = Math.max(1, Math.min(100, brightness));
        int safeDensity = model == 101 ? 100 : Math.max(0, Math.min(100, density));
        int protocolDirection = spec.showDirection ? Math.max(1, Math.min(6, direction)) : 1;
        int otherMode = spec.modelExpand;
        int[] safeColors = colors == null || colors.length == 0
                ? new int[]{Color.WHITE} : colors;
        int count = Math.min(MAX_EFFECT_COLORS, safeColors.length);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xE1);
        out.write(0x01);
        out.write(0x00);                    // Apply mode, not preview.
        out.write(safeBrightness);
        out.write(model & 0xFF);
        out.write(otherMode & 0xFF);
        out.write(protocolDirection & 0xFF);
        out.write(safeDensity);
        out.write(safeSpeed);
        out.write(0x00);                    // rotate
        writeSymphonyRgbRecord(out, spec.showBackground ? backgroundColor : Color.BLACK,
                spec.showBackground ? backgroundPercent : 100);
        out.write(count);
        for (int i = 0; i < count; i++) {
            writeSymphonyRgbRecord(out, safeColors[i], spec.showForeground ? foregroundPercent : 100);
        }
        return out.toByteArray();
    }

    private void writeSymphonyRgbRecord(ByteArrayOutputStream out, int argb) {
        writeSymphonyRgbRecord(out, argb, 100);
    }

    private void writeSymphonyRgbRecord(ByteArrayOutputStream out, int argb, int intensity) {
        float[] hsv = new float[3];
        Color.colorToHSV(argb, hsv);
        int hue = Math.max(0, Math.min(359, Math.round(hsv[0])));
        int saturation = Math.max(0, Math.min(100, Math.round(hsv[1] * 100f)));
        int value = Math.max(0, Math.min(100, Math.round(hsv[2] * 100f * Math.max(1, Math.min(100, intensity)) / 100f)));
        int hs = ((hue & 0x1FF) << 7) | (saturation & 0x7F);
        out.write(0xA1);
        out.write((hs >>> 8) & 0xFF);
        out.write(hs & 0xFF);
        out.write(value);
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

    private String updateControllerIdentityFromState(String payloadHex) {
        if (payloadHex == null) return "";
        String cleaned = payloadHex.replace(" ", "").trim();
        if (cleaned.length() < 54 || !cleaned.startsWith("EA81")) return "";
        try {
            byte[] data = new byte[cleaned.length() / 2];
            for (int i = 0; i < data.length; i++) {
                data[i] = (byte) Integer.parseInt(cleaned.substring(i * 2, i * 2 + 2), 16);
            }
            if (data.length < 10 || (data[0] & 0xFF) != 0xEA || (data[1] & 0xFF) != 0x81) return "";
            int product = ((data[3] & 0xFF) << 8) | (data[4] & 0xFF);
            if (product != 0) controllerProductId = product;
            ledVersion = data[5] & 0xFF;
            int mode = data[7] & 0xFF;
            int model = data[8] & 0xFF;
            int speed = Math.max(1, Math.min(100, data[9] & 0xFF));
            effectSpeed = speed;
            return "Модель 0x" + String.format(Locale.ROOT, "%04X", controllerProductId)
                    + " · LED v" + ledVersion + " · режим 0x"
                    + String.format(Locale.ROOT, "%02X", mode) + " · эффект " + model
                    + " · скорость " + speed;
        } catch (Exception ignored) {
            return "";
        }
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
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int model = 1;
        private int[] palette = {Color.RED, Color.BLUE};
        private int backgroundColor = Color.BLACK;
        private int speed = 50;
        private int density = 25;
        private int brightness = 80;
        private int foregroundPercent = 100;
        private int backgroundPercent = 100;
        private int direction = 0;
        private boolean classicPreview = false;
        private int classicCategory = 0;
        private int classicMode = 1;
        private int classicForegroundPercent = 100;
        private int classicBackgroundPercent = 100;
        private long startedAt = SystemClock.uptimeMillis();

        EffectPreviewView(Context context) {
            super(context);
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        }

        void setScene(int model, int[] colors, int background,
                      int foregroundPercent, int backgroundPercent, int speed,
                      int density, int direction, int brightness) {
            classicPreview = false;
            if (this.model != model) startedAt = SystemClock.uptimeMillis();
            this.model = model;
            this.palette = colors == null || colors.length == 0
                    ? new int[]{Color.WHITE} : colors.clone();
            this.backgroundColor = scaleBrightness(background,
                    Math.max(1, Math.min(100, backgroundPercent)) / 100f);
            this.foregroundPercent = Math.max(1, Math.min(100, foregroundPercent));
            this.backgroundPercent = Math.max(1, Math.min(100, backgroundPercent));
            this.speed = Math.max(1, Math.min(100, speed));
            this.density = Math.max(0, Math.min(100, density));
            this.brightness = Math.max(1, Math.min(100, brightness));
            this.direction = Math.max(1, Math.min(6, direction));
            invalidate();
        }

        void setClassicScene(int category, int mode, int[] colors, int background,
                             int speed, int direction, int brightness,
                             int foregroundPercent, int backgroundPercent) {
            classicPreview = true;
            classicCategory = category;
            classicMode = Math.max(1, mode);
            palette = colors == null || colors.length == 0 ? new int[]{Color.WHITE} : colors.clone();
            backgroundColor = background;
            this.speed = Math.max(1, Math.min(100, speed));
            this.direction = direction;
            this.brightness = Math.max(1, Math.min(100, brightness));
            classicForegroundPercent = Math.max(1, Math.min(100, foregroundPercent));
            classicBackgroundPercent = Math.max(1, Math.min(100, backgroundPercent));
            startedAt = SystemClock.uptimeMillis();
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float width = getWidth();
            float height = getHeight();
            canvas.drawColor(0xFF080B12);
            if (width <= 0 || height <= 0) return;

            float displayDensity = getResources().getDisplayMetrics().density;
            float time = (SystemClock.uptimeMillis() - startedAt) / 1000f;
            if (classicPreview) {
                drawClassicString(canvas, width, height, time, displayDensity);
                postInvalidateDelayed(75);
                return;
            }
            float margin = 12f * displayDensity;
            float gap = 4f * displayDensity;
            float ledWidth = (width - margin * 2f - gap * 15f) / 16f;
            float ledHeight = Math.min(25f * displayDensity, height - 20f * displayDensity);
            float top = (height - ledHeight) / 2f;
            float rate = 0.25f + speed / 36f;
            float densityFactor = 0.35f + this.density / 100f;
            int[] frame = new int[16];

            for (int i = 0; i < 16; i++) {
                int position;
                switch (direction) {
                    case 2: position = 15 - i; break;
                    case 3: position = Math.round(Math.abs(i - 7.5f) * 2f); break;
                    case 4: position = 15 - Math.round(Math.abs(i - 7.5f) * 2f); break;
                    case 5: position = ((int)(time * rate / 3f) & 1) == 0 ? i : 15 - i; break;
                    case 6: position = ((int)(time * rate / 3f) & 1) == 0
                            ? 7 - Math.abs(7 - i) : Math.abs(7 - i) * 2; break;
                    default: position = i; break;
                }
                float phase = position / 15f;
                float level = 1f;
                int color = backgroundColor;
                int primary = paletteAt(position + (int)(time * rate * 2f));

                switch (model) {
                    case 1: // Wave
                        level = 0.5f + 0.5f * (float)Math.sin(position * 0.75f - time * rate * 2.4f);
                        color = blend(backgroundColor, primary, level);
                        break;
                    case 2: // Meteor
                        level = tail(position, time * rate * 3f, 16, 1.2f + densityFactor * 3.0f);
                        color = blend(backgroundColor, paletteAt((int)(time * rate * 3f)), level);
                        break;
                    case 3: // Streamer
                        level = pulseBand(position, time * rate * 2f, 16, 3.5f);
                        color = blend(backgroundColor, primary, level);
                        break;
                    case 4: { // Building blocks
                        int blockSize = Math.max(1, 1 + this.density / 25);
                        level = ((position / blockSize + (int)(time * rate)) & 1) == 0 ? 1f : 0.08f;
                        color = blend(backgroundColor, paletteAt(position / blockSize), level);
                        break;
                    }
                    case 5: // Running water
                        level = 0.25f + 0.75f * (0.5f + 0.5f *
                                (float)Math.sin(position * 0.95f - time * rate * 1.5f));
                        color = blend(backgroundColor, primary, level);
                        break;
                    case 6: // Chase
                        level = chase(position, 16, time * rate * 2.4f, 2.5f);
                        color = blend(backgroundColor, paletteAt((int)(time * rate * 2f)), level);
                        break;
                    case 7: // Horse racing
                        level = Math.max(chase(position,16,time*rate*1.6f,2.1f),
                                Math.max(chase(position,16,time*rate*1.6f+5.3f,2.1f),
                                         chase(position,16,time*rate*1.6f+10.6f,2.1f)));
                        color = blend(backgroundColor, paletteAt(position / 5 + (int)time), level);
                        break;
                    case 8: // Cycle
                        color = paletteAt((int)(time * rate) + position / 2);
                        level = 1f;
                        break;
                    case 9: // Breathe
                        level = 0.08f + 0.92f * (0.5f + 0.5f *
                                (float)Math.sin(time * rate * 1.7f));
                        color = blend(backgroundColor, paletteAt(0), level);
                        break;
                    case 10: // Jump
                        level = Math.max(chase(position,16,time*rate*2.7f,0.8f),
                                chase(position,16,time*rate*2.7f+8f,0.8f));
                        color = blend(backgroundColor, paletteAt(position / 4), level);
                        break;
                    case 11: // Strobe
                        level = ((int)(time * rate * 5f) & 1) == 0 ? 1f : 0.02f;
                        color = blend(backgroundColor, paletteAt(0), level);
                        break;
                    case 12: // Twinkling stars
                        level = star(position, time, rate, 0.22f);
                        color = blend(backgroundColor, paletteAt(position + (int)(time * rate)), level);
                        break;
                    case 13: // Stars wink
                        level = star(position, time, rate * 0.65f, 0.05f);
                        color = blend(backgroundColor, paletteAt(position / 2), level);
                        break;
                    case 14: // Warning
                        level = ((int)(time * rate * 4f) & 1) == 0 ? 1f : 0.18f;
                        color = blend(backgroundColor, paletteAt(position / 8), level);
                        break;
                    case 15: // Collision
                        level = Math.max(chase(position,16,time*rate*1.3f,1.9f),
                                chase(position,16,15f-time*rate*1.3f,1.9f));
                        color = blend(backgroundColor, paletteAt(position / 4), level);
                        break;
                    case 16: // Fireworks
                        level = burst(position, time, rate);
                        color = blend(backgroundColor, paletteAt((int)(time * rate * 1.8f)), level);
                        break;
                    case 17: // Comet
                        level = tail(position, time * rate * 3f, 16, 0.9f + densityFactor * 2.4f);
                        color = blend(backgroundColor, paletteAt(position / 3 + (int)time), level);
                        break;
                    case 18: // Gradient meteor
                        level = tail(position, time * rate * 2.2f, 16, 1.5f + densityFactor * 4.0f);
                        color = blend(backgroundColor, paletteGradient(phase + time * rate * 0.08f), level);
                        break;
                    case 19: // Volcano
                        level = Math.max(0.06f, (float)Math.exp(-Math.abs(position - 7.5f) /
                                (1.3f + 2.3f * (0.5f + 0.5f * (float)Math.sin(time * rate)))));
                        color = blend(backgroundColor, paletteAt(position / 5), level);
                        break;
                    case 20: // Faster light
                        level = chase(position, 16, time * rate * 4.5f, 1.0f);
                        color = blend(backgroundColor, paletteAt((int)(time * rate)), level);
                        break;
                    case 21: // Rainbow bridge
                        color = paletteGradient(phase + time * rate * 0.12f);
                        level = 1f;
                        break;
                    case 22: // Gradient overlay
                        level = 0.3f + 0.7f * (0.5f + 0.5f *
                                (float)Math.sin(position * 0.7f + time * rate));
                        color = blend(backgroundColor, paletteGradient(phase), level);
                        break;
                    case 101: // Static gradient
                        color = paletteGradient(phase);
                        level = 1f;
                        break;
                    default:
                        level = 0.25f + 0.75f * (0.5f + 0.5f *
                                (float)Math.sin(position * 0.5f + time * rate));
                        color = blend(backgroundColor, primary, level);
                        break;
                }

                frame[i] = scaleBrightness(color, brightness / 100f);
            }

            for (int i = 0; i < 16; i++) {
                float left = margin + i * (ledWidth + gap);
                float right = left + ledWidth;
                paint.setColor(0xFF252A33);
                canvas.drawRoundRect(left - 1, top - 1, right + 1, top + ledHeight + 1,
                        5f * displayDensity, 5f * displayDensity, paint);
                paint.setColor(frame[i]);
                canvas.drawRoundRect(left, top, right, top + ledHeight,
                        4f * displayDensity, 4f * displayDensity, paint);
            }
            postInvalidateDelayed(Math.max(45, 170 - speed));
        }


        private void drawClassicString(Canvas canvas, float width, float height,
                                       float time, float densityScale) {
            int foreground = scaleBrightness(palette[0],
                    brightness / 100f * classicForegroundPercent / 100f);
            int background = scaleBrightness(backgroundColor,
                    brightness / 100f * classicBackgroundPercent / 100f);
            int count = 18;
            float margin = 18f * densityScale;
            float usable = Math.max(1f, width - margin * 2f);
            float centerY = height * 0.58f;
            float amplitude = Math.min(height * 0.18f, 9f * densityScale);
            float radius = Math.max(4f * densityScale,
                    Math.min(7f * densityScale, usable / (count * 2.8f)));
            float[] xs = new float[count];
            float[] ys = new float[count];
            for (int i = 0; i < count; i++) {
                xs[i] = margin + usable * i / (count - 1f);
                ys[i] = centerY + (float)Math.sin(i * 0.42f) * amplitude;
            }

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f * densityScale);
            paint.setColor(0xFF657080);
            for (int i = 0; i < count - 1; i++) {
                canvas.drawLine(xs[i], ys[i], xs[i + 1], ys[i + 1], paint);
            }
            paint.setStyle(Paint.Style.FILL);

            int moving = positiveMod((int)(time * (0.8f + speed / 13f)), count);
            if (direction == 2) moving = count - 1 - moving;

            for (int i = 0; i < count; i++) {
                int bulb = background;
                if (classicCategory == 1 && classicMode == 1) {
                    bulb = foreground;
                } else if (classicCategory == 1 && classicMode == 2) {
                    float d = Math.abs(i - moving);
                    bulb = d < 1.2f ? foreground : background;
                } else {
                    // Factory animations and colour modes 3–10 are rendered by firmware.
                    // Show only the selected colour layers; do not invent a pattern.
                    bulb = (i & 1) == 0 ? foreground : background;
                }

                paint.setColor(withAlpha(bulb, 55));
                canvas.drawCircle(xs[i], ys[i], radius * 2.3f, paint);
                paint.setColor(0xFFB7C0CE);
                canvas.drawRoundRect(xs[i] - radius * 0.48f, ys[i] - radius * 1.55f,
                        xs[i] + radius * 0.48f, ys[i] - radius * 0.25f,
                        radius * 0.35f, radius * 0.35f, paint);
                paint.setColor(bulb);
                canvas.drawOval(xs[i] - radius, ys[i] - radius,
                        xs[i] + radius, ys[i] + radius * 1.25f, paint);
                paint.setColor(0x88FFFFFF);
                canvas.drawCircle(xs[i] - radius * 0.28f, ys[i] - radius * 0.25f,
                        Math.max(1f, radius * 0.22f), paint);
            }
            paint.setTextSize(10f * densityScale);
            paint.setColor(0xFFB4B4BC);
            String caption;
            if (classicCategory == 0) {
                caption = "ЗАВОДСКОЙ ЭФФЕКТ " + classicMode + " · ЦВЕТА";
            } else if (classicMode == 1) {
                caption = "ЦВЕТОВОЙ РЕЖИМ 1 · СТАТИЧНО";
            } else if (classicMode == 2) {
                caption = "ЦВЕТОВОЙ РЕЖИМ 2 · БЕГУЩАЯ ТОЧКА";
            } else {
                caption = "ЦВЕТОВОЙ РЕЖИМ " + classicMode + " · ЦВЕТА";
            }
            canvas.drawText(caption, margin, 13f * densityScale, paint);
        }

        private int withAlpha(int color, int alpha) {
            return Color.argb(Math.max(0, Math.min(255, alpha)),
                    Color.red(color), Color.green(color), Color.blue(color));
        }

        private int paletteAt(int index) {
            return scaleBrightness(palette[positiveMod(index, palette.length)],
                    foregroundPercent / 100f);
        }

        private int paletteGradient(float position) {
            float normalized = position - (float)Math.floor(position);
            float scaled = normalized * palette.length;
            int left = positiveMod((int)scaled, palette.length);
            int right = (left + 1) % palette.length;
            int first = scaleBrightness(palette[left], foregroundPercent / 100f);
            int second = scaleBrightness(palette[right], foregroundPercent / 100f);
            return blend(first, second, scaled - (float)Math.floor(scaled));
        }

        private float tail(float point, float head, int count, float width) {
            float pos = head % count;
            if (pos < 0) pos += count;
            float distance = Math.abs(point - pos);
            distance = Math.min(distance, count - distance);
            return Math.max(0.025f, (float)Math.exp(-distance / width));
        }

        private float chase(float point, int count, float head, float width) {
            float distance = tail(point, head, count, width);
            return Math.max(0f, Math.min(1f, (distance - 0.03f) / 0.94f));
        }

        private float pulseBand(float point, float head, int count, float width) {
            float pos = head % count;
            if (pos < 0) pos += count;
            float distance = Math.abs(point - pos);
            distance = Math.min(distance, count - distance);
            return distance <= width ? 1f - distance / width : 0.04f;
        }

        private float star(int point, float time, float rate, float min) {
            double wave = Math.sin(point * 17.73 + Math.floor(time * rate * 2.2) * 4.17);
            double sparkle = Math.pow((wave + 1.0) / 2.0, 9.0);
            return (float)(min + (1.0 - min) * sparkle);
        }

        private float burst(int point, float time, float rate) {
            float phase = (float)((time * rate * 0.9) % 2.5);
            float centre = 7.5f + 5.5f * (float)Math.sin(time * rate * 0.43f);
            float distance = Math.abs(point - centre);
            float radius = phase * 5.2f;
            float ring = Math.max(0f, 1f - Math.abs(distance - radius) / 2.2f);
            float flash = phase < 0.18f ? (0.18f - phase) / 0.18f : 0f;
            return Math.max(ring, flash);
        }

        private int positiveMod(int value, int mod) {
            int result = value % mod;
            return result < 0 ? result + mod : result;
        }

        private int blend(int first, int second, float amount) {
            amount = Math.max(0f, Math.min(1f, amount));
            return Color.rgb(
                    Math.round(Color.red(first) * (1f - amount) + Color.red(second) * amount),
                    Math.round(Color.green(first) * (1f - amount) + Color.green(second) * amount),
                    Math.round(Color.blue(first) * (1f - amount) + Color.blue(second) * amount));
        }

        private int scaleBrightness(int color, float factor) {
            factor = Math.max(0f, Math.min(1f, factor));
            return Color.rgb(
                    Math.round(Color.red(color) * factor),
                    Math.round(Color.green(color) * factor),
                    Math.round(Color.blue(color) * factor));
        }
    }

    private void showColorPickerDialog(int slot, Runnable onChanged) {
        if (slot < 0 || slot >= customPalette.length) return;
        showRgbColorDialog(customPalette[slot], "Цвет " + (slot + 1), color -> {
            customPalette[slot] = color;
            if (onChanged != null) onChanged.run();
            refreshPaletteEditor();
            updateEffectPreview();
        });
    }

    private void showRgbColorDialog(int initial, String title, ColorValueCallback callback) {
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
        new AlertDialog.Builder(this).setTitle(title)
                .setView(panel)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Готово", (dialog, which) -> {
                    int selected = Color.rgb(r.getProgress(), g.getProgress(), b.getProgress());
                    if (callback != null) callback.onColor(selected);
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

    private void saveCustomEffect(String name, int model, int[] colors, int speed,
                                  int background, int direction) {
        try {
            JSONArray all = loadCustomEffects();
            JSONObject preset = new JSONObject();
            preset.put("name", name);
            preset.put("model", model);
            preset.put("speed", speed);
            preset.put("density", effectDensity);
            preset.put("brightness", effectBrightness);
            preset.put("background", background);
            preset.put("foregroundPercent", foregroundPercent);
            preset.put("backgroundPercent", backgroundPercent);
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
            if (preset.optBoolean("classicEditor", false)) {
                classicCategory = Math.max(0, Math.min(1, preset.optInt("classicCategory", 0)));
                classicEffectId = Math.max(1, Math.min(100, preset.optInt("classicEffectId", 1)));
                classicSettledId = Math.max(1, Math.min(10, preset.optInt("classicSettledId", 1)));
                effectSpeed = Math.max(1, Math.min(100, preset.optInt("speed", 50)));
                effectBrightness = Math.max(1, Math.min(100, preset.optInt("brightness", 80)));
                foregroundPercent = Math.max(1, Math.min(100, preset.optInt("foregroundPercent", 100)));
                backgroundPercent = Math.max(1, Math.min(100, preset.optInt("backgroundPercent", 100)));
                effectBackgroundColor = preset.optInt("background", Color.BLACK);
                effectDirection = Math.max(1, Math.min(2, preset.optInt("direction", 1)));
                JSONArray colors = preset.optJSONArray("colors");
                customPalette = new int[]{colors == null ? Color.WHITE : colors.optInt(0, Color.WHITE)};
                showTab(1); applyClassicEffect(); return;
            }
            int storedModel = preset.optInt("model", 1);
            selectedEffectId = isSupportedEffect(storedModel) ? storedModel : 1;
            effectSpeed = Math.max(1, Math.min(100, preset.optInt("speed", 50)));
            effectDensity = Math.max(0, Math.min(100, preset.optInt("density", 25)));
            effectBrightness = Math.max(1, Math.min(100, preset.optInt("brightness", 80)));
            effectBackgroundColor = preset.optInt("background", Color.BLACK);
            foregroundPercent = Math.max(1, Math.min(100, preset.optInt("foregroundPercent", 100)));
            backgroundPercent = Math.max(1, Math.min(100, preset.optInt("backgroundPercent", 100)));
            effectDirection = Math.max(1, Math.min(6, preset.optInt("direction", 1)));

            JSONArray colors = preset.optJSONArray("colors");
            if (colors != null && colors.length() > 0) {
                int count = Math.max(1, Math.min(MAX_EFFECT_COLORS, colors.length()));
                customPalette = new int[count];
                for (int i = 0; i < count; i++) {
                    customPalette[i] = colors.optInt(i, Color.WHITE);
                }
            } else {
                customPalette = new int[]{Color.WHITE};
            }

            showTab(1);
            refreshEffectControls();
            refreshPaletteEditor();
            updateEffectPreview();
            applySelectedEffectWithPalette(customPalette);
        } catch (Exception e) {
            setEffectStatus("Не удалось загрузить сохранённый эффект.", true);
        }
    }

    private void applySelectedEffectWithPalette(int[] palette) {
        applySelectedEffectWithPalette(selectedEffectId, palette);
    }

    private void applySelectedEffectWithPalette(int model, int[] palette) {
        if (!gattConnected || bluetoothGatt == null || writeCharacteristic == null) {
            setEffectStatus("Предпросмотр доступен без подключения. Для отправки подключись к контроллеру.", true);
            return;
        }
        if (bleVersion < 0) {
            setEffectStatus("Не определена BLE-версия. Переподключись к контроллеру через поиск.", true);
            return;
        }
        if (controllerProductId != 0x00AD || !isSupportedEffect(model)) {
            setEffectStatus("Для этой команды требуется контроллер 0x00AD и режим из оригинального списка 1–22 или 101.", true);
            return;
        }
        int[] safePalette = palette == null || palette.length == 0
                ? new int[]{Color.WHITE} : palette;
        byte[] raw = buildSymphonyCustomModeCommand(model, effectSpeed,
                effectBrightness, effectDensity, effectDirection, safePalette,
                effectBackgroundColor);
        pendingBleFrames.add(encodeUpperTransport(raw, 0x0B));
        setEffectStatus("Отправляю свой эффект · модель " + model
                + " · " + safePalette.length + " цветов…", false);
        drainBleCommandQueue();
    }

    private void refreshPaletteButtons() {
        refreshPaletteEditor();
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
        // Prefer a real advertisement: it carries BLE version and product identity.
        // Without it, the E1 transport header cannot be selected safely.
        if (targetFound && targetDevice != null && bleVersion >= 0) {
            connectToTarget();
            return;
        }
        connectKnownMacAfterScan = true;
        setConnectionStatus("Определяю параметры контроллера…",
                "Сначала читаю BLE-рекламу, чтобы правильно выбрать формат команд и включить встроенные эффекты.", false);
        beginBleScan();
    }

    private void connectKnownMacDirect() {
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

    private void captureControllerBleName(BluetoothDevice device) {
        if (device == null) return;
        try {
            String name = device.getName();
            if (name != null && !name.trim().isEmpty()) controllerBleName = name.trim();
        } catch (SecurityException ignored) { }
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

        captureControllerBleName(targetDevice);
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
                    if (dynamicProgramRunning) stopDynamicProgram(false);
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
                    if (dynamicProgramRunning) stopDynamicProgram(false);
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
                String shown = "FF02: " + payload + " (пакет " + received + ")";
                runOnUiThread(() -> {
                    String identity = updateControllerIdentityFromState(payload);
                    String display = identity.isEmpty() ? shown : shown + "\n" + identity;
                    lastBleNotification = display;
                    if (deviceReplyLabel != null && deviceReplyLabel.getParent() != null) deviceReplyLabel.setText(display);
                    if (effectStatus != null) setEffectStatus(display, false);
                    else setConnectionStatus("Получен ответ контроллера", display, true);
                });
            }
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic, byte[] value) {
            if (gatt != bluetoothGatt || !ZENGGE_READ_UUID.equals(characteristic.getUuid()) || value == null) return;
            String received = bytesToHex(value);
            String payload = extractTransportPayload(value);
            String shown = "FF02: " + payload + " (пакет " + received + ")";
            runOnUiThread(() -> {
                String identity = updateControllerIdentityFromState(payload);
                String display = identity.isEmpty() ? shown : shown + "\n" + identity;
                lastBleNotification = display;
                if (deviceReplyLabel != null && deviceReplyLabel.getParent() != null) deviceReplyLabel.setText(display);
                if (effectStatus != null) setEffectStatus(display, false);
                else setConnectionStatus("Получен ответ контроллера", display, true);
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
        if (dynamicProgramRunning) stopDynamicProgram(false);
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
        String detectedName = name;
        runOnUiThread(() -> {
            foundDevices.put(finalAddress, finalLabel);
            if (isTarget) {
                controllerBleName = detectedName == null ? "" : detectedName.trim();
                targetFound = true;
                targetDevice = result.getDevice();
                boolean autoConnect = connectKnownMacAfterScan;
                connectKnownMacAfterScan = false;
                stopBleScan();
                setConnectionStatus("Контроллер найден",
                        autoConnect ? "BLE-версия и модель считаны. Подключаюсь…" : "Обнаружен 3F54. Нажми «Подключиться».", true);
                updateDeviceButton();
                if (autoConnect) {
                    connectToTarget();
                }
                if (selectedTab == 1) showTab(1);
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
        if (dynamicProgramRunning) stopDynamicProgram(false);
        closeGattQuietly();
        super.onDestroy();
    }
}

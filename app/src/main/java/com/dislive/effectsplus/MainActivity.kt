package com.dislive.effectsplus

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.*
import android.app.Activity

class MainActivity : Activity() {
    private val colors = listOf(Color.BLUE, Color.GREEN, Color.RED, 0xFFFF8800.toInt())
    private val names = listOf("Цветные группы", "Синхронное мерцание", "Независимые группы", "Попеременное включение", "Шахматное мерцание", "Случайные вспышки", "Пульсация")
    private var scanText: TextView? = null
    private var scanner: android.bluetooth.le.BluetoothLeScanner? = null
    private val handler = Handler(Looper.getMainLooper())
    private val found = linkedSetOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(22, 24, 22, 20); setBackgroundColor(Color.rgb(16,21,29)) }
        root.addView(label("ZENGGE Effects+", 26, Color.WHITE))
        root.addView(label("Дополнительные эффекты LED", 14, 0xFF9EADBD.toInt()))
        val preview = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, 26, 0, 26) }
        repeat(24) { i -> preview.addView(View(this).apply { setBackgroundColor(colors[(i / 2) % 4]); layoutParams = LinearLayout.LayoutParams(0, 30, 1f).apply { setMargins(2,0,2,0) } }) }
        root.addView(preview)
        val mode = Spinner(this).apply { adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, names) }
        root.addView(label("Режим эффекта", 14, Color.WHITE)); root.addView(mode)
        root.addView(slider("Ширина группы", 1, 12, 2))
        root.addView(slider("Промежуток", 0, 10, 0))
        root.addView(slider("Скорость", 1, 100, 50))
        root.addView(slider("Яркость", 1, 100, 100))
        root.addView(Button(this).apply { text = "Найти BLE-контроллер"; setOnClickListener { startBleScan() } })
        scanText = label("Контроллер не подключён. Пока доступен предпросмотр.", 13, 0xFFB7C4D2.toInt())
        root.addView(scanText)
        root.addView(label("Важно: команды управления лентой пока не отправляются. Сначала нужно подтвердить BLE-протокол именно контроллера 3F54.", 12, 0xFFFFC078.toInt()))
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun label(text: String, size: Int, color: Int) = TextView(this).apply { this.text = text; textSize = size.toFloat(); setTextColor(color); setPadding(0, 8, 0, 8) }
    private fun slider(title: String, min: Int, max: Int, initial: Int): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 6, 0, 4) }
        wrap.addView(label(title, 14, Color.WHITE))
        wrap.addView(SeekBar(this).apply { this.max = max - min; progress = initial - min })
        return wrap
    }

    private fun startBleScan() {
        val manager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter: BluetoothAdapter? = manager.adapter
        if (adapter == null || !adapter.isEnabled) { scanText?.text = "Включи Bluetooth на телефоне."; return }
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT), 77); return
        }
        if (Build.VERSION.SDK_INT < 31 && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 77); return
        }
        scanner = adapter.bluetoothLeScanner
        found.clear(); scanText?.text = "Поиск устройств…"
        try {
            scanner?.startScan(callback)
            handler.postDelayed({ try { scanner?.stopScan(callback) } catch (_: Exception) {}; scanText?.text = if (found.isEmpty()) "Устройства не найдены. Поднеси контроллер ближе и повтори поиск." else "Найдено:\n" + found.joinToString("\n") }, 10000)
        } catch (e: SecurityException) { scanText?.text = "Нет разрешения Bluetooth: ${e.message}" }
    }
    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device
            try { val name = device.name ?: "Без имени"; found.add("$name — ${device.address} (RSSI ${result.rssi})"); scanText?.text = "Найдено устройств: ${found.size}" } catch (_: SecurityException) {}
        }
    }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 77 && grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) startBleScan()
        else if (requestCode == 77) scanText?.text = "Разрешение Bluetooth не выдано."
    }
    override fun onDestroy() { try { scanner?.stopScan(callback) } catch (_: Exception) {}; super.onDestroy() }
}

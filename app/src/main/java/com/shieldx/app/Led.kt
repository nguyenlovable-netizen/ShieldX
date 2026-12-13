package com.shieldx.app

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.UUID

/** Vài "ngôn ngữ" Bluetooth phổ biến nhất của đèn LED giá rẻ (Triones/ELK-BLEDOM, Magic Home, thô). */
enum class LedProto(val label: String) {
    TRIONES("Triones / ELK-BLEDOM"),
    MAGICHOME("Magic Home"),
    RAW("Thô (RGB)");

    fun power(on: Boolean): ByteArray = when (this) {
        TRIONES -> byteArrayOf(0x7e, 0x00, 0x04, if (on) 0xF0.toByte() else 0x0F, 0x00, 0x00, 0x00, 0x00, 0xef.toByte())
        MAGICHOME -> if (on) byteArrayOf(0x71, 0x23, 0x0f) else byteArrayOf(0x71, 0x24, 0x0f)
        RAW -> if (on) byteArrayOf(0x01) else byteArrayOf(0x00)
    }

    fun color(r: Int, g: Int, b: Int): ByteArray = when (this) {
        TRIONES -> byteArrayOf(0x7e, 0x00, 0x05, 0x03, r.toByte(), g.toByte(), b.toByte(), 0x00, 0xef.toByte())
        MAGICHOME -> byteArrayOf(0x56, r.toByte(), g.toByte(), b.toByte(), 0x00, 0xf0.toByte(), 0xaa.toByte())
        RAW -> byteArrayOf(r.toByte(), g.toByte(), b.toByte())
    }
}

/** Quét, kết nối và gửi lệnh tới đèn LED qua Bluetooth Năng lượng thấp (BLE). */
@SuppressLint("MissingPermission") // yêu cầu quyền được kiểm trước khi dùng class này
class LedController(private val ctx: Context) {
    private val btManager = ctx.getSystemService(BluetoothManager::class.java)
    private val adapter: BluetoothAdapter? get() = btManager?.adapter
    private var scanner: BluetoothLeScanner? = null
    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private val main = Handler(Looper.getMainLooper())

    var proto = LedProto.TRIONES

    fun enabled() = adapter?.isEnabled == true

    fun scan(onFound: (BluetoothDevice, String) -> Unit, onDone: () -> Unit) {
        val a = adapter ?: return onDone()
        scanner = a.bluetoothLeScanner ?: return onDone()
        val seen = mutableSetOf<String>()
        val cb = object : ScanCallback() {
            override fun onScanResult(type: Int, r: ScanResult) {
                val addr = r.device.address
                if (!seen.add(addr)) return
                main.post { onFound(r.device, r.device.name ?: r.scanRecord?.deviceName ?: "Thiết bị $addr") }
            }
        }
        try { scanner?.startScan(cb) } catch (e: Exception) { return onDone() }
        main.postDelayed({ try { scanner?.stopScan(cb) } catch (e: Exception) {}; onDone() }, 7000)
    }

    fun connect(device: BluetoothDevice, onReady: (Boolean) -> Unit, onLost: () -> Unit) {
        gatt?.close()
        writeChar = null
        gatt = device.connectGatt(ctx, false, object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) g.discoverServices()
                else if (newState == BluetoothProfile.STATE_DISCONNECTED) main.post { onLost() }
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                val flags = BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                val ch = g.services.flatMap { it.characteristics }.firstOrNull { (it.properties and flags) != 0 }
                writeChar = ch
                main.post { onReady(ch != null) }
            }
        })
    }

    fun send(bytes: ByteArray) {
        val g = gatt ?: return
        val ch = writeChar ?: return
        ch.writeType = if ((ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0)
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(ch, bytes, ch.writeType)
        else { @Suppress("DEPRECATION") run { ch.value = bytes; @Suppress("DEPRECATION") g.writeCharacteristic(ch) } }
    }

    fun power(on: Boolean) = send(proto.power(on))
    fun color(r: Int, g: Int, b: Int) = send(proto.color(r, g, b))

    fun close() { gatt?.close(); gatt = null; writeChar = null }

    /** Dò thiết bị Bluetooth "cổ điển" (loa, tai nghe...) – khác với BLE của đèn LED. */
    private var discoveryReceiver: android.content.BroadcastReceiver? = null

    fun scanClassic(onFound: (BluetoothDevice) -> Unit, onDone: () -> Unit) {
        val a = adapter ?: return onDone()
        val filter = android.content.IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        val r = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, i: android.content.Intent) {
                when (i.action) {
                    BluetoothDevice.ACTION_FOUND -> {
                        val d = if (Build.VERSION.SDK_INT >= 33)
                            i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                        else @Suppress("DEPRECATION") i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                        d?.let { onFound(it) }
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                        try { ctx.unregisterReceiver(this) } catch (e: Exception) {}
                        discoveryReceiver = null
                        onDone()
                    }
                }
            }
        }
        discoveryReceiver = r
        ctx.registerReceiver(r, filter)
        if (!a.startDiscovery()) { try { ctx.unregisterReceiver(r) } catch (e: Exception) {}; discoveryReceiver = null; onDone() }
    }

    fun stopClassicScan() {
        adapter?.cancelDiscovery()
        discoveryReceiver?.let { try { ctx.unregisterReceiver(it) } catch (e: Exception) {} }
        discoveryReceiver = null
    }

    /** Đoán loại thiết bị từ mã lớp Bluetooth của nó. */
    fun kind(dev: BluetoothDevice): String {
        val bc = dev.bluetoothClass ?: return "Không rõ loại"
        return when (bc.majorDeviceClass) {
            BluetoothClass.Device.Major.AUDIO_VIDEO -> when (bc.deviceClass) {
                BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
                BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO -> "🔊 Loa"
                BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
                BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES -> "🎧 Tai nghe"
                BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO -> "🚗 Loa xe"
                else -> "🔊 Âm thanh"
            }
            BluetoothClass.Device.Major.PHONE -> "📱 Điện thoại"
            BluetoothClass.Device.Major.COMPUTER -> "💻 Máy tính"
            BluetoothClass.Device.Major.WEARABLE -> "⌚ Đồng hồ"
            else -> "Không rõ loại"
        }
    }

    /** Ghép đôi (chỉ ghép – bước "kết nối để phát nhạc" vẫn do Cài đặt hệ thống xử lý). */
    fun pair(dev: BluetoothDevice, onResult: (Boolean) -> Unit) {
        if (dev.bondState == BluetoothDevice.BOND_BONDED) return onResult(true)
        val filter = android.content.IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        val r = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, i: android.content.Intent) {
                val state = i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1)
                if (state == BluetoothDevice.BOND_BONDED || state == BluetoothDevice.BOND_NONE) {
                    try { ctx.unregisterReceiver(this) } catch (e: Exception) {}
                    onResult(state == BluetoothDevice.BOND_BONDED)
                }
            }
        }
        ctx.registerReceiver(r, filter)
        if (!dev.createBond()) { try { ctx.unregisterReceiver(r) } catch (e: Exception) {}; onResult(false) }
    }
}

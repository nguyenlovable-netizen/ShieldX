package com.shieldx.app

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat

class WatchService : Service() {
    private val h = Handler(Looper.getMainLooper())
    private var armed = false
    private var mic = false
    private val cams = mutableSetOf<String>()
    private var lastKey = ""
    private var started = false

    private lateinit var am: AudioManager
    private lateinit var camMgr: CameraManager
    private lateinit var cm: ConnectivityManager

    private val audioCb = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
            val on = !configs.isNullOrEmpty()
            if (on && !mic && armed) {
                Notifier.alert(
                    this@WatchService, "🎤 Micro đang được sử dụng",
                    "Một ứng dụng đang ghi âm. Không phải bạn? Mở ShieldX → Ứng dụng để kiểm tra app giữ quyền Micro.",
                    Level.WARN
                )
            }
            mic = on
        }
    }

    private val camCb = object : CameraManager.AvailabilityCallback() {
        override fun onCameraUnavailable(cameraId: String) {
            val first = cams.isEmpty()
            cams.add(cameraId)
            if (first && armed) {
                Notifier.alert(
                    this@WatchService, "📷 Camera đang được mở",
                    "Một ứng dụng đang dùng camera. Nếu bạn không chụp/quay, hãy kiểm tra ngay.",
                    Level.WARN
                )
            }
        }

        override fun onCameraAvailable(cameraId: String) {
            cams.remove(cameraId)
        }
    }

    private val netCb = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            h.postDelayed({ announce() }, 2500)
        }

        override fun onLost(network: Network) {
            h.postDelayed({ announce() }, 1500)
        }
    }

    private fun announce() {
        try {
            val i = NetworkAudit.snapshot(this)
            if (i.key == lastKey) return
            lastKey = i.key
            if (i.key == "none" || !armed) return
            Notifier.alert(this, "📶 ${i.summary}", i.detail, i.level)
        } catch (e: Exception) { }
    }

    override fun onCreate() {
        super.onCreate()
        Notifier.ensure(this)
        am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        camMgr = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        cm = getSystemService(ConnectivityManager::class.java)
        lastKey = try { NetworkAudit.snapshot(this).key } catch (e: Exception) { "" }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = NotificationCompat.Builder(this, Notifier.CH_WATCH)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle("ShieldX đang bảo vệ")
            .setContentText("Giám sát micro, camera và mạng")
            .setContentIntent(Notifier.openApp(this))
            .setOngoing(true)
            .setColor(C.OK)
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)

        if (!started) {
            started = true
            try { am.registerAudioRecordingCallback(audioCb, h) } catch (e: Exception) { }
            try { camMgr.registerAvailabilityCallback(camCb, h) } catch (e: Exception) { }
            try { cm.registerDefaultNetworkCallback(netCb) } catch (e: Exception) { }
            h.postDelayed({ armed = true }, 1500)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        try { am.unregisterAudioRecordingCallback(audioCb) } catch (e: Exception) { }
        try { camMgr.unregisterAvailabilityCallback(camCb) } catch (e: Exception) { }
        try { cm.unregisterNetworkCallback(netCb) } catch (e: Exception) { }
        h.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

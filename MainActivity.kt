package com.nutbot.auto

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** Screen-capture ka latest frame (Android 10+ ke liye MediaProjection se). */
object Capture {
    @Volatile var ready = false
    @Volatile var capW = 0
    @Volatile var capH = 0
    @Volatile var realW = 0
    @Volatile var realH = 0
    private var reader: ImageReader? = null
    private var last: Bitmap? = null

    fun attach(r: ImageReader, cw: Int, ch: Int, rw: Int, rh: Int) {
        reader = r; capW = cw; capH = ch; realW = rw; realH = rh; last = null; ready = true
    }

    fun detach() { ready = false; reader = null; last = null }

    @Synchronized
    fun latest(): Bitmap? {
        val r = reader ?: return null
        val img = try { r.acquireLatestImage() } catch (e: Exception) { null }
        if (img != null) {
            try {
                val p = img.planes[0]
                val rowPad = p.rowStride - p.pixelStride * capW
                val full = Bitmap.createBitmap(capW + rowPad / p.pixelStride, capH, Bitmap.Config.ARGB_8888)
                full.copyPixelsFromBuffer(p.buffer)
                last = if (rowPad == 0) full else Bitmap.createBitmap(full, 0, 0, capW, capH).also { full.recycle() }
            } finally { img.close() }
        }
        return last
    }
}

class CaptureService : Service() {
    private var proj: MediaProjection? = null
    private var vd: VirtualDisplay? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val nb: Notification.Builder
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel("cap", "NutBot", NotificationManager.IMPORTANCE_LOW))
            nb = Notification.Builder(this, "cap")
        } else {
            nb = Notification.Builder(this)
        }
        nb.setContentTitle("NutBot: screen capture chalu hai").setSmallIcon(android.R.drawable.ic_menu_camera)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, nb.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, nb.build())
        }

        val code = intent?.getIntExtra("code", 0) ?: 0
        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra<Intent>("data")
        if (data == null) { stopSelf(); return START_NOT_STICKY }

        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val p = mpm.getMediaProjection(code, data)
        proj = p
        p.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { Capture.detach() }
        }, Handler(Looper.getMainLooper()))

        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(dm)
        val rw = dm.widthPixels; val rh = dm.heightPixels
        val cw = if (rw > 720) 720 else rw
        val ch = rh * cw / rw
        val reader = ImageReader.newInstance(cw, ch, PixelFormat.RGBA_8888, 2)
        vd = p.createVirtualDisplay(
            "nutbot", cw, ch, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.surface, null, null
        )
        Capture.attach(reader, cw, ch, rw, rh)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        Capture.detach()
        vd?.release()
        proj?.stop()
        super.onDestroy()
    }
}

class MainActivity : Activity() {
    private val REQ = 101

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 48)
        }
        root.addView(TextView(this).apply {
            textSize = 16f
            text = "NutBot\n\n" +
                "Har baar bot chalane se pehle:\n" +
                "1) Neeche 'Screen capture allow karo' dabao aur 'Start now' dabao.\n" +
                "2) Pehli baar: 'Accessibility settings kholo' -> NutBot ON karo.\n" +
                "3) Game kholo -> right-upar '▶ START' dabao.\n" +
                "4) Rokne ke liye '■ STOP'.\n\n" +
                "Bot sirf: bolts ke tap, Level-complete par Next, aur ad ka Close/Skip dabata hai. " +
                "Ad ke 'Install' ya ad ke andar kabhi tap nahi karta."
        }, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(Button(this).apply {
            text = "1) Screen capture allow karo"
            setOnClickListener {
                val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                @Suppress("DEPRECATION")
                startActivityForResult(mpm.createScreenCaptureIntent(), REQ)
            }
        })
        root.addView(Button(this).apply {
            text = "2) Accessibility settings kholo"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
        setContentView(root)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ && resultCode == RESULT_OK && data != null) {
            val i = Intent(this, CaptureService::class.java).putExtra("code", resultCode).putExtra("data", data)
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
            Toast.makeText(this, "Screen capture chalu. Ab game kholo aur START dabao.", Toast.LENGTH_LONG).show()
        }
    }
}

package com.example.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.example.GmxSchematicApp
import com.example.MainActivity
import com.example.R
import com.example.data.db.SchematicEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class SchematicOverlayService : Service() {

    companion object {
        private const val CHANNEL_ID = "gmx_overlay_channel"
        private const val NOTIFICATION_ID = 4102
        const val ACTION_STOP = "com.example.overlay.STOP"

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, SchematicOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, SchematicOverlayService::class.java))
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private var rootView: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private lateinit var titleText: TextView
    private lateinit var layerText: TextView
    private lateinit var layerImage: ImageView
    private lateinit var contentContainer: LinearLayout
    private lateinit var collapseBtn: ImageButton
    private lateinit var opacityBtn: TextView
    private lateinit var characterView: GmxOverlayCharacterView

    private var currentSchematic: SchematicEntity? = null
    private var currentLayer: Int = 0
    private var isCollapsed = false
    private var overlayAnimPrefEnabled = true
    private var opacityLevel = 0 // 0=100%, 1=80%, 2=55%
    private var renderJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        buildOverlayView()
        OverlayStateBus.setOverlayRunning(true)
        observeActiveSchematic()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        OverlayStateBus.setOverlayRunning(false)
        renderJob?.cancel()
        serviceScope.cancel()
        rootView?.let { view ->
            if (view.isAttachedToWindow) {
                windowManager.removeView(view)
            }
        }
        rootView = null
    }

    private fun startAsForeground() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.overlay_notification_channel),
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, SchematicOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.overlay_notification_title))
            .setContentText(getString(R.string.overlay_notification_text))
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Hide", stopIntent)
            .build()

        startForeground(NOTIFICATION_ID, notification)
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).roundToInt()

    @SuppressLint("ClickableViewAccessibility")
    private fun buildOverlayView() {
        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            dp(260),
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(20)
            y = dp(96)
        }
        layoutParams = params

        val cardBg = GradientDrawable().apply {
            setColor(Color.parseColor("#E6101B14"))
            cornerRadius = dp(16).toFloat()
            setStroke(dp(1), Color.parseColor("#4D52B788"))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg
            elevation = dp(10).toFloat()
        }

        // Draggable dark green header bar
        val headerBg = GradientDrawable().apply {
            setColor(Color.parseColor("#1B4D2E"))
            cornerRadii = floatArrayOf(
                dp(16).toFloat(), dp(16).toFloat(),
                dp(16).toFloat(), dp(16).toFloat(),
                0f, 0f, 0f, 0f
            )
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = headerBg
            setPadding(dp(12), dp(8), dp(8), dp(8))
        }

        titleText = TextView(this).apply {
            text = "GMX Schematic"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        opacityBtn = TextView(this).apply {
            text = "100%"
            setTextColor(Color.parseColor("#D8F3DC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.MONOSPACE
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setOnClickListener {
                opacityLevel = (opacityLevel + 1) % 3
                val alpha = when (opacityLevel) {
                    1 -> 0.80f
                    2 -> 0.55f
                    else -> 1.0f
                }
                text = when (opacityLevel) {
                    1 -> "80%"
                    2 -> "55%"
                    else -> "100%"
                }
                root.alpha = alpha
            }
        }

        collapseBtn = ImageButton(this).apply {
            setImageResource(android.R.drawable.arrow_up_float)
            setColorFilter(Color.WHITE)
            background = null
            minimumWidth = dp(40)
            minimumHeight = dp(40)
            contentDescription = "Collapse or expand overlay"
            setOnClickListener {
                isCollapsed = !isCollapsed
                contentContainer.visibility = if (isCollapsed) View.GONE else View.VISIBLE
                characterView.setAnimationEnabled(overlayAnimPrefEnabled && !isCollapsed)
                setImageResource(
                    if (isCollapsed) android.R.drawable.arrow_down_float
                    else android.R.drawable.arrow_up_float
                )
            }
        }

        val closeBtn = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setColorFilter(Color.WHITE)
            background = null
            minimumWidth = dp(40)
            minimumHeight = dp(40)
            contentDescription = "Close overlay"
            setOnClickListener {
                stopSelf()
            }
        }

        header.addView(titleText)
        header.addView(opacityBtn)
        header.addView(collapseBtn)
        header.addView(closeBtn)

        // Drag handling on header
        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f
        header.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x
                    initY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initX + (event.rawX - touchX).roundToInt()
                    params.y = initY + (event.rawY - touchY).roundToInt()
                    windowManager.updateViewLayout(root, params)
                    true
                }
                else -> false
            }
        }

        contentContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }

        val previewFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(190)
            )
            clipChildren = true
            clipToPadding = true
        }

        layerImage = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.parseColor("#18261E"))
        }

        characterView = GmxOverlayCharacterView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                dp(46),
                dp(66),
                Gravity.BOTTOM or Gravity.END
            )
        }

        previewFrame.addView(layerImage)
        previewFrame.addView(characterView)

        val controlsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }

        val btnBg = {
            GradientDrawable().apply {
                setColor(Color.parseColor("#1B4D2E"))
                cornerRadius = dp(10).toFloat()
            }
        }

        val downBtn = ImageButton(this).apply {
            setImageResource(android.R.drawable.arrow_down_float)
            setColorFilter(Color.WHITE)
            background = btnBg()
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
            contentDescription = getString(R.string.layer_down_desc)
            setOnClickListener { stepLayer(-1) }
        }

        layerText = TextView(this).apply {
            text = "No schematic"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val upBtn = ImageButton(this).apply {
            setImageResource(android.R.drawable.arrow_up_float)
            setColorFilter(Color.WHITE)
            background = btnBg()
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
            contentDescription = getString(R.string.layer_up_desc)
            setOnClickListener { stepLayer(1) }
        }

        controlsRow.addView(downBtn)
        controlsRow.addView(layerText)
        controlsRow.addView(upBtn)

        contentContainer.addView(previewFrame)
        contentContainer.addView(controlsRow)

        root.addView(header)
        root.addView(contentContainer)

        rootView = root
        windowManager.addView(root, params)
    }

    private fun observeActiveSchematic() {
        val repo = (application as GmxSchematicApp).repository
        serviceScope.launch {
            repo.preferences.collectLatest { prefs ->
                overlayAnimPrefEnabled = prefs.overlayAnimationEnabled
                characterView.setAnimationEnabled(overlayAnimPrefEnabled && !isCollapsed)

                val id = prefs.activeSchematicId
                if (id == null) {
                    currentSchematic = null
                    titleText.text = "GMX Schematic"
                    layerText.text = "Import a schematic"
                    layerImage.setImageBitmap(null)
                } else {
                    val entity = repo.getSchematicById(id)
                    currentSchematic = entity
                    if (entity != null) {
                        titleText.text = entity.fileName
                        currentLayer = prefs.activeLayer.coerceIn(0, (entity.height - 1).coerceAtLeast(0))
                        renderCurrentLayer(entity, currentLayer)
                    }
                }
            }
        }
    }

    private fun stepLayer(delta: Int) {
        val schematic = currentSchematic ?: return
        val next = (currentLayer + delta).coerceIn(0, (schematic.height - 1).coerceAtLeast(0))
        if (next == currentLayer) return
        currentLayer = next
        val repo = (application as GmxSchematicApp).repository
        serviceScope.launch {
            repo.saveActiveLayer(schematic.id, next)
            OverlayStateBus.notifyLayerChangedFromOverlay(schematic.id, next)
        }
        renderCurrentLayer(schematic, next)
    }

    private fun renderCurrentLayer(schematic: SchematicEntity, layer: Int) {
        layerText.text = getString(R.string.layer_label_format, layer + 1, schematic.height)
        val repo = (application as GmxSchematicApp).repository
        renderJob?.cancel()
        renderJob = serviceScope.launch {
            try {
                val prefs = repo.preferences.first()
                val bmp: Bitmap = repo.renderLayerForSchematic(schematic, layer, prefs)
                layerImage.setImageBitmap(bmp)
            } catch (_: Exception) {
            }
        }
    }
}

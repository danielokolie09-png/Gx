package com.example.minecraft.render

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

@SuppressLint("ViewConstructor")
class SchematicGLSurfaceView(
    context: Context,
    val renderer: Schematic3DRenderer,
    private val onCameraUpdated: (zoom: Float, hasCustomTransform: Boolean) -> Unit
) : GLSurfaceView(context) {

    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var lastFocusX = 0f
    private var lastFocusY = 0f
    private var isScaling = false

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                isScaling = true
                lastFocusX = detector.focusX
                lastFocusY = detector.focusY
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val factor = detector.scaleFactor
                renderer.zoomFactor = (renderer.zoomFactor * factor).coerceIn(0.3f, 5.5f)
                val dx = detector.focusX - lastFocusX
                val dy = detector.focusY - lastFocusY
                renderer.panX += dx
                renderer.panY += dy
                lastFocusX = detector.focusX
                lastFocusY = detector.focusY
                requestRender()
                notifyCamera()
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                isScaling = false
            }
        }
    )

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                resetCamera()
                return true
            }
        }
    )

    init {
        setEGLContextClientVersion(2)
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
        preserveEGLContextOnPause = true
    }

    fun resetCamera() {
        renderer.resetCamera()
        requestRender()
        notifyCamera()
    }

    private fun notifyCamera() {
        val modified = renderer.zoomFactor != 1.0f ||
            renderer.panX != 0f ||
            renderer.panY != 0f ||
            renderer.yawDeg != 38f ||
            renderer.pitchDeg != 34f
        onCameraUpdated(renderer.zoomFactor, modified)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        gestureDetector.onTouchEvent(event)
        scaleDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastTouchX = event.x
                lastTouchY = event.y
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isScaling && event.pointerCount == 1) {
                    val dx = event.x - lastTouchX
                    val dy = event.y - lastTouchY
                    renderer.yawDeg = (renderer.yawDeg - dx * 0.45f) % 360f
                    renderer.pitchDeg = (renderer.pitchDeg + dy * 0.45f).coerceIn(-85f, 85f)
                    lastTouchX = event.x
                    lastTouchY = event.y
                    requestRender()
                    notifyCamera()
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.pointerCount == 2) {
                    val remainingIdx = if (event.actionIndex == 0) 1 else 0
                    lastTouchX = event.getX(remainingIdx)
                    lastTouchY = event.getY(remainingIdx)
                }
            }
        }
        return true
    }
}

@Composable
fun Schematic3DView(
    meshData: VoxelMeshData?,
    showGrid: Boolean,
    backgroundColor: Color,
    blockSizeSettingPx: Int,
    resetCameraSignal: Int,
    onCameraUpdated: (zoom: Float, hasCustomTransform: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestCallback by rememberUpdatedState(onCameraUpdated)

    val renderer = remember { Schematic3DRenderer() }
    val glView = remember {
        SchematicGLSurfaceView(
            context = context,
            renderer = renderer,
            onCameraUpdated = { zoom, modified -> latestCallback(zoom, modified) }
        )
    }

    // Apply blockSizeSettingPx as subtle baseline zoom adjustment when user hasn't customized
    LaunchedEffect(blockSizeSettingPx) {
        val targetBase = (blockSizeSettingPx / 16f).coerceIn(0.6f, 1.8f)
        if (renderer.zoomFactor == 1.0f || targetBase != 1.0f) {
            renderer.zoomFactor = targetBase
            glView.requestRender()
            latestCallback(renderer.zoomFactor, renderer.zoomFactor != 1.0f)
        }
    }

    LaunchedEffect(meshData) {
        renderer.setMeshData(meshData)
        glView.requestRender()
    }

    LaunchedEffect(showGrid, backgroundColor) {
        renderer.showGrid = showGrid
        renderer.bgColorInt = backgroundColor.toArgb()
        glView.requestRender()
    }

    LaunchedEffect(resetCameraSignal) {
        if (resetCameraSignal > 0) {
            glView.resetCamera()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glView.onResume()
                Lifecycle.Event.ON_PAUSE -> glView.onPause()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    AndroidView(
        factory = { glView },
        modifier = modifier
    )
}

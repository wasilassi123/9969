package com.example.laptopremote

import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import org.webrtc.SurfaceViewRenderer

@Composable
fun AndroidViewCompatRemoteVideo(
    renderer: SurfaceViewRenderer,
    modifier: Modifier = Modifier,
    onMove: (Float, Float) -> Unit,
    onAbsolute: (Float, Float) -> Unit,
    onClick: () -> Unit,
    onRightClick: () -> Unit,
    onScroll: (Int, Int) -> Unit
) {
    AndroidView(factory = { renderer }, modifier = modifier, update = {
        var downX = 0f
        var downY = 0f
        var lastX = 0f
        var lastY = 0f
        var moved = false
        var longPress = false
        var pointerCount = 1
        it.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x; downY = event.y; lastX = event.x; lastY = event.y
                    moved = false; longPress = false; pointerCount = 1
                    onAbsolute(event.x / it.width.coerceAtLeast(1), event.y / it.height.coerceAtLeast(1))
                }
                MotionEvent.ACTION_POINTER_DOWN -> { pointerCount = event.pointerCount }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.x - lastX; val dy = event.y - lastY
                    if (kotlin.math.abs(event.x - downX) > 12 || kotlin.math.abs(event.y - downY) > 12) moved = true
                    if (event.pointerCount >= 2) {
                        val scrollY = (dy / 24).toInt()
                        if (scrollY != 0) onScroll(0, scrollY)
                    } else if (moved) onMove(dx, dy)
                    lastX = event.x; lastY = event.y
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved && !longPress) onClick()
                    it.performClick()
                }
                MotionEvent.ACTION_CANCEL -> {}
            }
            true
        }
    })
}

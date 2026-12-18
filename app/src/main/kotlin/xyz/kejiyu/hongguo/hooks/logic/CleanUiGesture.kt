package xyz.kejiyu.hongguo.hooks

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.widget.Toast
import xyz.kejiyu.hongguo.LogUtil

private fun Hooks.applyCleanUiGroup(hide: Boolean, reason: String) {
    val act = gCurrentActivity

    gControlOn = hide
    gPlayerOn = hide
    gProgressOff = hide
    savePref("control_hide", hide)
    savePref("player_bar", hide)
    savePref("progress_off", hide)

    if (hide) {
        setVideoToolbarsVisible(gRestoreControlsOnPause && gVideoPaused)
    } else {
        restoreAllSavedViews()
        restoreShortVideoNativeControls()
        restoreNativeBottomWindowColor(act)
        setVideoToolbarsVisible(true)
        for (root in collectAllWindows()) scanTreeProgressRestore(root)
        mainHandler.postDelayed({ restoreShortVideoNativeControls(); scanAllWindows() }, 120L)
    }
    applyToCurrent()
    LogUtil.info("长按顶部切换界面精简 -> ${if (hide) "隐藏" else "显示"} | $reason")
    try {
        val ctx: Context? = act ?: appCtx
        if (ctx != null) {
            Toast.makeText(ctx, if (hide) "已隐藏界面控件" else "已恢复界面控件", Toast.LENGTH_SHORT).show()
        }
    } catch (_: Throwable) {}
}

private fun Hooks.dpToPx(dp: Float): Float {
    val density = try {
        gCurrentActivity?.resources?.displayMetrics?.density
    } catch (_: Throwable) { null } ?: 3f
    return dp * density
}

private fun Hooks.cancelLongPressTimer() {
    gLongPressRunnable?.let { mainHandler.removeCallbacks(it) }
    gLongPressRunnable = null
}

internal fun Hooks.resetTopLongPressState() {
    cancelLongPressTimer()
    gLongPressTracking = false
    gLongPressConsuming = false
}

private fun Hooks.cancelHostTouchSequence() {
    val act = gCurrentActivity ?: return
    try {
        val now = SystemClock.uptimeMillis()
        val cancel = MotionEvent.obtain(
            now, now, MotionEvent.ACTION_CANCEL,
            gLongPressLocalX, gLongPressLocalY, 0,
        )
        gInjectingCancel = true
        try { act.dispatchTouchEvent(cancel) } finally {
            gInjectingCancel = false
            cancel.recycle()
        }
    } catch (_: Throwable) { gInjectingCancel = false }
}

internal fun Hooks.handleTopLongPressEvent(ev: android.view.MotionEvent?): Boolean {
    if (ev == null || gInjectingCancel) return false
    try {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                resetTopLongPressState()
                if (ev.rawY > dpToPx(TOP_LONG_PRESS_ZONE_DP)) return false

                gLongPressTracking = true
                gLongPressStartX = ev.rawX
                gLongPressStartY = ev.rawY
                gLongPressLocalX = ev.x
                gLongPressLocalY = ev.y
                val runnable = Runnable {
                    if (!gLongPressTracking) return@Runnable
                    gLongPressTracking = false

                    gLongPressConsuming = true
                    cancelHostTouchSequence()
                    applyCleanUiGroup(!gControlOn, "long-press")
                }
                gLongPressRunnable = runnable
                mainHandler.postDelayed(runnable, TOP_LONG_PRESS_TIMEOUT_MS)

                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (gLongPressTracking) {
                    val slop = dpToPx(TOP_LONG_PRESS_SLOP_DP)
                    if (kotlin.math.abs(ev.rawX - gLongPressStartX) > slop ||
                        kotlin.math.abs(ev.rawY - gLongPressStartY) > slop
                    ) {
                        cancelLongPressTimer()
                        gLongPressTracking = false
                    }
                }
                return gLongPressConsuming
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val consuming = gLongPressConsuming
                resetTopLongPressState()
                return consuming
            }
        }
    } catch (_: Throwable) { resetTopLongPressState() }
    return gLongPressConsuming
}
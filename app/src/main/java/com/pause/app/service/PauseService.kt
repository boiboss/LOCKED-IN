package com.pause.app.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import com.pause.app.data.PauseApp
import com.pause.app.ui.GateActivity
import kotlinx.coroutines.*

class PauseService : AccessibilityService() {
    companion object { var instance: PauseService? = null }
    private val app get() = application as PauseApp
    private val timers = mutableMapOf<String, Job>()
    private var foreground = ""
    private var check: Job? = null

    override fun onServiceConnected() {
        instance = this
        app.scope.launch {
            app.dao.active(System.currentTimeMillis()).forEach { schedule(it.pkg, it.allowedUntil) }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // Keyboards and the notification shade are not app switches
        val ime = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.substringBefore('/')
        if (pkg == "com.android.systemui" || pkg == ime) return
        foreground = pkg
        check?.cancel()
        if (pkg == packageName) return
        check = app.scope.launch {
            val target = app.dao.find(pkg) ?: return@launch
            if (target.allowedUntil <= System.currentTimeMillis()) showGate(pkg, expired = false)
        }
    }

    /** Re-raises the gate when time is up, only if the app is still in front. */
    fun schedule(pkg: String, until: Long) {
        timers.remove(pkg)?.cancel()
        timers[pkg] = app.scope.launch {
            delay((until - System.currentTimeMillis()).coerceAtLeast(0))
            if (foreground == pkg && app.dao.find(pkg) != null) showGate(pkg, expired = true)
        }
    }

    private fun showGate(pkg: String, expired: Boolean) = startActivity(
        Intent(this, GateActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra("pkg", pkg).putExtra("expired", expired)
    )

    override fun onInterrupt() = Unit
    override fun onDestroy() {
        instance = null
        timers.values.forEach { it.cancel() }
        super.onDestroy()
    }
}

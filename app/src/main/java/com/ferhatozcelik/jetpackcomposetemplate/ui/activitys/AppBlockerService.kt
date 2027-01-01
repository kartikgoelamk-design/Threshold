package com.ferhatozcelik.jetpackcomposetemplate.ui.activitys

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

class AppBlockerService : AccessibilityService() {

    private var lastCheckTime = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg == packageName || pkg == "com.android.systemui") return

        val now = System.currentTimeMillis()
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && now - lastCheckTime < 2500L) {
            return
        }
        lastCheckTime = now

        if (GatekeeperEngine.shouldBlock(this, pkg)) {
            val appName = try {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
            } catch (_: Exception) {
                pkg
            }

            val intent = Intent(this, GatekeeperActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra("blocked_pkg", pkg)
                putExtra("blocked_app_name", appName)
            }
            startActivity(intent)
        }
    }

    override fun onInterrupt() {}
}

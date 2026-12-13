package com.kanatix.kayit

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * Görüşme modu için erişilebilirlik hizmeti. Hiçbir ekran içeriğini okumaz;
 * sadece açık olması, Android'in görüşme sırasında uygulamanın mikrofonu
 * kullanmasına izin vermesini sağlar.
 */
class ErisimServisi : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    companion object {
        fun acikMi(ctx: Context): Boolean {
            val hedef = ComponentName(ctx, ErisimServisi::class.java).flattenToString()
            val liste = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            return liste.split(':').any { it.equals(hedef, ignoreCase = true) }
        }
    }
}

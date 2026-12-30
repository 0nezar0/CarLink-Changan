package com.carlink.legacy.car

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import androidx.annotation.RequiresApi

/** The window list of Android 5 and later, apart so that Android 4.4 never loads it. */
@RequiresApi(21)
internal object WindowsApi21 {
    const val WINDOWS_CHANGED = AccessibilityEvent.TYPE_WINDOWS_CHANGED

    fun watchWindows(service: AccessibilityService) {
        service.serviceInfo = service.serviceInfo?.apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOWS_CHANGED
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
    }

    fun frontPackage(service: AccessibilityService): String? {
        val apps = service.windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        return (apps.firstOrNull { it.isFocused } ?: apps.firstOrNull { it.isActive })?.root?.packageName?.toString()
    }

    /** Whether a window of [pkg] that is neither an app nor the keyboard covers part of the screen. */
    fun shows(service: AccessibilityService, pkg: String): Boolean = runCatching {
        val bounds = Rect()
        service.windows.any {
            it.getBoundsInScreen(bounds)
            it.type != AccessibilityWindowInfo.TYPE_APPLICATION && it.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD &&
                !bounds.isEmpty && it.root?.packageName?.toString() == pkg
        }
    }.getOrDefault(false)
}

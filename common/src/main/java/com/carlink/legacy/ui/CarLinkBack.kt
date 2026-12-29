package com.carlink.legacy.ui

import android.app.Activity
import android.os.Build
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.annotation.RequiresApi

/**
 * The Back swipe on Android 16 and later. For an app built for them, the system no longer calls
 * `onBackPressed` or sends the Back key: without a callback of its own a screen is simply closed.
 * Earlier versions ignore the callback and still call `onBackPressed`.
 */
class CarLinkBack(private val activity: Activity, private val onBack: () -> Unit) {
    private var callback: Any? = null

    internal val handling get() = callback != null

    /** [wanted] false leaves Back to the system, with its own animation out of the app. */
    fun handle(wanted: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || wanted == (callback != null)) return
        callback = if (wanted) Api33.register(activity, onBack) else { Api33.unregister(activity, callback); null }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private object Api33 {
        fun register(activity: Activity, onBack: () -> Unit): Any = OnBackInvokedCallback { onBack() }.also {
            activity.onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, it)
        }
        fun unregister(activity: Activity, callback: Any?) =
            activity.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(callback as OnBackInvokedCallback)
    }
}

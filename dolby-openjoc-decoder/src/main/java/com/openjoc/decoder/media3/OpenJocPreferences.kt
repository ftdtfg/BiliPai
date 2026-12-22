package com.openjoc.decoder.media3

import android.content.Context
import android.util.Log
import com.openjoc.decoder.OpenJocNative
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Persistent preference and native availability guard for the OpenJOC 7.1.2 Dolby engine.
 */
object OpenJocPreferences {
    private const val TAG = "OpenJocPrefs"
    private const val PREFS_NAME = "openjoc_dolby_prefs"
    private const val KEY_ENABLED = "openjoc_dolby_enabled"

    private val initialized = AtomicBoolean(false)
    @Volatile
    private var cachedEnabled: Boolean = true
    private val _enabledFlow = MutableStateFlow(true)
    val enabledFlow: StateFlow<Boolean> = _enabledFlow.asStateFlow()

    @Volatile
    private var nativeAvailable: Boolean? = null

    fun init(context: Context) {
        if (initialized.compareAndSet(false, true)) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val value = prefs.getBoolean(KEY_ENABLED, true)
            cachedEnabled = value
            _enabledFlow.value = value
        }
    }

    fun isEnabled(context: Context): Boolean {
        init(context)
        return cachedEnabled
    }

    fun isEnabledCached(): Boolean = cachedEnabled

    fun setEnabled(context: Context, enabled: Boolean) {
        init(context)
        cachedEnabled = enabled
        _enabledFlow.value = enabled
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
        Log.i(TAG, "OpenJOC 7.1.2 Dolby engine enabled=$enabled")
    }

    fun isNativeLibraryAvailable(): Boolean {
        nativeAvailable?.let { return it }
        val ok = runCatching {
            val h = OpenJocNative.nativeCreate("7.1.2")
            if (h != 0L) {
                OpenJocNative.nativeDestroy(h)
                true
            } else {
                false
            }
        }.onFailure { err ->
            Log.e(TAG, "OpenJOC native library check failed", err)
        }.getOrDefault(false)
        nativeAvailable = ok
        return ok
    }
}

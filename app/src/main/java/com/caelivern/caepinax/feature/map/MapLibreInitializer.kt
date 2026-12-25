package com.caelivern.caepinax.feature.map

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import org.maplibre.android.MapLibre
import java.util.concurrent.atomic.AtomicBoolean

enum class MapRendererMode {
    MAPLIBRE_NATIVE,
    SIMULATED_FALLBACK
}

/**
 * Allows deterministic instrumented tests to exercise the graceful graticule fallback
 * path without mocking production renderer internals.
 */
val LocalCaepinaxMapRendererMode = staticCompositionLocalOf { MapRendererMode.MAPLIBRE_NATIVE }

/**
 * Thread-safe one-time MapLibre Native initializer enforcing zero-network offline posture.
 */
object MapLibreInitializer {
    private val initialized = AtomicBoolean(false)

    @Volatile
    private var initError: Throwable? = null

    fun ensureInitialized(context: Context): Result<Unit> {
        if (initialized.get()) return Result.success(Unit)
        initError?.let { return Result.failure(it) }
        return synchronized(this) {
            if (initialized.get()) return@synchronized Result.success(Unit)
            initError?.let { return@synchronized Result.failure(it) }
            try {
                MapLibre.getInstance(context.applicationContext)
                // Enforce offline-only behavior so MapLibre never attempts network tile requests.
                MapLibre.setConnected(false)
                initialized.set(true)
                Result.success(Unit)
            } catch (t: Throwable) {
                initError = t
                Result.failure(t)
            }
        }
    }
}

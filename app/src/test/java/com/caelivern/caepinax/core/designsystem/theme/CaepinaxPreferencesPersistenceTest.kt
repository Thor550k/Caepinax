package com.caelivern.caepinax.core.designsystem.theme

import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class CaepinaxPreferencesPersistenceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun appearanceUnitsAndPresetsPersistAcrossStoreRestart() = runTest {
        val prefsFile = File(tempFolder.newFolder("ds1"), "caepinax_prefs.preferences_pb")

        // First process / store lifecycle
        val scope1 = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val ds1 = PreferenceDataStoreFactory.create(scope = scope1, produceFile = { prefsFile })
        val store1 = CaepinaxPreferencesStore(ds1)

        store1.setSurfaceMode(SurfaceMode.HIGH_CONTRAST_LIGHT)
        store1.setDaylightContrastBoost(true)
        store1.setGlassTransparency(18)
        store1.setFontId(BuiltInFont.INTER.storedName)
        store1.setUnitSystem(UnitSystem.IMPERIAL)
        store1.setCoordinateFormat(CoordinateFormat.DMS)
        store1.setReduceMotion(true)
        val swatch = store1.saveCustomSwatch("Glacier Ridge", "#1E90FF")
        store1.setAccentId(swatch.id)

        val beforeRestart = store1.snapshotFlow.first()
        val savedPreset = store1.savePreset("Bright Sun", beforeRestart)
        scope1.cancel()

        // Second process / fresh DataStore reading the same file on disk
        val scope2 = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val ds2 = PreferenceDataStoreFactory.create(scope = scope2, produceFile = { prefsFile })
        val store2 = CaepinaxPreferencesStore(ds2)

        val afterRestart = store2.snapshotFlow.first()
        assertEquals(SurfaceMode.HIGH_CONTRAST_LIGHT, afterRestart.surfaceMode)
        assertTrue(afterRestart.daylightContrastBoost)
        assertEquals(18, afterRestart.glassTransparency)
        assertEquals(BuiltInFont.INTER.storedName, afterRestart.fontId)
        assertEquals(UnitSystem.IMPERIAL, afterRestart.unitSystem)
        assertEquals(CoordinateFormat.DMS, afterRestart.coordinateFormat)
        assertTrue(afterRestart.reduceMotion)
        assertEquals(swatch.id, afterRestart.accentId)
        assertEquals("1E90FF", afterRestart.customSwatches[swatch.id]?.hex)
        assertEquals("Bright Sun", afterRestart.presets[savedPreset.id]?.name)
        scope2.cancel()
    }

    @Test
    fun applyingPresetWithMissingImportedFontFallsBackSafelyToSystemFont() = runTest {
        val prefsFile = File(tempFolder.newFolder("ds2"), "caepinax_prefs.preferences_pb")
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val ds = PreferenceDataStoreFactory.create(scope = scope, produceFile = { prefsFile })
        val store = CaepinaxPreferencesStore(ds)

        val preset = AppearancePreset(
            id = "preset1-test",
            name = "Custom Font Look",
            accentId = BuiltInAccent.SKYSHELL_ICE.storedName,
            surfaceMode = SurfaceMode.SMOKY_SLATE,
            fontId = "font1-" + "a".repeat(64)
        )

        val message = store.applyPreset(preset, isImportedFontAvailable = { false })
        val snapshot = store.snapshotFlow.first()

        assertEquals(BuiltInFont.SYSTEM.storedName, snapshot.fontId)
        assertEquals(SurfaceMode.SMOKY_SLATE, snapshot.surfaceMode)
        assertEquals(BuiltInAccent.SKYSHELL_ICE.storedName, snapshot.accentId)
        assertTrue(message.contains("System Default"))
        scope.cancel()
    }

    @Test
    fun corruptedDataStoreFileRecoversCleanlyToAmoledBlackAndHorizonBlue() = runTest {
        val prefsFile = File(tempFolder.newFolder("ds3"), "caepinax_prefs.preferences_pb")
        prefsFile.writeBytes(byteArrayOf(0x00, 0xFF.toByte(), 0x13, 0x37, 0x42, 0x7F))

        val recovered = AtomicBoolean(false)
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val ds = PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler {
                recovered.set(true)
                emptyPreferences()
            },
            scope = scope,
            produceFile = { prefsFile }
        )
        val store = CaepinaxPreferencesStore(ds)
        val snapshot = store.snapshotFlow.first()

        assertTrue("Corruption handler must trigger on malformed protobuf bytes", recovered.get())
        assertEquals(SurfaceMode.AMOLED_BLACK, snapshot.surfaceMode)
        assertEquals(BuiltInAccent.HORIZON_BLUE.storedName, snapshot.accentId)
        assertFalse(snapshot.daylightContrastBoost)
        scope.cancel()
    }

    @Test
    fun gpsPreferencesPersistAcrossRestartAndAreClampedAndContainNoCoordinates() = runTest {
        val prefsFile = File(tempFolder.newFolder("ds4"), "caepinax_prefs.preferences_pb")
        val scope1 = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val store1 = CaepinaxPreferencesStore(PreferenceDataStoreFactory.create(scope = scope1, produceFile = { prefsFile }))

        val defaults = store1.snapshotFlow.first()
        assertEquals(GpsUpdateProfile.BALANCED, defaults.gpsUpdateProfile)
        assertEquals(25, defaults.accuracyThresholdMeters)
        assertEquals(15, defaults.liveFreshnessTimeoutSeconds)

        store1.setGpsUpdateProfile(GpsUpdateProfile.HIGH_ACCURACY_TRAIL)
        store1.setAccuracyThresholdMeters(40)
        store1.setLiveFreshnessTimeoutSeconds(30)
        scope1.cancel()

        val scope2 = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val store2 = CaepinaxPreferencesStore(PreferenceDataStoreFactory.create(scope = scope2, produceFile = { prefsFile }))
        val restored = store2.snapshotFlow.first()
        assertEquals(GpsUpdateProfile.HIGH_ACCURACY_TRAIL, restored.gpsUpdateProfile)
        assertEquals(40, restored.accuracyThresholdMeters)
        assertEquals(30, restored.liveFreshnessTimeoutSeconds)

        store2.setAccuracyThresholdMeters(5)
        store2.setLiveFreshnessTimeoutSeconds(999)
        val clamped = store2.snapshotFlow.first()
        assertEquals(ACCURACY_THRESHOLD_MIN_M, clamped.accuracyThresholdMeters)
        assertEquals(FRESHNESS_TIMEOUT_MAX_S, clamped.liveFreshnessTimeoutSeconds)
        scope2.cancel()

        // Privacy guard: only the three GPS preference keys may exist; no coordinate data is persisted.
        val raw = prefsFile.readBytes().toString(Charsets.ISO_8859_1).lowercase()
        assertFalse(raw.contains("latitude"))
        assertFalse(raw.contains("longitude"))
        assertTrue(raw.contains("gps_update_profile"))
    }

    @Test
    fun cancellingCallerScopeMidWriteDoesNotDropPreferenceUpdate() = runTest {
        val prefsFile = File(tempFolder.newFolder("ds5"), "caepinax_prefs.preferences_pb")
        val dsScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val store = CaepinaxPreferencesStore(PreferenceDataStoreFactory.create(scope = dsScope, produceFile = { prefsFile }))

        val transientUiScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        val job = transientUiScope.launch(start = CoroutineStart.UNDISPATCHED) {
            store.setGpsUpdateProfile(GpsUpdateProfile.BATTERY_SAVER)
        }
        // Simulate immediate Back navigation cancelling the screen's rememberCoroutineScope()
        transientUiScope.cancel()
        job.join()

        val saved = store.snapshotFlow.first()
        assertEquals(GpsUpdateProfile.BATTERY_SAVER, saved.gpsUpdateProfile)
        dsScope.cancel()
    }

    @Test
    fun headingReferencePreferencePersistsAcrossRestart() = runTest {
        val prefsFile = File(tempFolder.newFolder("ds6"), "caepinax_prefs.preferences_pb")
        val scope1 = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val store1 = CaepinaxPreferencesStore(PreferenceDataStoreFactory.create(scope = scope1, produceFile = { prefsFile }))
        assertEquals(HeadingReferencePreference.MAGNETIC, store1.snapshotFlow.first().headingReference)
        store1.setHeadingReference(HeadingReferencePreference.TRUE_NORTH)
        scope1.cancel()

        val scope2 = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val store2 = CaepinaxPreferencesStore(PreferenceDataStoreFactory.create(scope = scope2, produceFile = { prefsFile }))
        assertEquals(HeadingReferencePreference.TRUE_NORTH, store2.snapshotFlow.first().headingReference)
        scope2.cancel()
    }
}

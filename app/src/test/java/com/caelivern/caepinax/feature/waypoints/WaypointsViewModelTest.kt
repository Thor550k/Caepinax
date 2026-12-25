package com.caelivern.caepinax.feature.waypoints

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesStore
import com.caelivern.caepinax.core.location.DegradedReason
import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.location.GnssFixSample
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.location.StaleReason
import com.caelivern.caepinax.core.location.UnavailableReason
import com.caelivern.caepinax.core.waypoints.data.WaypointRepository
import com.caelivern.caepinax.core.waypoints.model.Waypoint
import com.caelivern.caepinax.core.waypoints.model.WaypointColor
import com.caelivern.caepinax.core.waypoints.model.WaypointIcon
import com.caelivern.caepinax.core.waypoints.model.WaypointProvenance
import com.caelivern.caepinax.core.waypoints.model.WaypointSortOrder
import com.caelivern.caepinax.core.waypoints.model.WaypointValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private class FakeWaypointRepository : WaypointRepository {
    private val items = MutableStateFlow<List<Waypoint>>(emptyList())
    private var seq = 0

    override fun observeWaypoints(): Flow<List<Waypoint>> = items

    override fun observeWaypoint(id: String): Flow<Waypoint?> =
        items.map { list -> list.firstOrNull { it.id == id } }

    override fun observeCollections(): Flow<List<String>> =
        items.map { list ->
            list.mapNotNull { it.collection }
                .distinct()
                .sortedWith(String.CASE_INSENSITIVE_ORDER)
        }

    override suspend fun getById(id: String): Waypoint? =
        items.value.firstOrNull { it.id == id }

    override suspend fun save(waypoint: Waypoint): Waypoint {
        items.update { list -> list.filterNot { it.id == waypoint.id } + waypoint }
        return waypoint
    }

    override suspend fun duplicate(id: String, nowMs: Long): Waypoint? {
        val orig = getById(id) ?: return null
        val copy = orig.copy(
            id = "dup-${++seq}",
            name = WaypointValidator.buildDuplicateName(orig.name),
            createdAtEpochMs = nowMs,
            updatedAtEpochMs = nowMs
        )
        save(copy)
        return copy
    }

    override suspend fun delete(id: String): Waypoint? {
        val orig = getById(id) ?: return null
        items.update { list -> list.filterNot { it.id == id } }
        return orig
    }

    override suspend fun restore(waypoint: Waypoint): Waypoint = save(waypoint)

    override suspend fun setFavorite(id: String, isFavorite: Boolean, nowMs: Long): Boolean {
        val orig = getById(id) ?: return false
        save(orig.copy(isFavorite = isFavorite, updatedAtEpochMs = nowMs))
        return true
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class WaypointsViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var store: CaepinaxPreferencesStore
    private lateinit var repo: FakeWaypointRepository
    private lateinit var vm: WaypointsViewModel
    private var idSeq = 0

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val dataStore = PreferenceDataStoreFactory.create(
            scope = TestScope(testDispatcher),
            produceFile = { tempFolder.newFile("test_wp_prefs.preferences_pb") }
        )
        store = CaepinaxPreferencesStore(dataStore)
        repo = FakeWaypointRepository()
        idSeq = 0
        vm = WaypointsViewModel(
            repository = repo,
            preferencesStore = store,
            nowMs = { 10_000L + idSeq },
            idGenerator = { "id-${++idSeq}" }
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun sampleFix(lat: Double = 37.8651, lon: Double = -119.5383) = GnssFixSample(
        point = GeoPoint(lat, lon),
        accuracyMeters = 6f,
        altitudeMeters = 1800.0,
        speedMps = 0f,
        movementBearingDeg = null,
        bearingAccuracyDeg = null,
        elapsedRealtimeNanos = 1_000_000L,
        bootCount = 1,
        provider = "gps",
        isPrecisePermission = true
    )

    @Test
    fun gpsSaveRejectsUnavailableAndRequiresConfirmationForNonLiveFix() = runTest {
        val denied = vm.saveFromGps(
            rawName = "Nope", rawDescription = "", rawNotes = "", rawCollection = "",
            color = WaypointColor.HORIZON_BLUE, icon = WaypointIcon.GENERAL, isFavorite = false,
            locationState = LocationState.Unavailable(UnavailableReason.COLD_START_NO_FIX, null),
            confirmNonLiveGps = true
        )
        assertTrue(denied is WaypointSaveOutcome.Rejected)

        val degraded = LocationState.DegradedFix(sampleFix(), 1000L, DegradedReason.LOW_ACCURACY, null)
        val unconfirmed = vm.saveFromGps(
            rawName = "Weak", rawDescription = "", rawNotes = "", rawCollection = "",
            color = WaypointColor.TRAIL_AMBER, icon = WaypointIcon.LANDMARK, isFavorite = false,
            locationState = degraded,
            confirmNonLiveGps = false
        )
        assertTrue(unconfirmed is WaypointSaveOutcome.Rejected)

        val confirmed = vm.saveFromGps(
            rawName = "Weak Confirmed", rawDescription = "", rawNotes = "", rawCollection = "Test",
            color = WaypointColor.TRAIL_AMBER, icon = WaypointIcon.LANDMARK, isFavorite = false,
            locationState = LocationState.LastKnown(sampleFix(), 60_000L, StaleReason.AGE_EXCEEDED, false),
            confirmNonLiveGps = true
        )
        assertTrue(confirmed is WaypointSaveOutcome.Saved)
        assertEquals(WaypointProvenance.GPS_CAPTURED, (confirmed as WaypointSaveOutcome.Saved).waypoint.provenance)
    }

    @Test
    fun manualSaveValidatesDmsDuplicateDeleteUndoAndActiveDestination() = runTest {
        val bad = vm.saveManual(
            editingId = null, rawName = "Bad", rawDescription = "", rawNotes = "",
            rawCoordinateInput = "999, 0", rawAltitudeInput = "", rawCollection = "",
            color = WaypointColor.HORIZON_BLUE, icon = WaypointIcon.HOME, isFavorite = false
        )
        assertTrue(bad is WaypointSaveOutcome.Rejected)

        val saved = vm.saveManual(
            editingId = null, rawName = "Summit", rawDescription = "High point", rawNotes = "Great view",
            rawCoordinateInput = "37°51'54.4\" N, 119°32'18.0\" W", rawAltitudeInput = "2500.5",
            rawCollection = "Yosemite", color = WaypointColor.ALPINE_PINE, icon = WaypointIcon.LANDMARK,
            isFavorite = true
        )
        assertTrue(saved is WaypointSaveOutcome.Saved)
        val wp = (saved as WaypointSaveOutcome.Saved).waypoint
        assertEquals(WaypointProvenance.MANUAL_ENTRY, wp.provenance)
        assertEquals("Yosemite", wp.collection)

        vm.setActiveDestination(wp.id)
        advanceUntilIdle()
        val activeAfterSet = withContext(Dispatchers.IO) {
            withTimeout(5_000L) {
                store.snapshotFlow.first { it.activeWaypointId == wp.id }.activeWaypointId
            }
        }
        assertEquals(wp.id, activeAfterSet)

        vm.duplicateWaypoint(wp.id)
        advanceUntilIdle()
        assertEquals(2, repo.observeWaypoints().first().size)

        vm.deleteWaypoint(wp.id)
        advanceUntilIdle()
        assertNull(repo.getById(wp.id))
        val activeAfterDelete = withContext(Dispatchers.IO) {
            withTimeout(5_000L) {
                store.snapshotFlow.first { it.activeWaypointId == null }.activeWaypointId
            }
        }
        assertNull(activeAfterDelete)
        advanceUntilIdle()

        vm.undoDelete()
        advanceUntilIdle()
        assertNotNull(repo.getById(wp.id))

        vm.selectSortOrder(WaypointSortOrder.NAME_ASC)
        vm.updateSearchQuery("summit")
        advanceUntilIdle()
        val latest = withTimeout(2_000L) {
            vm.uiState.first { it.filter.searchQuery == "summit" }
        }
        assertEquals("summit", latest.filter.searchQuery)
        assertEquals(WaypointSortOrder.NAME_ASC, latest.filter.sortOrder)
    }
}

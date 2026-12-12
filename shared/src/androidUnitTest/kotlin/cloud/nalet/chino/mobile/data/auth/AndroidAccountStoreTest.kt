package cloud.nalet.chino.mobile.data.auth

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The phone's account store on Android (issue 21): its cache follows its own
 * writes, and DataStore's flow only to a value not older than the last write.
 * DataStore's emission for one write can come after a later write has landed;
 * such an emission is never taken, so the cache never holds the tokens from
 * before a renewal, and a change after it never writes them back.
 */
class AndroidAccountStoreTest {
    /** The store's file in memory: an edit lands at once; the flow emits
     *  what the test hands it, when it does - as DataStore's own emission
     *  for an earlier edit can come late. [edits]: the file after each. */
    private class LateEmissions : DataStore<Preferences> {
        @Volatile
        var onDisk: Preferences = emptyPreferences()
            private set
        val edits: MutableList<Preferences> = java.util.Collections.synchronizedList(mutableListOf())
        val emissions = MutableSharedFlow<Preferences>(replay = 16).apply { tryEmit(emptyPreferences()) }

        override val data: Flow<Preferences> = emissions

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(onDisk).also {
                onDisk = it
                edits += it
            }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun stop() = scope.cancel()

    private val json = Json { ignoreUnknownKeys = true }

    private fun Preferences.blob(): AccountStoreBlob =
        json.decodeFromString(AccountStoreBlob.serializer(), this[stringPreferencesKey("blob_v1")]!!)

    /** Whether [what] holds throughout [ms]: time for anything that would
     *  follow an emission to do so. */
    private fun holdsFor(ms: Long, what: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) {
            if (!what()) return false
            Thread.sleep(5)
        }
        return what()
    }

    /** Whether [what] comes to hold within [ms]. */
    private fun comesWithin(ms: Long, what: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) {
            if (what()) return true
            Thread.sleep(5)
        }
        return what()
    }

    private val anna = Account(
        id = "anna",
        displayName = "Anna",
        email = "",
        accessToken = "access-before",
        refreshToken = "refresh-before",
        expiresAtEpochMillis = 1_000,
        lastUsedAt = 1,
    )
    private val renewed = Tokens(accessToken = "access-after", refreshToken = "refresh-after", expiresAtEpochMillis = 2_000)

    /** A store whose account was signed in, then renewed, with DataStore's
     *  emission for the sign-in coming after the renewal landed. */
    private fun renewedThenALateEmission(file: LateEmissions): AndroidAccountStore {
        val store = AndroidAccountStore(file, scope)
        runBlocking {
            store.addOrUpdate(anna, setActive = true)
            store.updateTokensForBlocking("anna", renewed)
        }
        file.emissions.tryEmit(file.edits.first())
        return store
    }

    @Test
    fun issue21_anEmissionOfTheTokensBeforeARenewalThatComesLateIsNotTaken() {
        val store = renewedThenALateEmission(LateEmissions())

        assertTrue(holdsFor(500) { store.currentAccessTokenBlocking() == "access-after" })
        assertEquals("refresh-after", store.snapshotBlocking().activeAccount?.refreshToken)
    }

    @Test
    fun issue21_aChangeAfterSuchAnEmissionKeepsTheRenewedTokens() {
        val file = LateEmissions()
        val store = renewedThenALateEmission(file)
        Thread.sleep(300)

        runBlocking { store.addOrUpdate(anna.copy(id = "ben", displayName = "Ben", lastUsedAt = 0)) }

        val written = file.onDisk.blob()
        assertEquals("access-after", written.accounts.single { it.id == "anna" }.accessToken)
        assertEquals(listOf("anna", "ben"), written.accounts.map { it.id })
    }

    @Test
    fun issue21_aLaterWriteToTheFileByAnotherStoreIsTaken() {
        val file = LateEmissions()
        val store = renewedThenALateEmission(file)

        // Another store on the same file renews again: its write is numbered
        // after this store's last one.
        val other = file.onDisk.toMutablePreferences().apply {
            val blob = file.onDisk.blob()
            this[stringPreferencesKey("blob_v1")] = json.encodeToString(
                AccountStoreBlob.serializer(),
                blob.copy(accounts = blob.accounts.map { it.copy(accessToken = "access-from-elsewhere") }),
            )
            this[longPreferencesKey("write_v1")] = this[longPreferencesKey("write_v1")]!! + 1
        }
        file.emissions.tryEmit(other)

        assertTrue(comesWithin(5_000) { store.currentAccessTokenBlocking() == "access-from-elsewhere" })
    }
}

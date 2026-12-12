package cloud.nalet.chino.mobile.data

import cloud.nalet.chino.mobile.data.auth.Account
import cloud.nalet.chino.mobile.data.auth.PlatformAccountStoreFactory
import cloud.nalet.chino.mobile.secureRandomBytes
import kotlinx.coroutines.test.runTest
import platform.Foundation.NSUserDefaults
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** The app's installation id on iOS (change 3.C20's groundwork): 32 hex
 *  digits from the system's secure random source, kept in NSUserDefaults
 *  with the accounts, the same after a relaunch and after every account
 *  went. */
class IosInstallationIdTest {
    private val suite = "cloud.nalet.chino.mobile.ios-installation-test-" + Random.nextLong().toULong().toString(16)

    @AfterTest
    fun wipe() {
        NSUserDefaults(suiteName = suite).removeObjectForKey("blob_v1")
    }

    @Test
    fun change3_C20_theInstallationIdStaysThroughARelaunchAndASignOut() = runTest {
        val store = PlatformAccountStoreFactory(suite).create()
        val id = store.installationId()
        assertTrue(Regex("^[0-9a-f]{32}$").matches(id), id)

        store.addOrUpdate(Account("viewer-1", "Test Viewer", "", "a", null, 0, 0), setActive = true)
        store.remove("viewer-1")
        // A relaunch: a fresh store over the same suite.
        assertEquals(id, PlatformAccountStoreFactory(suite).create().installationId())
    }

    @Test
    fun change3_C20_theSecureSourceGivesBytesThatDiffer() {
        val a = secureRandomBytes(16)
        val b = secureRandomBytes(16)
        assertEquals(16, a.size)
        assertNotEquals(a.toList(), b.toList())
    }
}

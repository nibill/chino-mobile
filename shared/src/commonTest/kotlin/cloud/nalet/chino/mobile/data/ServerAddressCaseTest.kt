package cloud.nalet.chino.mobile.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** A host is the same whatever its case: the app keeps it in lowercase, so
 *  that one server is one address and one recent. */
class ServerAddressCaseTest {
    @Test
    fun theHostIsKeptInLowercaseAndNothingElseIs() {
        assertEquals("https://media.example.org", ServerBootstrap.normalize("  MEDIA.Example.Org  "))
        assertEquals("https://media.example.org:8443/Chino", ServerBootstrap.normalize("HTTPS://Media.Example.org:8443/Chino/"))
        assertEquals("https://Anna@media.example.org/Path?Q=1", ServerBootstrap.normalize("https://Anna@MEDIA.example.org/Path?Q=1"))
        assertEquals(listOf("https://media.example.org", "http://media.example.org"), ServerBootstrap.candidates("Media.Example.ORG"))
    }

    @Test
    fun oneServerIsOneRecentWhateverTheCaseItWasTypedIn() = runTest {
        val store = MemoryStore()
        store.addRecent(ServerBootstrap.normalize("media.example.org"))
        store.addRecent(ServerBootstrap.normalize("other.example.org"))
        store.addRecent(ServerBootstrap.normalize("MEDIA.Example.Org"))
        assertEquals(listOf("https://media.example.org", "https://other.example.org"), store.recents())
    }

    @Test
    fun aRecentKeptInAnotherCaseBeforeGoesWhenTheServerIsConnectedAgain() = runTest {
        val store = MemoryStore(ServerConfigBlob(recents = listOf("https://MEDIA.Example.Org")))
        store.addRecent(ServerBootstrap.normalize("media.example.org"))
        assertEquals(listOf("https://media.example.org"), store.recents())
    }

    private class MemoryStore(initial: ServerConfigBlob = ServerConfigBlob()) : BaseServerConfigStore() {
        private val state = MutableStateFlow(initial)
        override fun readBlobBlocking(): ServerConfigBlob = state.value
        override suspend fun writeBlob(blob: ServerConfigBlob) {
            state.value = blob
        }
        override val blobFlow = state
    }
}

package cloud.nalet.chino.mobile.data.auth

import android.app.Application
import cloud.nalet.chino.mobile.AppConfig
import cloud.nalet.chino.mobile.data.AppContainer
import cloud.nalet.chino.mobile.data.PlatformServerConfigStoreFactory
import cloud.nalet.chino.mobile.data.PlatformSettingsStoreFactory
import cloud.nalet.chino.mobile.data.ServerConfig
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * Whether an account has a code and a rating cap, asked of the server as
 * that account and kept with it (change 3.C20's groundwork; people.md, In
 * the apps): asked with the account's own token, whoever is signed in;
 * kept for when the server can't be reached; what was kept stands where no
 * answer comes. The server is a MockWebServer answering as chino-api's
 * me.go does; the accounts are invented.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LockAndCapLearnedTest {
    private val app = RuntimeEnvironment.getApplication() as Application

    /** What /api/v1/me answers, by the bearer it is asked with. */
    @Volatile private var me: (bearer: String?) -> MockResponse = { MockResponse().setResponseCode(404) }

    private val asked = CopyOnWriteArrayList<String?>()

    private val web = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/v1/me" -> request.getHeader("Authorization").also { asked += it }.let(me)
                else -> MockResponse().setResponseCode(404)
            }
        }
        start()
    }

    /** Every app the test made: closed after it, so that none of their work
     *  runs on into the next test. */
    private val made = mutableListOf<AppContainer>()

    @After
    fun tearDown() {
        made.forEach { it.close() }
        web.shutdown()
    }

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    private fun account(id: String) = Account(
        id = id, displayName = id, email = "", accessToken = "tok-$id", refreshToken = null,
        expiresAtEpochMillis = Long.MAX_VALUE, lastUsedAt = 0,
    )

    /** Mia signed in, Alex beside her. */
    private fun phone(): AppContainer {
        runBlocking {
            PlatformServerConfigStoreFactory(app).create().save(
                ServerConfig(baseUrl = web.url("/api/").toString(), issuer = web.url("/auth").toString(), clientId = "chino"),
            )
        }
        val c = AppContainer(
            buildConfig = AppConfig(flavor = AppConfig.Flavor.PROD, apiBaseUrl = "", oidcIssuer = "", oidcClientId = "chino", displayName = "Chino"),
            accountStoreFactory = PlatformAccountStoreFactory(app),
            tokenStoreFactory = PlatformTokenStoreFactory(app),
            settingsStoreFactory = PlatformSettingsStoreFactory(app),
            serverConfigStoreFactory = PlatformServerConfigStoreFactory(app),
            deviceStaticContext = emptyMap(),
        ).also { made += it }
        runBlocking {
            c.accountStore.snapshotBlocking().accounts.forEach { c.accountStore.remove(it.id) }
            c.accountStore.addOrUpdate(account("alex"))
            c.accountStore.addOrUpdate(account("mia"), setActive = true)
        }
        return c
    }

    private fun AppContainer.kept(id: String) = accountStore.snapshotBlocking().accounts.single { it.id == id }

    @Test
    fun change3_C20_askedAsTheAccountItselfAndKeptWithIt() {
        val c = phone()
        me = { bearer ->
            if (bearer == "Bearer tok-alex") {
                json("""{"sub":"alex","name":"Alex","rights":{"libraries":null,"maxRating":null,"downloads":true,"maxHeight":null,"maxStreams":null},"lock":{"set":true}}""")
            } else {
                json("""{"sub":"mia","name":"Mia","rights":{"libraries":["kids"],"maxRating":12,"downloads":false,"maxHeight":null,"maxStreams":null},"lock":{"set":false}}""")
            }
        }

        assertEquals(Learned.Answer(LockAndCap(lockSet = true, capped = false)), runBlocking { c.learnLockAndCap("alex") })
        assertEquals(Learned.Answer(LockAndCap(lockSet = false, capped = true)), runBlocking { c.learnLockAndCap("mia") })

        // Each with its own token: Mia's, signed in, never stood in for Alex's.
        assertEquals(listOf("Bearer tok-alex", "Bearer tok-mia"), asked.toList())
        assertEquals(true, c.kept("alex").lockSet)
        assertEquals(false, c.kept("alex").capped)
        assertEquals(false, c.kept("mia").lockSet)
        assertEquals(true, c.kept("mia").capped)
        // Asking opens nobody.
        assertEquals("mia", c.accountStore.snapshotBlocking().activeAccount?.id)
    }

    @Test
    fun change3_C20_noAnswerKeepsWhatTheServerSaidLast() {
        val c = phone()
        me = { json("""{"sub":"alex","rights":{"maxRating":null},"lock":{"set":true}}""") }
        runBlocking { c.learnLockAndCap("alex") }

        me = { MockResponse().setResponseCode(502) }
        assertIs<Learned.NoAnswer>(runBlocking { c.learnLockAndCap("alex") })
        web.shutdown()
        assertIs<Learned.NoAnswer>(runBlocking { c.learnLockAndCap("alex") })

        assertEquals(true, c.kept("alex").lockSet)
    }

    @Test
    fun change3_C20_aRefusedSignInIsSaidAsSuch() {
        val c = phone()
        me = { MockResponse().setResponseCode(401).setBody("invalid token: expired\n") }
        assertIs<Learned.SignInRefused>(runBlocking { c.learnLockAndCap("alex") })
        assertNull(c.kept("alex").lockSet)
    }

    @Test
    fun change3_C20_aServerOlderThanTheLockHasNoCodesAndSaysNothingOfCaps() {
        val c = phone()
        me = { json("""{"sub":"alex"}""") }
        // It keeps no codes at all (16.C21: the account page shows no group).
        assertEquals(Learned.Answer(LockAndCap(lockSet = false, capped = null, keepsCodes = false)), runBlocking { c.learnLockAndCap("alex") })
        assertEquals(false, c.kept("alex").lockSet)
        assertNull(c.kept("alex").capped)
    }

    @Test
    fun change3_C20_anAnswerForAnotherAccountIsNoAnswerForThisOne() {
        val c = phone()
        me = { json("""{"sub":"mia","lock":{"set":false}}""") }
        assertIs<Learned.NoAnswer>(runBlocking { c.learnLockAndCap("alex") })
        assertNull(c.kept("alex").lockSet)
    }
}

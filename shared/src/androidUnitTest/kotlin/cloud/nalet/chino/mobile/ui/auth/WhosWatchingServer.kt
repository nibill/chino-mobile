package cloud.nalet.chino.mobile.ui.auth

import android.app.Application
import cloud.nalet.chino.mobile.AppConfig
import cloud.nalet.chino.mobile.data.AppContainer
import cloud.nalet.chino.mobile.data.PlatformServerConfigStoreFactory
import cloud.nalet.chino.mobile.data.PlatformSettingsStoreFactory
import cloud.nalet.chino.mobile.data.ServerConfig
import cloud.nalet.chino.mobile.data.auth.Account
import cloud.nalet.chino.mobile.data.auth.PlatformAccountStoreFactory
import cloud.nalet.chino.mobile.data.auth.PlatformTokenStoreFactory
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.util.concurrent.CopyOnWriteArrayList

/**
 * chino-api for the tests of who's watching and the account lock: a
 * MockWebServer that answers `/api/config`, `GET /api/v1/me` for each
 * account by its bearer (`tok-<id>`), and the lock's routes as the test
 * says ([check], [change]); everything else 404. Every lock request is kept
 * in [lockRequests], its body with it. The accounts are invented.
 */
class WhosWatchingServer {
    /** Whether each account has a code, by its id. */
    @Volatile var codes: Map<String, Boolean> = emptyMap()

    /** The accounts with a rating cap. */
    @Volatile var capped: Set<String> = emptySet()

    /** What `GET /api/v1/me` answers for an account, where the test says
     *  otherwise than [codes] and [capped] would. */
    @Volatile var me: ((id: String) -> MockResponse?)? = null

    /** What `POST /api/v1/me/lock/check` answers, by the account's id and
     *  the code sent. */
    @Volatile var check: (id: String, code: String) -> MockResponse = { _, _ -> MockResponse().setResponseCode(204) }

    /** What `PUT /api/v1/me/lock` answers, by the account's id and the body. */
    @Volatile var change: (id: String, body: String) -> MockResponse = { _, _ -> MockResponse().setResponseCode(204) }

    /** The lock's requests: the account's id by its bearer, the path, the
     *  body. */
    val lockRequests = CopyOnWriteArrayList<Triple<String?, String, String>>()

    /** The accounts `GET /api/v1/me` was asked as. */
    val meAsked = CopyOnWriteArrayList<String?>()

    val web = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val id = request.getHeader("Authorization")?.removePrefix("Bearer tok-")
                return when {
                    path == "/api/config" -> json("""{"product":"chino","features":{}}""")
                    path == "/api/v1/me" -> {
                        meAsked += id
                        if (id == null) return MockResponse().setResponseCode(401)
                        me?.invoke(id) ?: json(
                            """{"sub":"$id","name":"$id","rights":{"libraries":null,"maxRating":${if (id in capped) "12" else "null"},""" +
                                """"downloads":true,"maxHeight":null,"maxStreams":null},"lock":{"set":${codes[id] == true}}}""",
                        )
                    }
                    path == "/api/v1/me/lock/check" && request.method == "POST" -> {
                        val body = request.body.readUtf8()
                        lockRequests += Triple(id, path, body)
                        check(id.orEmpty(), Regex(""""code"\s*:\s*"(\d*)"""").find(body)?.groupValues?.get(1).orEmpty())
                    }
                    path == "/api/v1/me/lock" && request.method == "PUT" -> {
                        val body = request.body.readUtf8()
                        lockRequests += Triple(id, path, body)
                        change(id.orEmpty(), body)
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        start()
    }

    fun shutdown() = web.shutdown()

    /** A phone connected to this server with [ids] on it, the most recent
     *  first, [open] the active one where given. */
    fun phone(app: Application, vararg ids: String, open: String? = ids.firstOrNull()): AppContainer {
        runBlocking {
            PlatformServerConfigStoreFactory(app).create().save(
                ServerConfig(baseUrl = web.url("/api/").toString(), issuer = web.url("/auth").toString(), clientId = "chino"),
            )
        }
        val c = again(app)
        runBlocking {
            c.accountStore.snapshotBlocking().accounts.forEach { c.accountStore.remove(it.id) }
            ids.forEachIndexed { i, id -> c.accountStore.addOrUpdate(account(id, lastUsedAt = (ids.size - i).toLong())) }
            open?.let { c.accountStore.setActive(it) }
        }
        return c
    }

    /** The phone as a new process finds it: its storage as it was left. */
    fun again(app: Application): AppContainer =
        AppContainer(
            buildConfig = AppConfig(flavor = AppConfig.Flavor.PROD, apiBaseUrl = "", oidcIssuer = "", oidcClientId = "chino", displayName = "Chino"),
            accountStoreFactory = PlatformAccountStoreFactory(app),
            tokenStoreFactory = PlatformTokenStoreFactory(app),
            settingsStoreFactory = PlatformSettingsStoreFactory(app),
            serverConfigStoreFactory = PlatformServerConfigStoreFactory(app),
            deviceStaticContext = emptyMap(),
        )

    companion object {
        fun json(body: String, status: Int = 200): MockResponse =
            MockResponse().setResponseCode(status).setHeader("Content-Type", "application/json").setBody(body)

        fun account(id: String, lastUsedAt: Long = 0) = Account(
            id = id, displayName = id.replaceFirstChar { it.uppercase() }, email = "", accessToken = "tok-$id",
            refreshToken = null, expiresAtEpochMillis = Long.MAX_VALUE, lastUsedAt = lastUsedAt,
        )
    }
}

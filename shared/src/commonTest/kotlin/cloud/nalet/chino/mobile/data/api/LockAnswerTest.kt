package cloud.nalet.chino.mobile.data.api

import io.ktor.client.engine.mock.respond
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.contentType
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull

/**
 * The account lock's two routes as the app sends them and reads their
 * answers (change 3.C20's groundwork for 3.C16 and 16.C21; people.md, What
 * chino-api keeps and checks): the code and the device in the body, with
 * the bearer of the account it is for and never the one signed in, in the
 * header and never in the address; each answer of chino-api's lock.go read
 * by its status and its code. The answers are chino-api's as it writes
 * them.
 */
class LockAnswerTest {
    private val device = "0123456789abcdef0123456789abcdef"

    /** A server that answers [status] with [body] (JSON, or plain where
     *  [plain]) and [headers]; the requests it had in [FakeServer.requests]. */
    private fun answering(status: HttpStatusCode, body: String = "", plain: Boolean = false, vararg headers: Pair<String, String>) =
        FakeServer(accessToken = { "signed-in-token" }, renewedToken = { "renewed-signed-in-token" }) {
            respond(
                content = body,
                status = status,
                headers = headersOf(
                    *(listOf(HttpHeaders.ContentType to listOf(if (plain) ContentType.Text.Plain.toString() else ContentType.Application.Json.toString())) +
                        headers.map { it.first to listOf(it.second) }).toTypedArray(),
                ),
            )
        }

    private suspend fun FakeServer.check(): LockAnswer = api.checkLock("chosen-token", "1234", device)

    private fun FakeServer.sentBody(): JsonObject {
        val content = requests.single().body as OutgoingContent.ByteArrayContent
        return ChinoJson.parseToJsonElement(content.bytes().decodeToString()).jsonObject
    }

    @Test
    fun change3_C20_theCheckGoesWithTheChosenAccountsBearerInTheHeaderAndTheCodeInTheBody() = runTest {
        val server = answering(HttpStatusCode.NoContent)

        assertEquals(LockAnswer.Done, server.check())

        val sent = server.requests.single()
        assertEquals("POST", sent.method.value)
        assertEquals("/api/v1/me/lock/check", sent.url.encodedPath)
        // The account being chosen, not the one signed in.
        assertEquals("Bearer chosen-token", sent.headers[HttpHeaders.Authorization])
        // Nothing of it in the address.
        assertEquals("", sent.url.encodedQuery)
        assertEquals(JsonObject(mapOf("code" to JsonPrimitive("1234"), "device" to JsonPrimitive(device))), server.sentBody())
    }

    @Test
    fun change3_C20_eachAnswerOfTheCheckByItsStatusAndCode() = runTest {
        assertEquals(
            LockAnswer.Wrong(3),
            answering(HttpStatusCode.Forbidden, """{"error":"wrong_code","values":{"triesLeft":3},"detail":"that is not the account's code"}""").check(),
        )
        assertEquals(
            LockAnswer.Locked(842),
            answering(
                HttpStatusCode.TooManyRequests,
                """{"error":"locked","values":{"retryAfterSeconds":842},"detail":"too many wrong codes: no try is taken until the time is up"}""",
                false,
                HttpHeaders.RetryAfter to "842",
            ).check(),
        )
        assertEquals(
            LockAnswer.NoCode,
            answering(HttpStatusCode.Conflict, """{"error":"no_code","detail":"the account has no code: it is chosen without one"}""").check(),
        )
        assertEquals(
            LockAnswer.CodeForm,
            answering(HttpStatusCode.BadRequest, """{"error":"code_form","detail":"a code is 4 to 8 digits"}""").check(),
        )
        assertEquals(
            LockAnswer.Busy,
            answering(HttpStatusCode.ServiceUnavailable, "account lock busy\n", true, HttpHeaders.RetryAfter to "1").check(),
        )
        assertEquals(
            LockAnswer.KeepsNoCodes,
            answering(HttpStatusCode.ServiceUnavailable, "no database: this server keeps no account codes\n", true).check(),
        )
        assertEquals(LockAnswer.KeepsNoCodes, answering(HttpStatusCode.NotFound, "404 page not found\n", true).check())
        assertEquals(LockAnswer.NoAnswer, answering(HttpStatusCode.BadGateway, "<html>bad gateway</html>", true).check())
        assertEquals(LockAnswer.NoAnswer, answering(HttpStatusCode.ServiceUnavailable, "", true).check())
    }

    @Test
    fun change3_C20_aRefusedSignInIsNotRenewedWithTheSignedInAccountsToken() = runTest {
        val server = answering(HttpStatusCode.Unauthorized, "invalid token: expired\n", true)

        assertEquals(LockAnswer.SignInRefused, server.check())

        // One request, with the chosen account's bearer: the signed-in
        // account's token never stands in for it.
        assertEquals(listOf("Bearer chosen-token"), server.requests.map { it.headers[HttpHeaders.Authorization] })
    }

    @Test
    fun change3_C20_noAnswerIsNoAnswer() = runTest {
        val server = FakeServer { throw IOException("connection refused") }
        assertEquals(LockAnswer.NoAnswer, server.check())
    }

    @Test
    fun change3_C20_settingAChangingAndRemovingSendCodeAlwaysAndCurrentWhereGiven() = runTest {
        val set = answering(HttpStatusCode.NoContent)
        assertEquals(LockAnswer.Done, set.api.changeLock("own-token", code = "482913", current = null, device = device))
        assertEquals("PUT", set.requests.single().method.value)
        assertEquals("/api/v1/me/lock", set.requests.single().url.encodedPath)
        assertEquals("Bearer own-token", set.requests.single().headers[HttpHeaders.Authorization])
        assertEquals(JsonObject(mapOf("code" to JsonPrimitive("482913"), "device" to JsonPrimitive(device))), set.sentBody())

        val change = answering(HttpStatusCode.NoContent)
        change.api.changeLock("own-token", code = "482913", current = "1234", device = device)
        assertEquals(
            JsonObject(mapOf("code" to JsonPrimitive("482913"), "current" to JsonPrimitive("1234"), "device" to JsonPrimitive(device))),
            change.sentBody(),
        )

        // Removing names code as null: a body without it changes nothing.
        val remove = answering(HttpStatusCode.NoContent)
        remove.api.changeLock("own-token", code = null, current = "1234", device = device)
        assertEquals(JsonObject(mapOf("code" to JsonNull, "current" to JsonPrimitive("1234"), "device" to JsonPrimitive(device))), remove.sentBody())

        assertEquals(
            LockAnswer.CurrentNeeded,
            answering(HttpStatusCode.Forbidden, """{"error":"current_needed","detail":"the account has a code: changing it takes the current one, or a sign-in at most 5 minutes old"}""")
                .api.changeLock("own-token", code = "482913", current = null, device = device),
        )
    }

    @Test
    fun change3_C20_aRefusalCarriesItsValuesAndNothingOfTheCode() = runTest {
        // What a failure carries - its message goes into bug reports - holds
        // no code: chino-api writes none, and the app adds none.
        val server = answering(HttpStatusCode.Forbidden, """{"error":"wrong_code","values":{"triesLeft":4},"detail":"that is not the account's code"}""")
        val failure = assertFailsWith<ApiStatusException> {
            server.http.post("v1/me/lock/check") {
                contentType(ContentType.Application.Json)
                setBody(mapOf("code" to "1234", "device" to device))
            }
        }
        assertEquals(LockAnswer.Wrong(4), failure.lockAnswer())
        assertFalse("1234" in (failure.message ?: ""))
        assertEquals(mapOf("triesLeft" to "4"), failure.values)
        assertNull(failure.retryAfter)
    }
}

package com.ismartcoding.plain.tests

import androidx.compose.runtime.snapshotFlow
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ismartcoding.plain.HttpServerManager
import com.ismartcoding.plain.Prefs
import com.ismartcoding.plain.MainActivity
import com.ismartcoding.plain.features.sessions.RustSessionStore
import com.ismartcoding.plain.features.sessions.RustWebLogin
import com.ismartcoding.plain.helpers.Base64Lenient
import com.ismartcoding.plain.lib.JsonHelper
import com.ismartcoding.plain.lib.withIO
import com.ismartcoding.plain.rust.native.RustNativeBindings
import com.ismartcoding.plain.rust.native.nativeCall
import com.ismartcoding.plain.network.*
import com.ismartcoding.plain.rust.RustRuntime
import com.ismartcoding.plain.ui.app.MainViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SessionLoginRustHttpTest {
    @Test
    fun encryptedLoginConfirmationSessionUiAndRevocationUseRust() = runBlocking {
        val oldDesktop = Prefs.remoteAccess.value
        val oldTwoFactor = Prefs.loginRequireApproval.value
        val id = UUID.randomUUID().toString().let { "706c6169${it.substring(8, 14)}8${it.substring(15)}" }
        var pendingId = ""
        val http = createTestHttpClient(TestHttpClientSpec.HttpHost)
        var browser: PasswordLoginFixture? = null
        val activity = ActivityScenario.launch(MainActivity::class.java)
        try {
            Prefs.remoteAccess.value = true
            Prefs.setLoginRequireApproval(true)
            withIO { RustRuntime.start() }
            HttpServerManager.startOnAppOpen()
            val port = Prefs.httpPort.value
            val fixturePassword = requireNotNull(InstrumentationRegistry.getArguments().getString("loginPassword")) { "Supply the owned fixture loginPassword argument" }
            val bootstrap = http.post("http://127.0.0.1:$port/init", ByteArray(0), headers = mapOf("c-id" to id)).use {
                assertEquals(200, it.status.value)
                JsonHelper.jsonDecode<LoginBootstrap>(it.bodyAsText())
            }
            assertTrue(bootstrap.passwordRequired)
            assertFalse(bootstrap.authenticated)
            val notification = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeout(60_000) {
                    snapshotFlow { MainViewModel.pendingLoginRequest.value }.first { it?.clientId == id }!!
                }
            }
            val loginBrowser = PasswordLoginFixture("http://127.0.0.1:$port/")
            browser = loginBrowser
            loginBrowser.start(id, fixturePassword)
            val token = run {
                val facts = notification.await()
                pendingId = facts.requestId
                val pendingRequest = facts.request
                assertEquals("", pendingRequest.password)
                assertTrue(pendingRequest.appName.isNotEmpty())
                assertTrue(RustSessionStore.list().none { it.clientId == id })
                RustWebLogin.complete(pendingId)
                val token = loginBrowser.sessionToken()
                loginBrowser.close() // API session survives the authentication/browser socket closing.
                val session = RustSessionStore.list().single { it.clientId == id }
                assertTrue(session.appName.isNotEmpty())
                assertFalse(session.isApiToken)
                assertTrue(RustSessionStore.rename(id, "Renamed fixture"))
                assertEquals("Renamed fixture", RustSessionStore.list().single { it.clientId == id }.name)
                assertTrue(runCatching { RustWebLogin.complete(pendingId) }.isFailure)
                token
            }
            suspend fun authenticated(): Boolean {
                val proof = nativeCall<String> { RustNativeBindings.encryptHttpRequest(token, "/init", "") }
                return http.post("http://127.0.0.1:$port/init", Base64Lenient.decode(proof), headers = mapOf("c-id" to id)).use {
                    assertEquals(200, it.status.value)
                    JsonHelper.jsonDecode<LoginBootstrap>(it.bodyAsText()).authenticated
                }
            }
            assertTrue(authenticated())
            RustSessionStore.delete(id)
            assertFalse(authenticated())
            assertTrue(RustSessionStore.list().none { it.clientId == id })
        } finally {
            browser?.close()
            http.close()
            if (pendingId.isNotEmpty()) RustWebLogin.cancel(pendingId)
            RustSessionStore.delete(id)
            Prefs.setLoginRequireApproval(oldTwoFactor)
            Prefs.remoteAccess.value = oldDesktop
            activity.close()
        }
    }
}

@Serializable
private data class LoginBootstrap(
    val signaturePublicKey: String,
    val passwordRequired: Boolean,
    val authenticated: Boolean,
)

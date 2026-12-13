package id.smartagro.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URI
import java.time.Instant
import java.util.concurrent.ConcurrentLinkedQueue
import javax.crypto.KeyGenerator

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],shadows=[WindowsAtomicFileShadow::class])
class AccountWorkflowsTest {
    private data class Reply(val path: String,val method: String,val status: Int,val json: JSONObject,val check: (JSONObject,String?)->Unit)
    private val replies=ConcurrentLinkedQueue<Reply>()
    private val failures=ConcurrentLinkedQueue<Throwable>()
    private lateinit var server: HttpServer
    private lateinit var api: AgroApi
    private lateinit var store: SessionStore
    private lateinit var account: AccountWorkflows
    private val factor="00000000-0000-4000-8000-000000000002"
    private val challenge="00000000-0000-4000-8000-000000000003"
    private fun user(mfa: Boolean=false)=JSONObject().put("email","grower@example.test").put("factors",JSONArray().apply {
        if(mfa) put(JSONObject().put("id",factor).put("factor_type","totp").put("status","verified"))
    })
    private fun token(access: String="account-access",mfa: Boolean=false)=JSONObject().put("access_token",access).put("refresh_token","account-refresh")
        .put("expires_at",Instant.now().epochSecond+3600).put("user",user(mfa))
    private fun reply(path: String,json: JSONObject=JSONObject(),method: String="POST",status: Int=200,check: (JSONObject,String?)->Unit={_,_->}) {
        replies.add(Reply(path,method,status,json,check))
    }
    @Before fun start() {
        val config=BackendConfig("https://account-contract.invalid","sb_publishable_contract_test")
        server=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        server.createContext("/") { exchange ->
            try {
                val expected=requireNotNull(replies.poll()) { "Unexpected request ${exchange.requestURI}" }
                assertEquals(expected.path,exchange.requestURI.toString());assertEquals(expected.method,exchange.requestMethod)
                val text=exchange.requestBody.bufferedReader().use { it.readText() }
                expected.check(if(text.isEmpty()) JSONObject() else JSONObject(text),exchange.requestHeaders.getFirst("Authorization"))
                val bytes=expected.json.toString().toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type","application/json")
                exchange.sendResponseHeaders(expected.status,if(expected.status==204) -1 else bytes.size.toLong())
                if(expected.status!=204) exchange.responseBody.write(bytes)
            } catch(error: Throwable) { failures.add(error);runCatching { exchange.sendResponseHeaders(500,-1) } }
            finally { exchange.close() }
        }
        server.start()
        val context=ApplicationProvider.getApplicationContext<Context>()
        val key=KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        store=SessionStore(context,config.url+java.util.UUID.randomUUID()) { key }
        api=AgroApi(config,store) { uri->URI("http://127.0.0.1:${server.address.port}${uri.rawPath}${uri.rawQuery?.let { "?$it" }.orEmpty()}").toURL().openConnection() as HttpURLConnection }
        account=AccountWorkflows(api)
    }
    @After fun stop() { server.stop(0);store.clear();failures.poll()?.let { throw AssertionError("HTTP contract failed",it) };assertTrue("Pending requests ${replies.map { it.path }}",replies.isEmpty()) }
    private suspend fun login(mfa: Boolean=false) {
        reply("/auth/v1/token?grant_type=password",token(mfa=mfa));reply("/auth/v1/user",user(mfa),"GET")
        assertEquals(!mfa,api.login("grower@example.test","existing-password"))
    }
    @Test fun signupResendAndEmailCodeKeepMfaPendingOutOfStorage() = runBlocking {
        reply("/auth/v1/signup",JSONObject().put("id",factor).put("identities",JSONArray().put(JSONObject()))) { body,auth->
            assertNull(auth);assertEquals("grower@example.test",body.getString("email"));assertFalse(body.has("code_challenge"))
            assertEquals("Petani",body.getJSONObject("data").getString("display_name"))
        }
        assertEquals(SignupResult.ConfirmEmail,account.signup(" grower@example.test ","a-long-password","Petani"))
        reply("/auth/v1/resend") { body,_->assertEquals("signup",body.getString("type")) };account.resendSignupCode("grower@example.test")
        reply("/auth/v1/verify",token(mfa=true)) { body,_->assertEquals("signup",body.getString("type"));assertEquals("123456",body.getString("token")) }
        reply("/auth/v1/user",user(true),"GET")
        assertFalse(account.verifySignupCode("grower@example.test","123456"));assertNull(api.session);assertNull(store.read());assertNotNull(api.pendingSession)
    }
    private fun verifyRecovery(json: JSONObject=token("recovery-only"))=reply("/auth/v1/verify",json) { body,auth->
        assertNull(auth);assertEquals("recovery",body.getString("type"));assertEquals("grower@example.test",body.getString("email"));assertEquals("123456",body.getString("token"))
    }
    @Test fun resetCodeNeverPublishesRecoverySessionAndRetriesPasswordWrite() = runBlocking {
        // PKCE only keeps the email's web link free of tokens; the app itself verifies the 6-digit code.
        reply("/auth/v1/recover") { body,_->assertEquals("s256",body.getString("code_challenge_method"));assertEquals("grower@example.test",body.getString("email")) }
        account.requestPasswordReset(" grower@example.test ")
        assertTrue(account.resetting);assertFalse(account.recovered)
        verifyRecovery()
        account.beginPasswordReset("123456");assertTrue(account.recovered);assertNull(api.session);assertNull(store.read())
        reply("/auth/v1/user",method="PUT",status=503) { _,auth->assertEquals("Bearer recovery-only",auth) }
        try { account.setRecoveredPassword("new-password-123");fail("Expected outage") } catch (_: ApiFailure) { }
        assertTrue(account.resetting);assertNull(store.read())
        reply("/auth/v1/user",user(),"PUT") { body,auth->assertEquals("new-password-123",body.getString("password"));assertEquals("Bearer recovery-only",auth) }
        reply("/auth/v1/logout?scope=local",status=204)
        assertEquals(PasswordResetResult.PasswordChanged,account.setRecoveredPassword("new-password-123"));assertFalse(account.resetting);assertNull(api.session);assertNull(store.read())
    }
    @Test fun passwordChangedRemainsSuccessfulWhenRecoveryLogoutIsUnconfirmed() = runBlocking {
        reply("/auth/v1/recover")
        account.requestPasswordReset("grower@example.test")
        verifyRecovery()
        account.beginPasswordReset("123456")
        reply("/auth/v1/user",user(),"PUT") { body,auth->
            assertEquals("new-password-123",body.getString("password"));assertEquals("Bearer recovery-only",auth)
        }
        reply("/auth/v1/logout?scope=local",status=503)
        assertEquals(PasswordResetResult.PasswordChangedLogoutUnconfirmed,account.setRecoveredPassword("new-password-123"))
        assertFalse(account.resetting);assertNull(api.session);assertNull(store.read())
        try { account.setRecoveredPassword("new-password-123");fail("Recovery must be cleared") } catch (_: ApiFailure) { }
        try { account.beginPasswordReset("123456");fail("Reset must be cleared") } catch (_: ApiFailure) { }
    }
    @Test fun enrollmentAndVerificationRejectCrossAccountResponse() = runBlocking {
        login()
        reply("/auth/v1/user",user(),"GET")
        reply("/auth/v1/factors",JSONObject().put("id",factor).put("totp",JSONObject().put("secret","ABCDEFGHIJKLMNOP").put("uri","otpauth://totp/SmartAgro?secret=ABCDEFGHIJKLMNOP")))
        val enrollment=account.enrollMfa();assertEquals(factor,enrollment.id)
        val unverified=user().put("factors",JSONArray().put(JSONObject().put("id",factor).put("factor_type","totp").put("status","unverified")))
        reply("/auth/v1/user",unverified,"GET")
        reply("/auth/v1/factors/$factor/challenge",JSONObject().put("id",challenge))
        reply("/auth/v1/factors/$factor/verify",token("wrong-account").put("user",user().put("email","other@example.test")))
        try { account.confirmMfa(factor,"123456");fail("Must reject wrong account") } catch (_: IllegalArgumentException) { }
        assertEquals("account-access",store.read()!!.accessToken)
    }
    @Test fun recoveryChecksFactorsAgainBeforeStoringRefreshedLogin() = runBlocking {
        login(true);assertNull(store.read())
        reply("/functions/v1/mfa-recovery",JSONObject().put("ok",true).put("removed",1)) { body,auth->assertEquals("ABCD-1234-5678",body.getString("code"));assertEquals("Bearer account-access",auth) }
        reply("/auth/v1/token?grant_type=refresh_token",token("recovered",mfa=true));reply("/auth/v1/user",user(true),"GET")
        assertFalse(account.recoverMfa("abcd-1234-5678"));assertNull(store.read());assertNull(api.session)
    }
    @Test fun malformedCodesAreRejectedWithoutNetworkAndUnknownSecurityKindsRemainReadable() = runBlocking {
        try { account.verifySignupCode("grower@example.test","12");fail("Invalid OTP") } catch (_: IllegalArgumentException) { }
        try { account.recoverMfa("1234");fail("Invalid recovery code") } catch (_: IllegalArgumentException) { }
        val json=JSONObject().put("mfa_enabled",false).put("hold_until",JSONObject.NULL).put("events",JSONArray().put(JSONObject().put("kind","future_event").put("detail",JSONObject.NULL).put("created_at","2026-11-16T01:00:00+00:00")))
        assertEquals("future_event",parseAccountSecurity(json).events.single().kind)
        assertNull(store.read())
    }
    @Test fun oneTimeRecoveryCodesRequireMfaAndSecurityStatusUsesOwnerRpc() = runBlocking {
        login(true)
        reply("/auth/v1/factors/$factor/challenge",JSONObject().put("id",challenge))
        reply("/auth/v1/factors/$factor/verify",token("verified"))
        val codes=JSONArray().apply { repeat(10) { put("ABCD-1234-"+it.toString(16).uppercase().padStart(4,'0')) } }
        reply("/rest/v1/rpc/create_my_recovery_codes",JSONObject().put("ok",true).put("codes",codes)) { _,auth->assertEquals("Bearer verified",auth) }
        assertEquals(10,account.createRecoveryCodes("123456").size)
        reply("/rest/v1/rpc/my_recovery_codes_status",JSONObject().put("total",10).put("remaining",9).put("created_at","2026-11-16T01:00:00Z"))
        assertEquals(9,account.recoveryCodeStatus().remaining)
        reply("/rest/v1/rpc/security_workspace",JSONObject().put("mfa_enabled",true).put("hold_until",JSONObject.NULL).put("events",JSONArray()))
        assertTrue(account.security().mfaEnabled)
        reply("/auth/v1/logout?scope=others",status=204) { _,auth->assertEquals("Bearer verified",auth) }
        account.signOutOthers()
    }

    @Test fun resetRejectsExpiredOrDifferentAccountAndNeverStoresEither() = runBlocking {
        reply("/auth/v1/recover")
        account.requestPasswordReset("grower@example.test")
        verifyRecovery(token().put("expires_at",Instant.now().epochSecond-1))
        try { account.beginPasswordReset("123456");fail("Expired recovery") } catch (_: IllegalArgumentException) { }
        assertNull(api.session);assertNull(store.read());assertFalse(account.recovered)
        verifyRecovery(token().put("user",user().put("email","other@example.test")))
        try { account.beginPasswordReset("123456");fail("Wrong recovery account") } catch (_: IllegalArgumentException) { }
        account.cancelPasswordReset();assertFalse(account.resetting);assertNull(store.read())
    }

    @Test fun resetCodeNeedsARequestAndSixDigitsAndSurvivesAnUnconfirmedDelivery() = runBlocking {
        try { account.beginPasswordReset("123456");fail("No reset requested") } catch (_: ApiFailure) { }
        // The email may have gone out even when the response was lost, so its code stays usable.
        reply("/auth/v1/recover",status=503)
        try { account.requestPasswordReset("grower@example.test");fail("Delivery response failed") } catch (_: ApiFailure) { }
        assertTrue(account.resetting)
        try { account.beginPasswordReset("12ab56");fail("Malformed code") } catch (_: IllegalArgumentException) { }
        verifyRecovery()
        account.beginPasswordReset("123456");assertTrue(account.recovered)
        account.cancelPasswordReset();assertFalse(account.resetting);assertNull(store.read())
    }

    @Test fun mfaRecoveryRejectsDifferentAccountRefreshWithoutVerifyingOrSavingIt() = runBlocking {
        login(true)
        reply("/functions/v1/mfa-recovery",JSONObject().put("ok",true).put("removed",1))
        reply("/auth/v1/token?grant_type=refresh_token",token("wrong-account").put("user",user().put("email","other@example.test")))
        try { account.recoverMfa("ABCD-1234-5678");fail("Wrong account recovery") } catch (_: IllegalArgumentException) { }
        assertNull(api.session);assertNull(store.read());assertEquals("grower@example.test",api.pendingSession!!.email)
    }

    @Test fun turnstileCaptchaTokenAttachesOnlyWhenProvidedAndValidatesHtmlInputs() {
        val withToken = JSONObject().put("email", "a@b.test").withCaptcha("cf-tok-123")
        assertEquals("cf-tok-123", withToken.getJSONObject("gotrue_meta_security").getString("captcha_token"))
        val withoutToken = JSONObject().put("email", "a@b.test").withCaptcha("   ")
        assertFalse(withoutToken.has("gotrue_meta_security"))
        val html = turnstileHtml("0x4AAAAAAGlCdhHT5Qn3IL3K", "signup")
        assertTrue(html.contains("sitekey:'0x4AAAAAAGlCdhHT5Qn3IL3K'") && html.contains("action:'signup'"))
        try { turnstileHtml("bad'key", "signup"); fail("Must reject unsafe sitekey") } catch (_: IllegalArgumentException) { }
    }

    /** Cloudflare's WebView requirements (developers.cloudflare.com/turnstile/get-started/mobile-implementation). */
    @Test fun returningToTaneRereadsTheSharedAccountAtMostEveryHalfMinute() {
        assertTrue(returnRefreshDue(signedIn = true, busy = false, elapsedMs = 30_000))
        assertFalse(returnRefreshDue(signedIn = true, busy = false, elapsedMs = 29_999))
        assertFalse(returnRefreshDue(signedIn = false, busy = false, elapsedMs = 60_000))
        assertFalse(returnRefreshDue(signedIn = true, busy = true, elapsedMs = 60_000))
    }

    @Test fun turnstileFollowsTheAppThemeAndLetsTheChallengeNavigate() {
        assertTrue(turnstileHtml("0x4AAAAAAGlCdhHT5Qn3IL3K", "signin", dark = true).contains("theme:'dark'"))
        assertTrue(turnstileHtml("0x4AAAAAAGlCdhHT5Qn3IL3K", "signin", dark = false).contains("theme:'light'"))
        // Invisible unless Cloudflare needs the person (Maliq 12 Des: apps rarely show a captcha); the app learns when.
        val quiet = turnstileHtml("0x4AAAAAAGlCdhHT5Qn3IL3K", "signin")
        assertTrue(quiet.contains("appearance:'interaction-only'"))
        assertTrue(quiet.contains("'before-interactive-callback':function(){ TaneTurnstile.onAsk(true); }"))
        assertTrue(quiet.contains("'after-interactive-callback':function(){ TaneTurnstile.onAsk(false); }"))
        // A failed check reaches the app, which then says so and offers "Coba lagi" instead of a button that never wakes.
        assertTrue(quiet.contains("TaneTurnstile.onFail();"))
        // The challenge's own frames (about:blank, about:srcdoc, Cloudflare) always load; they were blocked before.
        assertEquals(TurnstileNav.Load, turnstileNavigation("about:blank", mainFrame = true))
        assertEquals(TurnstileNav.Load, turnstileNavigation("about:srcdoc", mainFrame = true))
        assertEquals(TurnstileNav.Load, turnstileNavigation("https://challenges.cloudflare.com/cdn-cgi/challenge-platform/x", mainFrame = true))
        assertEquals(TurnstileNav.Load, turnstileNavigation("https://example.com/anything", mainFrame = false))
        // Its Privacy/Terms links leave the app for the browser instead of replacing the widget; other schemes stop.
        assertEquals(TurnstileNav.Browser, turnstileNavigation("https://www.cloudflare.com/privacypolicy/", mainFrame = true))
        assertEquals(TurnstileNav.Block, turnstileNavigation("intent://evil#Intent;end", mainFrame = true))
        assertEquals(TurnstileNav.Block, turnstileNavigation(null, mainFrame = true))
    }

}

package id.smartagro.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.WindowManager
import java.io.File
import java.time.LocalTime
import org.robolectric.annotation.GraphicsMode
import androidx.compose.runtime.MutableState
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The signed-out screens (A4a), driven through what an owner sees; network steps are set as states, not faked servers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-mdpi")
class AuthFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val model get() = ViewModelProvider(compose.activity)[AgroViewModel::class.java]
    private fun state(value: AppState) = compose.runOnIdle {
        val field = AgroViewModel::class.java.getDeclaredField("state\$delegate").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (field.get(model) as MutableState<AppState>).value = value
    }
    private val secureFlag get() = compose.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
    private fun button(text: String) = compose.onNode(hasText(text) and hasClickAction())

    private fun mascot(mood: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, mood)

    @Test fun welcomeShowsBrandAndTwoWaysIn() {
        compose.onNodeWithText("Tane").assertIsDisplayed()
        compose.onNodeWithText("Masuk dengan email").performScrollTo().assertIsDisplayed()
        // With a Google client the second way in is Google; without one it is a new email account.
        val google = compose.onAllNodesWithText("Lanjut dengan Google").fetchSemanticsNodes().isNotEmpty()
        compose.onNodeWithText(if (google) "Lanjut dengan Google" else "Buat akun").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Coba tanpa akun").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Tenang").assertDoesNotExist()
        compose.onNodeWithText("Menjaga sandi").assertDoesNotExist()
        compose.onNodeWithText("Masuk dengan email").performScrollTo().performClick()
        compose.onNodeWithText("Masuk ke Tane").assertIsDisplayed()
        // The mascot rides the sheet; its mood is its state, not a caption.
        compose.onNode(mascot("Tenang")).assertIsDisplayed()
        compose.onNodeWithContentDescription("Kembali ke Awal").performClick()
        compose.onNodeWithText("Tane").assertIsDisplayed()
    }

    @Test fun ritsuWatersTheWelcomeSproutOnRequest() {
        // The garden is decoration; Ritsu's watering is the one thing in it a screen reader can ask for.
        val ritsu = compose.onNode(hasContentDescription("Ritsu") and hasClickAction())
        ritsu.assert(SemanticsMatcher("diberi label menyiram") {
            it.config.getOrElseNullable(SemanticsActions.OnClick) { null }?.label == "Minta Ritsu menyiram tunas"
        })
        ritsu.performClick()
        compose.mainClock.advanceTimeBy(4_000)
        compose.onNodeWithText("Masuk dengan email").performScrollTo().assertIsDisplayed()
    }

    @Test fun aFailedSignInKeepsTheSheetAndWorriesTheMascot() {
        compose.onNodeWithText("Masuk dengan email").performScrollTo().performClick()
        compose.onNodeWithText("Masuk ke Tane").assertIsDisplayed()
        // What a wrong password leaves behind: the same step with an error. The sheet stays up; nothing shakes.
        state(AppState(auth = AuthStep.SignIn, authEmail = "grower@example.test", message = "Email atau kata sandi salah.", messageIsError = true))
        compose.onNodeWithText("Masuk ke Tane").assertIsDisplayed()
        compose.onNodeWithText("Email atau kata sandi salah.").assertIsDisplayed()
        compose.onNode(mascot("Khawatir")).assertIsDisplayed()
        // Welcome under the sheet is out of reach for TalkBack and for taps.
        compose.onAllNodesWithText("Coba tanpa akun").assertCountEquals(1)
    }

    @Test fun signUpGrowsTheFormInPlaceAndChecksThePassword() {
        compose.onNodeWithText("Masuk dengan email").performScrollTo().performClick()
        compose.onNodeWithText("Masuk ke Tane").assertIsDisplayed()
        compose.onNodeWithText("Nama").assertDoesNotExist()
        compose.onNode(hasText("Daftar") and isSelectable()).performClick()
        compose.onNodeWithText("Buat akun Tane").assertIsDisplayed()
        // Nagi speaks from the sheet's edge and his note follows the field being filled.
        compose.onNodeWithText("Halo, aku Nagi. Aku temani mengisi ini, satu per satu.").assertIsDisplayed()
        compose.onNodeWithText("Nama").performClick()
        compose.onNodeWithText("Nama ini aku pakai untuk menyapa. Nama panggilan juga boleh.").assertIsDisplayed()
        compose.onNodeWithText("Nama").performTextInput("Petani")
        compose.onNodeWithText("Email").performTextInput("grower@example.test")
        compose.onNodeWithText("Kata sandi").performTextInput("pendek")
        compose.onNode(mascot("Menjaga sandi")).assertExists()
        compose.onNodeWithText("Aku tutup mata dulu. Pakai minimal 10 karakter, ya.").assertIsDisplayed()
        compose.onNodeWithText("Tambah 4 karakter lagi.").assertIsDisplayed()
        button("Buat akun").assertIsNotEnabled()
        compose.onNodeWithText("Kata sandi").performTextInput("-sekali")
        compose.onNodeWithText("Konfirmasi").performTextInput("pendek-sekalu")
        compose.onNodeWithText("Konfirmasi kata sandi belum sama.").assertIsDisplayed()
        button("Buat akun").assertIsNotEnabled()
        compose.onNodeWithText("Konfirmasi").performTextReplacement("pendek-sekali")
        compose.onNodeWithText("Kata sandi siap.").assertIsDisplayed()
        if (model.config.valid && BuildConfig.TURNSTILE_SITE_KEY.isBlank()) button("Buat akun").assertIsEnabled()
        else if (BuildConfig.TURNSTILE_SITE_KEY.isNotBlank()) button("Buat akun").assertIsNotEnabled()
        // Back to Masuk: the extra fields fold away and the typed email stays.
        compose.onNode(hasText("Masuk") and isSelectable()).performClick()
        compose.onNodeWithText("Nama").assertDoesNotExist()
        compose.onNodeWithText("Konfirmasi").assertDoesNotExist()
        compose.onNodeWithText("Email").assert(hasText("grower@example.test"))
        compose.onNodeWithText("Lupa kata sandi?").assertIsDisplayed()
    }

    @Test fun emailedCodeIsProtectedAndBackReturnsToTheForm() {
        state(AppState(auth = AuthStep.SignupCode, authEmail = "grower@example.test"))
        compose.onNodeWithText("Cek email Anda").assertIsDisplayed()
        compose.onNodeWithText("Aku kirim kode 6 angka ke grower@example.test.").assertIsDisplayed()
        compose.onNode(mascot("Tenang")).assertIsDisplayed()
        compose.onNodeWithContentDescription("Kode verifikasi").performTextInput("123")
        compose.onNode(mascot("Memperhatikan")).assertIsDisplayed()
        compose.onNodeWithContentDescription("Kode verifikasi").assertExists()
        compose.onNode(hasText("Kirim ulang", substring = true)).assertExists()
        assertTrue("an emailed code cannot be captured", secureFlag)
        compose.onNodeWithContentDescription("Kembali ke Daftar").performClick()
        compose.onNodeWithText("Buat akun Tane").assertIsDisplayed()
        compose.onNodeWithText("Email").assert(hasText("grower@example.test"))
        assertFalse(secureFlag)
    }

    @Test fun forgotPasswordCarriesTheEmailIntoTheCodeAndNewPasswordStep() {
        compose.onNodeWithText("Masuk dengan email").performScrollTo().performClick()
        compose.onNodeWithText("Email").performTextInput("grower@example.test")
        compose.onNodeWithText("Lupa kata sandi?").performScrollTo().performClick()
        compose.onNodeWithText("Atur ulang kata sandi").assertIsDisplayed()
        compose.onNodeWithText("Email").assert(hasText("grower@example.test"))
        if (model.config.valid && BuildConfig.TURNSTILE_SITE_KEY.isBlank()) button("Kirim kode").assertIsEnabled()
        else if (BuildConfig.TURNSTILE_SITE_KEY.isNotBlank()) button("Kirim kode").assertIsNotEnabled()
        state(model.state.copy(auth = AuthStep.ResetCode))
        compose.onNodeWithText("Buat kata sandi baru").assertIsDisplayed()
        assertTrue(secureFlag)
        compose.onNodeWithContentDescription("Kode verifikasi").performTextInput("12a3456")
        compose.onNodeWithContentDescription("Kode verifikasi").assert(hasText("123456"))
        compose.onNodeWithText("Sandi baru").performTextInput("sandi-baru-123")
        button("Simpan kata sandi").assertIsNotEnabled()
        compose.onNodeWithText("Konfirmasi").performTextInput("sandi-baru-123")
        button("Simpan kata sandi").assertIsEnabled()
        compose.onNodeWithContentDescription("Kembali ke Email").performClick()
        compose.onNodeWithText("Atur ulang kata sandi").assertIsDisplayed()
        compose.onNodeWithContentDescription("Kembali ke Masuk").performClick()
        compose.onNodeWithText("Masuk ke Tane").assertIsDisplayed()
    }

    @Test fun lostAuthenticatorOffersAOneTimeRecoveryCode() {
        state(AppState(screen = Screen.Mfa))
        compose.onNodeWithText("Verifikasi dua langkah").assertIsDisplayed()
        compose.onNodeWithContentDescription("Kode autentikator").assertExists()
        compose.onNodeWithText("Autentikator hilang? Pakai kode pemulihan").performClick()
        compose.onNodeWithText("Kode").performTextInput("abcd-1234-5678")
        compose.onNodeWithText("Kode").assert(hasText("ABCD-1234-5678"))
        button("Verifikasi").assertIsEnabled()
        compose.onNodeWithText("Pakai kode autentikator").performClick()
        compose.onNodeWithContentDescription("Kode autentikator").assertExists()
    }

    // Robolectric keeps a separate SharedPreferences map on the Activity's Application wrapper; use the one the ViewModel reads.
    private val prefs get() = model.getApplication<android.app.Application>().getSharedPreferences("smart-agro", 0)

    @Test fun aNewAccountMeetsNagiAndRitsuThenLandsOnToday() {
        prefs.edit().putString("intro-for", "grower@example.test").apply()
        state(AppState(screen = Screen.Intro, email = "grower@example.test", displayName = "Petani Cabai", catalogLoaded = true))
        compose.onNodeWithText("Halo, aku Nagi!").assertIsDisplayed()
        compose.onNodeWithContentDescription("Langkah 1 dari 5").assertExists()
        // No tab bar and no "back" on the first step: the introduction is its own page.
        compose.onNodeWithText("Kembali").assertDoesNotExist()
        compose.onNodeWithText("Aktivitas").assertDoesNotExist()
        button("Lanjut").performScrollTo().performClick()
        compose.onNodeWithText("Aku Ritsu.").assertIsDisplayed()
        button("Lanjut").performScrollTo().performClick()
        compose.onNodeWithText("Aku panggil siapa?").assertIsDisplayed()
        // The name comes from the account (Google's or the one typed on Daftar) and cannot be left empty.
        compose.onNodeWithText("Nama").assert(hasText("Petani Cabai"))
        compose.onNodeWithText("Nama").performTextReplacement("  ")
        button("Lanjut").assertIsNotEnabled()
        compose.onNodeWithText("Nama").performTextReplacement("Petani Cabai")
        button("Kembali").performClick()
        compose.onNodeWithText("Aku Ritsu.").assertIsDisplayed()
        button("Lanjut").performScrollTo().performClick()
        button("Lanjut").performScrollTo().performClick()
        compose.onNodeWithText("Kalau tanah mulai kering, aku kabari.").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(4_000)   // Ritsu waters the sprout
        button("Lanjut").performScrollTo().performClick()
        compose.onNodeWithText("Siap, Petani!").assertIsDisplayed()
        compose.onNodeWithText("Lewati").assertDoesNotExist()
        button("Ke Hari ini").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(Screen.Products, model.state.screen) }
        assertNull("finished once, never again", prefs.getString("intro-for", null))
    }

    @Test fun theIntroductionCanBeSkipped() {
        prefs.edit().putString("intro-for", "grower@example.test").apply()
        state(AppState(screen = Screen.Intro, email = "grower@example.test", displayName = "Petani", catalogLoaded = true))
        button("Lewati").performClick()
        compose.runOnIdle { assertEquals(Screen.Products, model.state.screen) }
        assertNull(prefs.getString("intro-for", null))
    }

    @Test fun aSwipeOnTheStageMovesBetweenStepsButNotPastAnEmptyName() {
        prefs.edit().putString("intro-for", "grower@example.test").apply()
        state(AppState(screen = Screen.Intro, email = "grower@example.test", displayName = "", catalogLoaded = true))
        val stage = compose.onNodeWithTag("intro-stage")
        fun at(step: Int) = compose.onNodeWithContentDescription("Langkah $step dari 5").assertExists()
        stage.performTouchInput { swipeLeft() }
        at(2)
        stage.performTouchInput { swipeRight() }
        at(1)
        stage.performTouchInput { swipeLeft() }
        stage.performTouchInput { swipeLeft() }
        at(3)
        // No name yet: the stage only gives a little, then the camera slides back.
        stage.performTouchInput { swipeLeft() }
        at(3)
        compose.onNodeWithText("Nama").performTextReplacement("Petani")
        stage.performTouchInput { swipeLeft() }
        at(4)
    }

    /** Review renders of the steps the emulator cannot reach without sending real email (debug talks to production). */
    private fun shot(name: String) = compose.runOnIdle {
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        val folder = File(requireNotNull(System.getProperty("smartagro.screenshots")), "a4a").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun codePages(tag: String) {
        state(AppState(auth = AuthStep.Welcome))
        shot("$tag-0-awal")
        state(AppState(auth = AuthStep.SignupCode, authEmail = "grower@example.test"))
        compose.onNodeWithContentDescription("Kode verifikasi").performTextInput("1234")
        shot("$tag-1-kode-daftar")
        state(AppState(auth = AuthStep.ResetCode, authEmail = "grower@example.test"))
        compose.onNodeWithContentDescription("Kode verifikasi").performTextInput("123456")
        compose.onNodeWithText("Sandi baru").performTextInput("pendek")
        shot("$tag-2-kode-reset")
        state(AppState(screen = Screen.Mfa, message = "Kode verifikasi tidak berlaku. Gunakan kode terbaru dari autentikator.", messageIsError = true))
        shot("$tag-3-2fa")
        state(AppState(auth = AuthStep.SignIn, authEmail = "grower@example.test", message = "Email ini sudah terdaftar. Silakan masuk."))
        shot("$tag-4-sudah-terdaftar")
        state(AppState(auth = AuthStep.SignUp))
        shot("$tag-5-daftar-nagi")
        state(AppState(screen = Screen.Intro, email = "grower@example.test", displayName = "Petani", catalogLoaded = true))
        compose.mainClock.advanceTimeBy(2_000)
        shot("$tag-6-perkenalan")
        // 12a: the camera halfway to Ritsu, Ritsu reading the pot, the name sign, watering, ready.
        compose.mainClock.autoAdvance = false
        button("Lanjut").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(420)
        shot("$tag-7a-kamera-tengah")
        compose.mainClock.advanceTimeBy(1_700)
        shot("$tag-7b-ritsu-membaca")
        compose.mainClock.autoAdvance = true
        button("Lanjut").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(1_600)
        shot("$tag-8-papan-nama")
        button("Lanjut").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(2_400)
        shot("$tag-9-siram")
        button("Lanjut").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(1_600)
        shot("$tag-10-siap")
        // 12b: a new account has no pots yet, so "Ke Hari ini" flies Nagi into Hari ini's brand mark, which he becomes.
        compose.mainClock.autoAdvance = false
        button("Ke Hari ini").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(380)
        shot("$tag-11a-ke-logo")
        compose.mainClock.advanceTimeBy(1_400)
        shot("$tag-11b-logo")
        // From Welcome into the practice garden: he flies to his perch on the tab bar and the cards come in under him.
        compose.mainClock.autoAdvance = true
        state(AppState(auth = AuthStep.Welcome))
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Coba tanpa akun").performScrollTo().performClick()
        listOf(160L, 300L, 300L, 1_200L).forEachIndexed { i, ms -> compose.mainClock.advanceTimeBy(ms); shot("$tag-12${'a' + i}-ke-tenggeran") }
        compose.mainClock.autoAdvance = true
    }
    // 12b: a start without the system's splash (as here) hands the stand-in leaf over after 1.5 s; it glides onto Nagi's
    // caping on Welcome and becomes him, then Welcome's blocks come in.
    private fun coldStart(tag: String) {
        compose.mainClock.autoAdvance = false
        listOf(1_400L, 300L, 200L, 200L, 300L, 1_000L).forEachIndexed { i, ms -> compose.mainClock.advanceTimeBy(ms); shot("$tag-buka-${'a' + i}") }
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("Coba tanpa akun").performScrollTo().assertIsDisplayed()
    }
    @GraphicsMode(GraphicsMode.Mode.NATIVE) @Test fun coldStartLandsOnNagi() = coldStart("terang")
    @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34], qualifiers = "w390dp-h844dp-night-mdpi")
    @Test fun coldStartLandsOnNagiDark() = coldStart("gelap")

    @GraphicsMode(GraphicsMode.Mode.NATIVE) @Test fun codePagesRenderLight() = codePages("terang")
    @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34], qualifiers = "w390dp-h844dp-night-mdpi")
    @Test fun codePagesRenderDark() = codePages("gelap")

    @Config(sdk = [34], qualifiers = "w320dp-h640dp-mdpi")
    @Test fun signInAndCodeFitA320dpScreenAtDoubleTextSize() {
        compose.runOnIdle {
            val resources = compose.activity.resources
            val configuration = android.content.res.Configuration(resources.configuration).apply { fontScale = 2f }
            @Suppress("DEPRECATION") resources.updateConfiguration(configuration, resources.displayMetrics)
        }
        compose.activityRule.scenario.recreate()
        fun whole(text: String) {
            val node = compose.onNodeWithText(text).assertExists()
            val layouts = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.first()
            assertEquals("all of \"$text\" is laid out", text.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
            val bounds = node.fetchSemanticsNode().boundsInRoot
            assertTrue("\"$text\" inside the screen: $bounds", bounds.left >= 0 && bounds.right <= 320)
        }
        whole("Tane")
        state(AppState(auth = AuthStep.SignIn))
        whole("Masuk ke Tane")
        whole("Satu akun untuk pot, data sensor, dan Sinar Anda.")
        state(AppState(auth = AuthStep.SignupCode, authEmail = "grower@example.test"))
        whole("Cek email Anda")
        val boxes = compose.onNodeWithContentDescription("Kode verifikasi").fetchSemanticsNode().boundsInRoot
        assertTrue("six code boxes fit: $boxes", boxes.left >= 0 && boxes.right <= 320)
    }
}

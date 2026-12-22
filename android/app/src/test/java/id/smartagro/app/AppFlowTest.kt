package id.smartagro.app

import androidx.compose.foundation.verticalScroll

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import org.junit.Assert.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Hari ini greets by the hour; the large title is that greeting. */
private fun hello() = greeting(java.time.LocalTime.now().hour)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private fun screenshot(name: String) {
        val folder = File(requireNotNull(System.getProperty("smartagro.screenshots")))
        folder.mkdirs()
        // Compose's PixelCopy capture waits for a hardware window redraw unavailable in Robolectric.
        // Draw the real Android view tree through its native Canvas instead.
        val bitmap = bitmap()
        File(folder,"$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
    }
    private fun bitmap() = compose.runOnIdle {
        val view = compose.activity.window.decorView
        Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
    }
    @Test fun deviceSetupShowsOneStepInPlainWords() {
        compose.runOnUiThread { compose.activity.setContent { AgroTheme(false) { DeviceSetupSheet {} } } }
        compose.onNodeWithText("Sambungkan alat").assertExists()
        compose.onNodeWithContentDescription("Langkah 1 dari 4").assertExists()
        compose.onNodeWithText("Ukur kering").assertDoesNotExist()
        compose.onAllNodesWithText("ESP32", substring = true).assertCountEquals(0)
    }

    @Test fun moistureReadsAsAPercentage() {
        assertEquals("68%", reading(Sensor.Moisture, 68.0))
        assertEquals("100%", reading(Sensor.Moisture, 100.0))
        assertEquals("—", reading(Sensor.Moisture, null))
    }

    @Test fun sensorCurveBreaksAtInvalidReadingsAndRespectsTheTimeWindow() {
        val first = java.time.Instant.parse("2026-11-20T00:00:00Z")
        val m = Reading(Sensor.Moisture, "ok", 40.0, first)
        val readings = listOf(m, m.copy(value = 60.0, at = first.plusSeconds(1200)), m.copy(value = 99.0, quality = "error", at = first.plusSeconds(1300)),
            m.copy(value = 70.0, at = first.plusSeconds(5400)), m.copy(value = 10.0, at = first.plusSeconds(7200)), Reading(Sensor.Ph, "ok", 6.1, first))
        val window = HistoryWindow(first, first.plusSeconds(7200))
        val segments = plottedReadings(readings + m.copy(value = 82.0, at = first.plusSeconds(1100), synced = false), Sensor.Moisture, window)
        assertEquals(listOf(listOf(40.0), listOf(60.0), listOf(70.0)), segments.map { run -> run.map { it.value } })

        val zone = java.time.ZoneOffset.UTC
        val day = java.time.LocalDate.of(2026, 11, 20)
        fun entry(kind: String, d: Long) = day.plusDays(d).atStartOfDay(zone).plusHours(9).toInstant().let { CareEntry("e$d$kind", "unit", kind, it, it, null, "") }
        assertEquals(listOf(CareMark.Water, CareMark.None, CareMark.Check),
            careMarks(listOf(entry("watering", 0), entry("inspection", 0), entry("note", 2)), day, day.plusDays(2), zone))

        val chili = referenceFor(1)
        assertEquals(Tone.Dry, moistureWord(38.0, chili)?.tone)
        assertEquals("Mulai kering", moistureWord(45.0, chili)?.text)
        assertEquals("Cukup", moistureWord(60.0, chili)?.text)
        assertEquals(Tone.Wet, moistureWord(88.0, chili)?.tone)
        assertEquals(Tone.Learn, moistureWord(60.0, null)?.tone)

        val at = first
        val ph = Reading(Sensor.Ph, "not_measured", null, at)
        val good = ph.copy(quality = "ok", value = 6.2)
        assertEquals(SensorStatus.Waiting, sensorStatus(null, at, stale = false, revoked = false))
        assertEquals(SensorStatus.Unmeasured, sensorStatus(ph, at, stale = false, revoked = false))
        assertEquals(SensorStatus.Error, sensorStatus(ph.copy(quality = "error"), at, stale = false, revoked = false))
        assertEquals(SensorStatus.Ready, sensorStatus(good, at, stale = false, revoked = false))
        assertEquals(SensorStatus.Ready, sensorStatus(good, at.plusSeconds(86_400), stale = false, revoked = false))
        assertEquals(SensorStatus.Stale, sensorStatus(good, at.plusSeconds(90_901), stale = false, revoked = false))
        assertEquals(SensorStatus.Stale, sensorStatus(good.copy(sensor = Sensor.Moisture), at.plusSeconds(4_501), stale = false, revoked = false))
        assertEquals(SensorStatus.Stale, sensorStatus(good, at, stale = true, revoked = false))
        assertEquals(SensorStatus.UntrustedClock, sensorStatus(good.copy(synced = false), at, stale = false, revoked = false))
        assertEquals(SensorStatus.Revoked, sensorStatus(good, at, stale = false, revoked = true))
        assertEquals(listOf(listOf(good), listOf(good.copy(at = at.plusSeconds(3600)))),
            chartSegments(listOf(good, ph.copy(at = at.plusSeconds(1800)), good.copy(at = at.plusSeconds(3600))), Sensor.Ph))
    }

    @Test fun leafTouchAndSpeciesChangeKeepPotAnchored() {
        var onion by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            compose.activity.setContent {
                AgroTheme(false) {
                    PlantScene(Modifier.fillMaxWidth().height(320.dp).testTag("interactive-plant"),
                        onion=onion,moisture=68.0,cutaway=false,interactive=true)
                }
            }
        }
        compose.mainClock.advanceTimeBy(1000)
        val node=compose.onNodeWithTag("interactive-plant")
        val bounds=node.fetchSemanticsNode().boundsInWindow
        fun pixels(top: Float, bottom: Float): IntArray {
            val frame=bitmap()
            val width=bounds.width.toInt()
            val y=(bounds.top+bounds.height*top).toInt()
            val height=(bounds.height*(bottom-top)).toInt()
            return IntArray(width*height).also { frame.getPixels(it,0,width,bounds.left.toInt(),y,width,height) }
        }
        val pot=pixels(.75f,.98f)
        val crown=pixels(.12f,.62f)
        node.assertHasClickAction().performClick()
        compose.mainClock.advanceTimeBy(270)
        assertFalse("Touch should move leaves",crown.contentEquals(pixels(.12f,.62f)))
        assertArrayEquals("Touch must leave pot anchored",pot,pixels(.75f,.98f))
        compose.mainClock.advanceTimeBy(1800)
        assertArrayEquals("Leaf motion settles instead of looping",crown,pixels(.12f,.62f))
        compose.runOnIdle { onion=true }
        compose.mainClock.advanceTimeBy(280)
        assertArrayEquals("Switching crops must leave pot anchored",pot,pixels(.75f,.98f))
        compose.mainClock.advanceTimeBy(1000)
        assertFalse("The selected crop must change its crown",crown.contentEquals(pixels(.12f,.62f)))
        screenshot("06-interactive-onion")
        compose.mainClock.autoAdvance = true
    }
    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
    @Test fun nativeRewardConfirmationProofsAndWeatherRemainInline() {
        val item=RewardItem("item-1","Bibit tomat",80,2,0,"available")
        val balance=RewardBalance(300,60,240,true)
        val redemption=Redemption("redemption-1","Benih cabai",60,"reserved",java.time.Instant.now(),null,null)
        var state by mutableStateOf(AppState(screen=Screen.Rewards,rewardLoaded=true,rewards=RewardWorkspace(balance,"v1",listOf(item),listOf(redemption),listOf(LedgerEntry("ledger-1",300,"Energi terverifikasi",java.time.Instant.now())))))
        var stage by mutableStateOf(0)
        var reservations=0;var cancellations=0
        compose.activity.runOnUiThread {
            compose.activity.setContent {
                AgroTheme(false) {
                    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalRippleConfiguration provides null) {
                        androidx.compose.material3.Surface {
                            when(stage) {
                                0 -> RewardsScreen(state,{}, { selected,code->assertEquals(item,selected);assertEquals("123456",code);reservations++ }, { assertEquals(redemption.id,it);cancellations++ })
                                1 -> ProofsScreen(state,{})
                                else -> androidx.compose.foundation.layout.Column { WeatherValues(WeatherSnapshot("2026-11-16T12:00","berawan",25.0,70.0,55.0,5.0,0.0,emptyList())) }
                            }
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("80 Sinar = 1 Bibit tomat").assertExists()
        compose.onNodeWithText("Saldo dan stok cukup untuk 2 unit. Sisa setelah reservasi 1 unit: 160 Sinar.").assertExists()
        compose.onNodeWithText("Tukar Bibit tomat").performScrollTo().performClick()
        compose.onNodeWithText("Konfirmasi reservasi").performScrollTo().assertIsDisplayed()
        assertEquals(0,reservations)
        compose.onNodeWithText("Kode autentikator jika diminta").performScrollTo().performTextInput("123456")
        compose.onNodeWithText("Konfirmasi reservasi").performScrollTo().performClick()
        assertEquals(1,reservations)
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Batalkan reservasi"))
        compose.onNodeWithText("Batalkan reservasi").performScrollTo().performClick()
        assertEquals(0,cancellations)
        compose.onNodeWithText("Ya, batalkan reservasi").performScrollTo().performClick()
        assertEquals(1,cancellations)
        // The ledger now lives behind the wallet's round "Riwayat" button.
        compose.onNode(hasScrollToNodeAction()).performScrollToIndex(0)
        compose.onNodeWithText("Riwayat").performScrollTo().performClick()
        val entry = hasContentDescription("Masuk 300 Sinar, Energi terverifikasi", substring = true)
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(entry)
        compose.onNode(entry).assertIsDisplayed()
        screenshot("07-native-rewards")
        compose.runOnIdle {
            state=state.copy(screen=Screen.Proofs,proofsLoaded=true,proofs=listOf(ChainProof("claim:example","ownership_claim","SA-1","mismatch","a".repeat(64),null,null,null,java.time.Instant.now(),null)))
            stage=1
        }
        compose.onNodeWithText("Tidak cocok, bukan bukti sah").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Lihat transaksi di explorer").assertDoesNotExist()
        screenshot("08-native-proofs")
        compose.runOnIdle { stage=2 }
        compose.onNodeWithText("Kelembapan udara 70,0% · Angin 5,0 m/s").assertIsDisplayed()
        compose.onNodeWithText("Prakiraan 2026-11-16 12:00 · waktu lokasi").assertIsDisplayed()
        screenshot("09-native-weather")
    }
    @Test fun explanationCanRetryDiscoveryAndOnlySubmitsTheVisibleQuestion() {
        var available by mutableStateOf(false)
        var loads=0
        var submitted=""
        compose.activity.runOnUiThread {
            compose.activity.setContent {
                AgroTheme(false) {
                    androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                        ExplanationSection(null,false,"Layanan belum tersedia",{loads++},{submitted=it},available)
                    }
                }
            }
        }
        compose.onNodeWithText("Muat penjelasan tersimpan").performScrollTo().performClick()
        assertEquals(1,loads)
        compose.runOnIdle { available=true }
        compose.onNodeWithText("Pertanyaan atau pengamatan (opsional)").performScrollTo().performTextInput("Daun mulai menguning")
        compose.onNodeWithText("Buat penjelasan berbasis bukti").performScrollTo().performClick()
        assertEquals("Daun mulai menguning",submitted)
    }
    @Test fun loginDemoProductsDashboardHistoryAndBack() {
        compose.onNodeWithText("Tane").assertIsDisplayed()
        // Appearance follows the system (HIG); the app has no light/dark switch of its own.
        compose.onNodeWithText("Mode gelap").assertDoesNotExist()
        screenshot("00-welcome")
        compose.onNodeWithText("Masuk dengan email").performScrollTo().performClick()
        compose.onNodeWithText("Masuk ke Tane").assertIsDisplayed()
        compose.onNodeWithText("Email").performTextInput("grower@example.test")
        compose.onNodeWithText("Kata sandi").performTextInput("local-ui-check")
        screenshot("01-login-password")
        compose.onNodeWithText("Coba tanpa akun").performScrollTo().performClick()
        compose.onNodeWithText(hello()).assertIsDisplayed()
        // Hari ini opens with the date; the one practice marker explains itself.
        compose.onNodeWithText(DAY.format(java.time.LocalDate.now())).assertIsDisplayed()
        compose.onNodeWithText("Latihan").performClick()
        compose.onNodeWithText("Mode latihan").assertIsDisplayed()
        compose.onNodeWithContentDescription("Tutup").performClick()
        screenshot("02-products")
        // Hari ini has no search: the pots are listed by place, and a row opens its plant.
        compose.onNodeWithText("Cari nama, kode, atau produk").assertDoesNotExist()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Cabai halaman"))
        // The row can sit under the floating tab bar after the scroll; its own click action opens it either way.
        compose.onNodeWithText("Cabai halaman").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNode(hasText("Siram hari ini") and hasAnyAncestor(hasScrollToNodeAction())).assertExists()
        screenshot("03-dashboard")
        // A dry pot offers one action: picking the amount records it, and Urungkan takes it back before it is sent.
        compose.onNode(hasText("Catat siram") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("Simpan").performClick()
        compose.onNodeWithText("Siram dicatat", substring = true).assertExists()
        compose.onNodeWithText("Urungkan").performClick()
        compose.onNodeWithText("Siram dicatat", substring = true).assertDoesNotExist()
        compose.onNode(hasText("Catat siram") and hasClickAction()).assertExists()
        // Kondisi rows open that sensor's chart in place.
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Diagnostik sensor"))
        // Undoing a watering note does not bring the pot's water back as news, so nothing opens over the screen.
        compose.onNodeWithTag("island-stack").assertDoesNotExist()
        compose.onNodeWithText("Diagnostik sensor").performClick()
        compose.onNodeWithText("Data skenario latihan", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Kering terkonfirmasi", substring = true).assertIsDisplayed()
        compose.onAllNodesWithText("Waktu ukur:", substring = true).onFirst().assertIsDisplayed()
        compose.onAllNodesWithText("Waktu terima: Tidak tersedia").onFirst().assertIsDisplayed()
        compose.onNodeWithContentDescription("Tutup").performClick()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("pH tanah"))
        compose.onNodeWithText("pH tanah").performClick()
        compose.onNodeWithContentDescription("Telusuri bacaan pH tanah").assertExists()
        screenshot("03-trend-ph")
        compose.onNodeWithContentDescription("Tutup").performClick()
        compose.onNodeWithContentDescription("Ubah nama tanaman").performClick()
        compose.onNodeWithContentDescription("Nama tanaman").performTextReplacement("Cabai kebun")
        compose.onNodeWithText("Simpan nama tanaman").performScrollTo().performClick()
        compose.onAllNodesWithText("Cabai kebun").onFirst().assertExists()
        // Aktivitas keeps the plant that was open; its charts open the same chart sheet.
        compose.onNodeWithText("Aktivitas").performClick()
        compose.onAllNodesWithText("Cabai kebun").onFirst().assertIsDisplayed()
        compose.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(
            androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText("Jurnal"))
        // The Kondisi legend names the sensors too (as tabs); the chart card is the button.
        val phCard = hasText("pH tanah") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(phCard)
        compose.onNode(phCard).performClick()
        compose.onNodeWithContentDescription("Telusuri bacaan pH tanah").assertExists()
        screenshot("04-history")
        compose.onNodeWithContentDescription("Tutup").performClick()
        compose.onNode(hasText("Akun") and hasClickAction()).performClick()
        compose.onNodeWithText("Masuk ke Tane").assertIsDisplayed()
        compose.onNodeWithText("Dompet Sinar").assertIsDisplayed()
        // Tampilan: picking Gelap switches the app's appearance; Ikuti HP puts it back (Appearance is app-wide state).
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription("Gelap"))
        compose.onNodeWithContentDescription("Gelap").performClick()
        compose.waitForIdle()
        assertEquals(2, Appearance.choice)
        compose.onNodeWithText("Ikuti HP").performClick()
        compose.waitForIdle()
        assertEquals(0, Appearance.choice)
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Akhiri latihan"))
        compose.onNodeWithText("Akhiri latihan").assertIsDisplayed()
        screenshot("05-account")
        compose.onNodeWithText("Hari ini").performClick()
        // Hari ini keeps its scroll, so the greeting is in the bar as well as in the large title.
        compose.onAllNodesWithText(hello()).onFirst().assertExists()
        compose.onNode(hasText("Akun") and hasClickAction()).performClick()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Akhiri latihan"))
        compose.onNodeWithText("Akhiri latihan").performSemanticsAction(SemanticsActions.OnClick)
        screenshot("10-logout-return")
        compose.onNodeWithText("Tane").assertIsDisplayed()
    }
    /** Account screens of a signed-in owner, for design review (the emulator tour can only show practice mode). */
    @Test fun accountScreensForReview() {
        fun set(transform: (AppState) -> AppState) = compose.runOnIdle {
            val model=androidx.lifecycle.ViewModelProvider(compose.activity)[AgroViewModel::class.java]
            val field=AgroViewModel::class.java.getDeclaredField("state\$delegate").apply { isAccessible=true }
            @Suppress("UNCHECKED_CAST")
            val state=field.get(model) as androidx.compose.runtime.MutableState<AppState>
            state.value=transform(state.value)
        }
        // First, from the signed-out start: the grace-period screen (a screen leaving mid-test may still run its effects).
        set { AppState(screen=Screen.DeletionPending,catalogLoaded=true,email="maliq@example.test",deletion=AccountDeletion(java.time.Instant.now(),java.time.Instant.parse("2026-12-06T04:00:00Z"),listOf("SA-POT-0001","SA-POT-0002"),listOf("SA-POT-0002"))) }
        compose.onNodeWithText("Batalkan penghapusan").assertIsDisplayed()
        screenshot("17-tenggang")
        val products=listOf(Product("00000000-0000-4000-8000-000000000001","SA-POT-0001","single_pot"),Product("00000000-0000-4000-8000-000000000002","SA-POT-0002","single_pot"))
        // busy: no session exists in the test, so a load would sign the state out (as the garden test does).
        set { AppState(screen=Screen.Account,busy=true,email="maliq@example.test",displayName="Maliq Athaya",products=products,catalogLoaded=true,
            securityLoaded=true,security=AccountSecurity(true,null,emptyList()),rewardLoaded=true) }
        compose.onNodeWithText("Maliq Athaya").assertIsDisplayed()
        screenshot("12-akun")
        set { it.copy(screen=Screen.Profile) }
        compose.onNodeWithText("Tambah foto").assertIsDisplayed()
        screenshot("13-profil")
        set { it.copy(screen=Screen.DeleteAccount) }
        compose.onNodeWithText("Sebelum menghapus akun").assertIsDisplayed()
        screenshot("14-hapus-1")
        // To the end of the list, as a person would: the last button then sits above the floating tab bar, not under it.
        repeat(4) { compose.onNode(hasScrollToNodeAction()).performTouchInput { swipeUp() } }
        compose.onNodeWithText("Lanjutkan").performClick()
        compose.onNodeWithText("Kode autentikator").assertExists()
        screenshot("15-hapus-2")
        set { it.copy(deletionScheduled=AccountDeletion(java.time.Instant.now(),java.time.Instant.parse("2026-12-06T04:00:00Z"),listOf("SA-POT-0001"),emptyList())) }
        screenshot("16-hapus-selesai")
    }
    @Test fun serverGardenUsesSpeciesCodeAndDoesNotInventDeviceMeasurements() {
        compose.runOnIdle {
            val model=androidx.lifecycle.ViewModelProvider(compose.activity)[AgroViewModel::class.java]
            val field=AgroViewModel::class.java.getDeclaredField("state\$delegate").apply { isAccessible=true }
            @Suppress("UNCHECKED_CAST")
            val state=field.get(model) as androidx.compose.runtime.MutableState<AppState>
            val plant=GardenPlant("cycle","site","slot","Jendela",null,"Anggrek ruang tamu",3,12,3000012,java.time.LocalDate.now().minusDays(12),null)
            state.value=AppState(screen=Screen.Products,busy=true,email="grower@example.test",catalogLoaded=true,
                garden=Garden(listOf(GardenSite("site","Pot ruang tamu","pot","indoor")),listOf(plant),0))
        }
        // The plants are the account's open plant cycles, not its sensor units: a site with a plant and no device still shows.
        compose.onNodeWithText("Pot ruang tamu").assertIsDisplayed()
        compose.onNodeWithText("Anggrek ruang tamu").performScrollTo().performClick()
        compose.onNodeWithText("AB-12 \u00b7 Anggrek bulan").assertIsDisplayed()
        compose.onNodeWithText("Mengamati \u00b7 profil perawatan spesies ini belum dikurasi.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Belum ada unit sensor terhubung ke zona ini. Aplikasi tidak menampilkan bacaan atau saran perangkat tanpa data.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Lihat sensor perangkat").assertDoesNotExist()
        screenshot("11-native-garden-orchid")
        compose.onNodeWithContentDescription("Kembali ke Tanaman").performClick()
        compose.onNodeWithText(hello()).assertIsDisplayed()
    }
    private fun setState(transform: (AppState) -> AppState) = compose.runOnIdle {
        val model=androidx.lifecycle.ViewModelProvider(compose.activity)[AgroViewModel::class.java]
        val field=AgroViewModel::class.java.getDeclaredField("state\$delegate").apply { isAccessible=true }
        @Suppress("UNCHECKED_CAST")
        (field.get(model) as androidx.compose.runtime.MutableState<AppState>).let { it.value=transform(it.value) }
    }
    @Test fun todayWithoutPotsOrPlacesInvitesTheFirstPot() {
        setState { AppState(screen=Screen.Products,email="grower@example.test",catalogLoaded=true) }
        compose.onNodeWithText("Siapkan pot pertama").assertIsDisplayed()
        compose.onNodeWithText("Pot saya").assertDoesNotExist()
        // The tab bar's + offers the two ways to start; the choice leads on to the place sheet.
        compose.onNodeWithContentDescription("Tambah").performClick()
        compose.onNodeWithText("Pasang perangkat").assertIsDisplayed()
        compose.onNodeWithText("Siapkan pot").performClick()
        compose.onNodeWithText("Tambah pot atau kebun").assertIsDisplayed()
    }
    @Test fun monthlyCalendarAtDoubleTextSizeReturnsToTheSelectedMonth() {
        val day = java.time.LocalDate.now().minusMonths(1).withDayOfMonth(14)
        val at = day.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant()
        val notes = List(2) { CareEntry(it.toString(), "pot", "watering", at, at, 200.0, "") }
        compose.runOnUiThread { compose.activity.setContent { AgroTheme(false) {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(1f, 2f)
            ) { YearCareCard(notes, null) }
        } } }
        compose.onNodeWithText("2 kali siram dalam setahun").assertIsDisplayed()
        val name = day.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.forLanguageTag("id-ID"))
        val month = compose.onNodeWithContentDescription("$name, 2 kali siram")
        month.assertIsNotSelected().performClick().assertIsSelected()
        val detail = "${DAY.format(day)} · disiram 2 kali"
        compose.onNodeWithContentDescription(detail).performClick()
        compose.onNodeWithText(detail).assertIsDisplayed()
        screenshot("tahun-200")
        compose.mainClock.advanceTimeBy(4100)
        compose.onNodeWithText("$name · 2 kali siram").assertIsDisplayed()
    }

    @Test fun deletionRequiresAFullSlideAndLocksOnce() {
        var calls = 0
        val label = "Geser untuk menghapus akun"
        compose.runOnUiThread { compose.activity.setContent { AgroTheme(false) {
            SlideToConfirm(label, "Menghapus…", { calls++ }, enabled = true, busy = false)
        } } }
        val track = compose.onNodeWithText(label)
        fun slide(fraction: Float) = track.performTouchInput {
            val start = Offset(28.dp.toPx(), centerY)
            swipe(start, start + Offset((width - 56.dp.toPx()) * fraction, 0f), 350)
        }
        slide(.84f)
        compose.runOnIdle { assertEquals(0, calls) }
        slide(.86f)
        compose.runOnIdle { assertEquals(1, calls) }
        track.assertIsNotEnabled()
    }

    @Test fun deletionOffersTalkBackConfirmationOnlyWhenReady() {
        var busy by mutableStateOf(true)
        val label = "Geser untuk menghapus akun"
        compose.runOnUiThread { compose.activity.setContent { AgroTheme(false) {
            SlideToConfirm(label, "Menghapus…", { busy = true }, enabled = !busy, busy = busy)
        } } }
        compose.onNodeWithText("Menghapus…").assertIsNotEnabled()
        compose.runOnIdle { busy = false }
        val action = compose.onNodeWithText(label).fetchSemanticsNode().config[SemanticsActions.CustomActions].single()
        assertEquals("Hapus akun", action.label)
        compose.runOnIdle { assertTrue(action.action()) }
        compose.onNodeWithText("Menghapus…").assertIsNotEnabled()
    }

    @Test fun clearSearchKeepsFocusAndTheFieldErrorExpires() {
        var query by mutableStateOf("")
        val error = "Periksa kembali alamat email."
        compose.runOnUiThread { compose.activity.setContent { AgroTheme(false) {
            androidx.compose.foundation.layout.Column {
                SearchField(query, { query = it }, "Cari tanaman")
                FieldRow("Email", "", {}, error = error)
            }
        } } }
        compose.onNodeWithText(error).assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        compose.onNodeWithText("Cari tanaman").performClick().performTextInput("Cabai")
        compose.onNodeWithContentDescription("Hapus teks").performClick()
        compose.onNodeWithText("Cari tanaman").assertIsFocused()
        compose.onNodeWithContentDescription("Hapus teks").assertDoesNotExist()
        compose.mainClock.advanceTimeBy(2500)
        compose.onNodeWithText(error).assertDoesNotExist()
    }

    @Test fun focusCardWatersADryPotAndTakesItBack() {
        compose.onNodeWithText("Coba tanpa akun").performScrollTo().performClick()
        compose.onNodeWithText(hello()).assertIsDisplayed()
        // The focus card leads with the pot that needs water, in words, with the one action that fits.
        compose.onNodeWithText("Cabai halaman").assertIsDisplayed()
        compose.onNodeWithText("Tanah mulai kering. Siram hari ini.").assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Sudah disiram").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("Tersiram").assertIsDisplayed()
        compose.onNodeWithText("Urungkan").assertDoesNotExist()
        compose.mainClock.advanceTimeBy(120)
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("Siram dicatat").assertIsDisplayed()
        compose.onNodeWithText("Siram hari ini.", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Urungkan").performClick()
        compose.onNodeWithText("Sudah disiram").assertIsDisplayed()
        compose.onNodeWithText("Siram hari ini.", substring = true).assertIsDisplayed()
    }

    @Test fun aPotToCheckSaysTheSameOnEveryLine() {
        compose.onNodeWithText("Coba tanpa akun").performScrollTo().performClick()
        val model = androidx.lifecycle.ViewModelProvider(compose.activity)[AgroViewModel::class.java]
        compose.runOnIdle { model.openUnit(model.state.units.first { it.name == "Cabai balkon" }) }
        compose.onNodeWithText("Tanah terbaca kering. Cek aliran air dulu.").assertExists()
        compose.onNodeWithText("Siram hari ini", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Catat siram").assertDoesNotExist()
    }

    @Test fun rincianTravelsThroughTheDayAndBack() {
        compose.onNodeWithText("Coba tanpa akun").performScrollTo().performClick()
        val model = androidx.lifecycle.ViewModelProvider(compose.activity)[AgroViewModel::class.java]
        compose.runOnIdle { model.openUnit(model.state.units.first { it.name == "Cabai halaman" }) }
        val track = compose.onNodeWithContentDescription("Geser jam untuk melihat tanah sebelumnya")
        track.assertExists()
        compose.onNodeWithText("Tanah mulai kering. Siram hari ini.").assertExists()
        track.performSemanticsAction(SemanticsActions.SetProgress) { it(DAY_MINUTES - 720f) }
        compose.onNodeWithText("saat itu.", substring = true).assertExists()
        compose.onNodeWithText("Sampai sekarang", substring = true).assertExists()
        compose.onNodeWithText("Sekarang").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        compose.onNodeWithText("Tanah mulai kering. Siram hari ini.").assertExists()
    }

    @Test fun practiceWateringFollowsItsPotThroughDetailAndBackUntilTheNextReading() {
        compose.onNodeWithText("Coba tanpa akun").performScrollTo().performClick()
        val model = androidx.lifecycle.ViewModelProvider(compose.activity)[AgroViewModel::class.java]
        val pot = compose.runOnIdle { model.state.units.first { it.name == "Cabai halaman" } }
        compose.runOnIdle { model.recordCare(pot.id, "watering", java.time.Instant.now(), 120.0, "") }
        compose.onNodeWithText("Sudah disiram").assertDoesNotExist()
        compose.onNodeWithText("Siram hari ini.", substring = true).assertDoesNotExist()
        compose.runOnIdle { model.openUnit(model.state.units.first { it.id != pot.id }) }
        compose.runOnIdle { model.openUnit(pot) }
        val recorded = compose.runOnIdle { model.state.careJournal.single().observedAt }
        val advice = compose.runOnIdle { model.state.demoAdvice.getValue(pot.id).action }
        compose.onNodeWithText(advice).assertDoesNotExist()
        compose.onNodeWithText("Simulasikan bacaan berikutnya").performSemanticsAction(SemanticsActions.OnClick)
        // Detail scrolls to the plant before it delivers the next reading. Wait for that event in virtual time.
        compose.mainClock.advanceTimeUntil(3_000) {
            model.state.overviews.first { it.id == pot.id }.at?.isAfter(recorded) == true
        }
        compose.runOnIdle {
            assertFalse(model.state.demoAdvice.containsKey(pot.id))
            assertTrue(model.state.demoAdvice.isNotEmpty())
            assertEquals(listOf(pot.id), model.state.careJournal.map { it.unitId })
            assertFalse(wateringHeld(model.state, java.time.Instant.now()).any { it.first == pot.id })
        }
    }

}

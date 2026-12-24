package id.smartagro.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Section 14: the Sinar wallet's halving arithmetic, the practice example, and how the wallet looks. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-mdpi")
class WalletTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val next = Instant.parse("2027-01-03T00:00:00Z")
    private fun policy(era: Long = 2, days: Long? = 180, remainder: Double = 30.0) =
        EnergyPolicy("v2", 50.0, era, 200.0, remainder, 12, days, days?.let { next })

    @Test fun eachEraNeedsTwiceTheEnergyAndStartsOneIntervalLater() {
        val eras = halvingSchedule(policy())
        assertEquals((0L..5L).toList(), eras.map { it.index })
        // Anchored on the server's current rate, doubling forward and halving back.
        assertEquals(listOf(50.0, 100.0, 200.0, 400.0, 800.0, 1600.0), eras.map { it.whPerSinar })
        assertEquals(next, eras[3].startsAt)
        eras.drop(1).zipWithNext().forEach { (a, b) -> assertEquals(Duration.ofDays(180), Duration.between(a.startsAt, b.startsAt)) }
        assertNull("the first era runs since the start", eras[0].startsAt)
        // No schedule: the eras so far and nothing ahead, none with a guessed date.
        val flat = halvingSchedule(policy(days = null))
        assertEquals(listOf(0L, 1L, 2L), flat.map { it.index })
        assertTrue(flat.all { it.startsAt == null })
    }

    @Test fun theNextCoinShowsTheCarriedShare() {
        assertEquals(.15f, nextSinarShare(policy(remainder = 30.0)), 1e-6f)
        assertEquals(0f, nextSinarShare(policy(remainder = 0.0)), 0f)
        assertEquals("1.240", grouped(1240))
        assertEquals("312 Wh", wh(312.4))
        assertEquals("1,5 kWh", wh(1500.0))
    }

    @Test fun thePracticeExampleFollowsTheRulesItShows() {
        val today = LocalDate.of(2026, 12, 6)
        val (balance, summary) = sampleWallet(today)
        val p = requireNotNull(summary.policy)
        assertEquals(today, summary.days.last().day)
        assertTrue(summary.days.zipWithNext().all { (a, b) -> b.day == a.day.plusDays(1) })
        summary.days.forEach { d ->
            assertEquals((d.solarWh / p.effectiveWh).toLong(), d.creditedPoints)
            assertTrue(d.creditedPoints <= p.dailyCap)
            assertEquals(d.windows == 0L, d.solarWh == 0.0)
        }
        assertEquals(balance.confirmed - balance.reserved, balance.available)
    }

    @Test fun theBalanceWalksBackThroughTheLedger() {
        val today = LocalDate.of(2026, 12, 13)
        val noon = { d: Long -> today.minusDays(d).atTime(12, 0).toInstant(ZoneOffset.UTC) }
        val ledger = listOf(LedgerEntry("a", 3, "Energi panel", noon(0)), LedgerEntry("b", -40, "Tukar", noon(2)),
            LedgerEntry("c", 5, "Energi panel", noon(2)), LedgerEntry("old", 9, "Energi panel", noon(40)))
        val line = balanceHistory(100, ledger, today, 7, ZoneOffset.UTC)
        assertEquals(today, line.last().first)
        assertEquals(listOf(132L, 132, 132, 132, 97, 97, 100), line.map { it.second })
        // The practice month never dips below zero and ends on the example balance.
        val sample = balanceHistory(sampleWallet(today).first.available, sampleLedger(today), today, 30, ZoneOffset.UTC)
        assertTrue(sample.all { it.second >= 0 })
        assertEquals(128L, sample.last().second)
    }

    @Test fun earnedByDaySumsOnlyCreditsOnTheLocalDateInRequestedOrder() {
        val day = LocalDate.of(2026, 12, 22)
        val midnight = Instant.parse("2026-12-21T17:00:00Z")
        val entries = listOf(
            LedgerEntry("a", 3, "Energi panel", midnight),
            LedgerEntry("b", -40, "Tukar", midnight.plusSeconds(1)),
            LedgerEntry("c", 2, "Energi panel", midnight.plusSeconds(2)),
            LedgerEntry("d", 7, "Energi panel", midnight.minusSeconds(1)),
        )
        val days = listOf(day, day.plusDays(1), day.minusDays(1))
        assertEquals(listOf(5L, 0L, 7L), earnedByDay(entries, days, ZoneOffset.ofHours(7)))
    }

    private fun shot(name: String) = compose.runOnIdle {
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        val folder = File(requireNotNull(System.getProperty("smartagro.screenshots")), "a4a").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun wallet(tag: String, dark: Boolean) {
        val today = LocalDate.now(ZoneOffset.UTC)
        val item = RewardItem("item-1", "Bibit cabai", 40, 5, 0, "available")
        val (_, summary) = sampleWallet(today)
        val signedIn = AppState(screen = Screen.Rewards, email = "grower@example.test", rewardLoaded = true,
            rewards = RewardWorkspace(RewardBalance(1240, 40, 1200, true), "v2", listOf(item), emptyList(), emptyList()))
        var state by mutableStateOf(AppState(screen = Screen.Rewards, demo = true))
        compose.activity.runOnUiThread {
            compose.activity.setContent {
                AgroTheme(dark) { RewardsScreen(state, {}, { _, _ -> }, {}, loadSummary = { _, loaded -> loaded(summary) }) }
            }
        }
        compose.onNodeWithText("Contoh").assertExists()
        shot("$tag-dompet-contoh")
        compose.runOnIdle { state = signedIn }
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("40 Sinar = 1 Bibit cabai"))
        compose.onNodeWithText("40 Sinar = 1 Bibit cabai").assertIsDisplayed()
        compose.onNodeWithText("Contoh").assertDoesNotExist()
        shot("$tag-dompet-akun")
        compose.onNode(hasScrollToNodeAction()).performScrollToIndex(0)
        compose.onNodeWithText("Energi").performClick()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Halving"))
        compose.onNodeWithText("Halving").assertIsDisplayed()
        shot("$tag-dompet-energi")
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE) @Test fun walletRendersLight() = wallet("terang", false)
    @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34], qualifiers = "w390dp-h844dp-night-mdpi")
    @Test fun walletRendersDark() = wallet("gelap", true)

    @Test fun failedEnergyAndCasesShowFailureInsteadOfStuckLoadingOrEmpty() {
        val item = RewardItem("item-1", "Bibit cabai", 40, 5, 0, "available")
        val failed = AppState(
            screen = Screen.Rewards,
            email = "grower@example.test",
            rewardLoaded = true,
            rewards = RewardWorkspace(RewardBalance(100, 0, 100, true), "v2", listOf(item), emptyList(), emptyList()),
            energySection = RewardSection(data = null, status = RewardLoad.Failed),
            casesSection = RewardSection(data = null, status = RewardLoad.Failed),
        )
        compose.activity.runOnUiThread {
            compose.activity.setContent { AgroTheme(false) { RewardsScreen(failed, {}, { _, _ -> }, {}) } }
        }
        compose.onNodeWithText("Energi").performClick()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Bukti energi belum dapat dimuat. Coba segarkan."))
        compose.onNodeWithText("Bukti energi belum dapat dimuat. Coba segarkan.").assertExists()
        compose.onNodeWithText("Memuat bukti energi dan meter perangkat…").assertDoesNotExist()
        compose.onNode(hasScrollToNodeAction()).performScrollToIndex(0)
        compose.onNodeWithText("Banding").performClick()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Data banding belum dapat dimuat. Coba segarkan."))
        compose.onNodeWithText("Data banding belum dapat dimuat. Coba segarkan.").assertExists()
        compose.onNodeWithText("Belum ada kasus peninjauan reward.").assertDoesNotExist()
    }
}

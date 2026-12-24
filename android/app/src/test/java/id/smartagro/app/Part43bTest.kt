package id.smartagro.app

import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.YearMonth

class Part43bTest {
    private val zone = ZoneId.of("Asia/Jakarta")
    private val today = LocalDate.of(2026, 3, 2)
    private fun entry(offset: Int, pot: String = "a", kind: String = "inspection"): CareEntry {
        val at = today.plusDays(offset.toLong()).atStartOfDay(zone).toInstant()
        return CareEntry("$pot-$offset-$kind", pot, kind, at, at, null, "")
    }

    @Test fun consecutiveLocalDaysIncludeYesterdayAndIgnoreDuplicatesAndFutureDates() {
        val entries = listOf(entry(-1), entry(-2), entry(-2, "b"), entry(-3), entry(1))
        assertEquals(StreakResult(0, 0), careStreak(emptyList(), today, zone))
        assertEquals(StreakResult(3, 3), careStreak(entries, today, zone))
        assertEquals(StreakResult(4, 4), careStreak(entries + entry(0, "b", "watering"), today, zone))
        assertEquals(StreakResult(0, 3), careStreak(entries.take(4), today.plusDays(1), zone))
        assertEquals(StreakResult(1, 3), careStreak(entries.take(4) + entry(1), today.plusDays(1), zone))
    }

    @Test fun badgeThresholds() {
        assertNull(streakBadge(2))
        for (n in listOf(3, 6)) assertEquals(StreakBadge.Tunas, streakBadge(n))
        for (n in listOf(7, 29)) assertEquals(StreakBadge.Daun, streakBadge(n))
        for (n in listOf(30, 100)) assertEquals(StreakBadge.Bunga, streakBadge(n))
    }

    @Test fun emptyOrExpiredMonthHasNoRecap() {
        assertNull(monthRecap(emptyList(), today, zone))
        assertNull(monthRecap(listOf(entry(-2)), today.plusDays(6), zone))
        assertNull(monthRecap(listOf(entry(1)), today, zone))
    }

    @Test fun countsAllCareDaysAndEveryWatering() {
        val notes = listOf(entry(-1), entry(0, kind = "watering"), entry(0, kind = "watering"))
        assertEquals(MonthRecap(YearMonth.of(2026, 3), 2, 2, "a", 2), monthRecap(notes, today, zone))
    }

    @Test fun tieIsStableAndPreviousMonthEndsOnSeventh() {
        val notes = listOf(entry(-4, "b"), entry(-3), entry(-2, "b"), entry(-2), entry(-1, "c"))
        val february = MonthRecap(YearMonth.of(2026, 2), 3, 0, "a", 3)
        assertEquals(february, monthRecap(notes, today, zone))
        assertEquals(february, monthRecap(notes.reversed(), today.plusDays(5), zone))
        assertEquals(MonthRecap(YearMonth.of(2026, 3), 1, 0, "c", 1), monthRecap(notes, today.plusDays(6), zone))
    }

    @Test fun recordedSoundsAndVolumes() {
        val sounds = mapOf(
            "Press" to R.raw.sfx_press, "Step" to R.raw.sfx_step,
            "Open Spread Rise Arrive" to R.raw.sfx_open, "Close Fold Settle Dismiss" to R.raw.sfx_close,
            "Pull" to R.raw.sfx_pull, "Watered" to R.raw.sfx_watered, "Ripple" to R.raw.sfx_ripple, "Pour" to R.raw.sfx_pour, "PourShort" to R.raw.sfx_pour_short,
            "Confirm Linked" to R.raw.sfx_confirm, "Happy Shine" to R.raw.sfx_happy,
            "Worried" to R.raw.sfx_worried, "Streak" to R.raw.sfx_streak, "Rain" to R.raw.sfx_rain, "Thunder" to R.raw.sfx_thunder,
        )
        for (cue in UiSounds.Cue.entries) {
            assertEquals(sounds.entries.single { cue.name in it.key.split(" ") }.value, cue.sound)
            val volume = when (cue.name) {
                "Press", "Step" -> .25f
                "Open", "Close", "Pull", "Rain", "Thunder" -> .35f
                "Streak", "PourShort" -> .55f
                "Pour" -> .6f
                else -> .45f
            }
            assertEquals(volume, cue.volume, 0f)
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h844dp-mdpi")
class Part43bUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun previewDoesNotConsumeTheFirstRealCelebration() {
        compose.onNodeWithText("Coba tanpa akun").performScrollTo().performClick()
        compose.onNodeWithText("Akun").performClick()
        compose.onNode(hasScrollToNodeAction() and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText("Uji perayaan"))
        compose.onNodeWithText("Uji perayaan").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("3 hari merawat berturut-turut").assertIsDisplayed()
        compose.onNodeWithText("Lanjutkan").performClick()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Tentang Tane"))
        compose.onNodeWithText("Tentang Tane").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("Kredit suara dan gambar").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("iainmccurdy", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Tutup").performClick()
        val model = compose.runOnIdle { ViewModelProvider(compose.activity)[AgroViewModel::class.java] }
        compose.runOnIdle {
            model.navigate(Screen.Products)
            val now = LocalDate.now()
            val pot = model.state.units.first().id
            fun save(day: Long) = model.recordCare(pot, "inspection",
                now.minusDays(day).atStartOfDay(ZoneId.systemDefault()).toInstant(), null, "")
            save(2)
            save(1)
            assertNull(model.celebration)
            save(0)
            assertEquals(StreakBadge.Tunas, model.celebration)
            model.finishCelebration()
            save(0)
            assertNull(model.celebration)
            for (i in 3L..6L) save(i)
            assertEquals(StreakBadge.Daun, model.celebration)
            model.finishCelebration()
            for (i in 7L..29L) save(i)
            assertEquals(StreakBadge.Bunga, model.celebration)
        }
        compose.onNodeWithText("30 hari merawat berturut-turut").assertIsDisplayed()
        compose.onNodeWithText("Lanjutkan").performClick()
        compose.runOnIdle { assertNull(model.celebration) }
    }

    @Test fun storyHoldsResumesAndClosesOnSwipe() {
        var closed = false
        val at = java.time.Instant.now()
        val entry = CareEntry("note", "a", "watering", at, at, null, "")
        compose.runOnUiThread { compose.activity.setContent {
            AgroTheme(false) {
                RecapStory(AppState(screen = Screen.Recap, careJournal = listOf(entry))) { closed = true }
            }
        } }
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(500)
        val first = compose.onNodeWithContentDescription("1 hari merawat. Menyiram 1 kali")
        first.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(5500)
        first.assertIsDisplayed().performTouchInput { advanceEventTime(5500); up() }
        compose.mainClock.advanceTimeBy(500)
        first.assertIsDisplayed()
        compose.mainClock.advanceTimeBy(5000)
        val streak = compose.onNodeWithContentDescription("1 hari merawat berturut-turut")
        streak.assertIsDisplayed().performTouchInput { click(centerLeft) }
        compose.mainClock.advanceTimeBy(300)
        first.assertIsDisplayed().performTouchInput { click(centerRight) }
        compose.mainClock.advanceTimeBy(300)
        streak.assertIsDisplayed().performTouchInput { swipeDown() }
        compose.mainClock.advanceTimeBy(500)
        compose.runOnIdle { assertTrue(closed) }
    }

    @Test fun reducedStoryWaitsForNavigationAndSkipsMissingPot() {
        var closed = false
        val at = java.time.Instant.now()
        val entry = CareEntry("note", "unknown", "inspection", at, at, null, "")
        compose.runOnUiThread { compose.activity.setContent {
            AgroTheme(false) {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    RecapStory(AppState(screen = Screen.Recap, careJournal = listOf(entry))) { closed = true }
                }
            }
        } }
        compose.mainClock.advanceTimeBy(6000)
        compose.onNodeWithContentDescription("1 hari merawat").assertIsDisplayed()
        compose.onNodeWithContentDescription("Berikutnya").performClick()
        compose.onNodeWithContentDescription("1 hari merawat berturut-turut").assertIsDisplayed()
        compose.onNodeWithContentDescription("Sebelumnya").performClick()
        compose.onNodeWithContentDescription("1 hari merawat").assertIsDisplayed()
        repeat(2) { compose.onNodeWithContentDescription("Berikutnya").performClick() }
        compose.onNodeWithText("Selesai").performClick()
        compose.runOnIdle { assertTrue(closed) }
    }
}

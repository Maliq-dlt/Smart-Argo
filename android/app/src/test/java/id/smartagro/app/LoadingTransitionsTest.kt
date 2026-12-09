package id.smartagro.app

import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-mdpi")
class LoadingTransitionsTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun mascotPlayRotationShufflesAllEightSetsWithoutImmediateRepeats() {
        MascotPlayRotation.resetForTest()
        val seeded = Random(20261209)
        val total = MascotPlaySet.entries.size
        assertEquals(8, total)
        val firstRound = List(total) { MascotPlayRotation.next(seeded) }
        assertEquals(total, firstRound.toSet().size)
        assertEquals(MascotPlaySet.entries.toSet(), firstRound.toSet())
        val secondRound = List(total) { MascotPlayRotation.next(seeded) }
        assertEquals(total, secondRound.toSet().size)
        // Shuffled bags must not stay locked to the fixed enum declaration order or repeat back-to-back.
        assertNotEquals("shuffled order must differ from fixed enum order", MascotPlaySet.entries.toList(), firstRound)
        val combined = firstRound + secondRound
        for (i in 1 until combined.size) {
            assertNotEquals("adjacent login sets must differ", combined[i - 1], combined[i])
        }
        // Multiple fresh cold starts with different seeds must not always start on the same first set.
        val firstPicks = (1..12).map { seed ->
            MascotPlayRotation.resetForTest()
            MascotPlayRotation.next(Random(seed * 7919))
        }.toSet()
        assertTrue("fresh launches should vary opening mascot game: $firstPicks", firstPicks.size >= 4)
    }

    @Test fun loginGardenCurtainPlaysAllEightSetsAndFinishesCleanly() {
        val state = AppState(screen = Screen.Products, demo = true)
        var current by mutableStateOf<MascotPlaySet?>(null)
        val finished = mutableListOf<MascotPlaySet>()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            compose.activity.setContent {
                AgroTheme(false) {
                    current?.let { active ->
                        LoginGardenCurtain(active, state) {
                            finished += active
                            current = null
                        }
                    }
                }
            }
        }
        for (playSet in MascotPlaySet.entries) {
            compose.runOnIdle {
                androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot { current = playSet }
            }
            compose.mainClock.advanceTimeByFrame()
            // Step across rise (280 ms), gameplay midpoint (1750 ms), and morning-fog clear (460 ms).
            listOf(320L, 600L, 600L, 650L, 1200L).forEach { compose.mainClock.advanceTimeBy(it) }
            compose.waitForIdle()
            assertEquals("playSet $playSet must finish cleanly", null, current)
            assertTrue("playSet $playSet must invoke onDone", playSet in finished)
        }
        assertEquals(MascotPlaySet.entries, finished)
    }

    /**
     * Regression for Android 12+ cold start freeze: AppLaunchLoading mounts while handoff is still null, and
     * SplashScreen.OnExitAnimationListener delivers LaunchHandoff a few frames later. The handoff must release the
     * system splash view cleanly BEFORE onDone() runs — never cancelling and stranding the splash icon on screen.
     */
    @Test fun asyncSplashHandoffReleasesSystemSplashBeforeFinishing() {
        var handoff by mutableStateOf<LaunchHandoff?>(null)
        var show by mutableStateOf(true)
        var releaseCount = 0
        var doneCount = 0
        var releasedBeforeDone = false
        val target = MarkTarget().apply { flying = true }
        val flight = NagiFlight(launching = false)

        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            compose.activity.setContent {
                AgroTheme(false) {
                    if (show) {
                        AppLaunchLoading(handoff, target, flight, splashDark = true, isRestoring = { false }) {
                            releasedBeforeDone = releaseCount > 0
                            doneCount++
                            show = false
                            handoff = null
                        }
                    }
                }
            }
        }

        // Frame 0..3: mounted with handoff == null (exact Android 12+ cold-start sequence).
        compose.mainClock.advanceTimeBy(48)
        assertEquals(0, doneCount)

        // System splash exit listener now arrives asynchronously.
        compose.runOnUiThread {
            handoff = LaunchHandoff(
                from = Rect(120f, 340f, 270f, 458f),
                release = { releaseCount++; target.curtainUp = true },
                gone = { releaseCount > 0 },
            )
        }

        // Let two pixel-locked frames + Opsi 1 launch (including dark->light morph) + rounded curtain lift finish cleanly.
        compose.mainClock.advanceTimeBy(2500)
        compose.waitForIdle()

        assertTrue("system splash release() must be called", releaseCount >= 1)
        assertEquals("onDone() must run once", 1, doneCount)
        assertTrue("system splash must be released before onDone() unmounts AppLaunchLoading", releasedBeforeDone)
        assertFalse("target.flying must clear on completion", target.flying)
        assertTrue("target.curtainUp must be true on completion", target.curtainUp)
    }

    /**
     * Regression for OEM fallback / Package Installer "Open": when OnExitAnimationListener falls back immediately
     * (handoff stays null, target.curtainUp = true) or session restore runs async, AppLaunchLoading must finish
     * cleanly without stalling.
     */
    @Test fun fallbackSplashAndAsyncRestoreCompleteWithoutSticking() {
        var show by mutableStateOf(true)
        var restoring by mutableStateOf(true)
        var doneCount = 0
        val target = MarkTarget().apply { flying = true; curtainUp = true }
        val flight = NagiFlight(launching = false)

        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            compose.activity.setContent {
                AgroTheme(false) {
                    if (show) {
                        AppLaunchLoading(null, target, flight, splashDark = false, isRestoring = { restoring }) {
                            doneCount++
                            show = false
                        }
                    }
                }
            }
        }

        // Simulate local session restore finishing after 120 ms asynchronously.
        compose.mainClock.advanceTimeBy(120)
        compose.runOnUiThread { restoring = false }
        compose.mainClock.advanceTimeBy(2000)
        compose.waitForIdle()

        assertEquals("onDone() must complete cleanly on fallback splash", 1, doneCount)
        assertFalse("target.flying must clear", target.flying)
        assertTrue("target.curtainUp must remain true", target.curtainUp)
    }

    @Test fun appearanceSyncsChoiceAndResolvesDarkLightCorrectly() {
        val ctx = compose.activity
        runBlocking {
            Appearance.choose(ctx, 1) // Terang
            assertEquals(1, Appearance.choice)
            assertFalse("Terang must stay light even when phone system is dark", Appearance.dark(system = true))

            Appearance.choose(ctx, 2) // Gelap
            assertEquals(2, Appearance.choice)
            assertTrue("Gelap must stay dark even when phone system is light", Appearance.dark(system = false))

            Appearance.choose(ctx, 0) // Otomatis
            assertEquals(0, Appearance.choice)
            assertTrue(Appearance.dark(system = true))
            assertFalse(Appearance.dark(system = false))
        }
    }
}

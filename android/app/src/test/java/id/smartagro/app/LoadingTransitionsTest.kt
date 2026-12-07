package id.smartagro.app

import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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

    @Test fun mascotPlayRotationCyclesAllFiveSetsWithoutImmediateRepeats() {
        MascotPlayRotation.resetForTest()
        val firstRound = List(5) { MascotPlayRotation.next() }
        assertEquals(5, firstRound.toSet().size)
        assertEquals(MascotPlaySet.entries.toSet(), firstRound.toSet())
        val secondRound = List(5) { MascotPlayRotation.next() }
        assertEquals(firstRound, secondRound)
        val combined = firstRound + secondRound
        for (i in 1 until combined.size) {
            assertNotEquals("adjacent login sets must differ", combined[i - 1], combined[i])
        }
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
                        AppLaunchLoading(handoff, target, flight) {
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

        // Let two pixel-locked frames + Opsi 1 launch + rounded curtain lift finish cleanly.
        compose.mainClock.advanceTimeBy(2500)
        compose.waitForIdle()

        assertTrue("system splash release() must be called", releaseCount >= 1)
        assertEquals("onDone() must run once", 1, doneCount)
        assertTrue("system splash must be released before onDone() unmounts AppLaunchLoading", releasedBeforeDone)
        assertFalse("target.flying must clear on completion", target.flying)
        assertTrue("target.curtainUp must be true on completion", target.curtainUp)
    }
}

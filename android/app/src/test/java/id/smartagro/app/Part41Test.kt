package id.smartagro.app

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class Part41Test {
    @Test fun phaseBoundsAndOutside() {
        val ranges = SpeciesCatalog.phaseRanges(1)
        assertEquals(0, currentPhase(ranges, 0))
        assertEquals(1, currentPhase(ranges, 1))
        assertEquals(1, currentPhase(ranges, 30))
        assertEquals(2, currentPhase(ranges, 31))
        assertEquals(3, currentPhase(ranges, 90))
        assertNull(currentPhase(ranges, -1))
        assertNull(currentPhase(ranges, 91))
        assertNull(currentPhase(ranges, null))
        assertNull(currentPhase(emptyList(), 0))
    }

    @Test fun throwPassesOnceThenStops() {
        val frames = (0L..600L).map { throwAt(it) }
        assertEquals(ThrowFrame(0f, 0f, 0f), frames.first())
        assertTrue(frames[100].reach > frames[100].extent)
        assertTrue(frames.maxOf { it.reach } in 1.01f..1.03f)
        assertEquals(1, frames.zipWithNext().count { (a, b) -> a.reach <= 1f && b.reach > 1f })
        assertTrue(frames.zipWithNext().all { (a, b) -> a.extent <= b.extent && b.extent <= 1f })
        assertEquals(0f, frames[66].focus, 0f)
        assertEquals(1f, frames[326].focus, 0f)
        assertEquals(ThrowFrame(1f, 1f, 1f), frames[543])
        assertEquals(frames[543], frames.last())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h844dp-mdpi")
class Part41UiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun accessibleControlsAtDoubleTextSize() {
        compose.runOnUiThread { compose.activity.setContent { AgroTheme(false) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                var selected by remember { mutableIntStateOf(2) }
                var query by remember { mutableStateOf("") }
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    PhaseGuide(1, 31)
                    SpeciesPicker(query, { query = it }, selected, { selected = it })
                }
            }
        } } }
        val flowering = compose.onNodeWithContentDescription("Fase berbunga, hari 31 sampai 55, sedang berjalan")
        flowering.assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Collapse))
        compose.onNodeWithContentDescription("Fase awal tanam, hari 0").performClick()
        flowering.assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Expand))
        val onion = compose.onNodeWithContentDescription("Bawang merah")
        // Scroll the vertical column via the caption, outside the horizontal pager.
        compose.onNodeWithText("Bawang merah").performScrollTo().assertIsDisplayed()
        onion.assertIsDisplayed().assertIsSelected()
        val chili = compose.onNodeWithContentDescription("Cabai")
        chili.performSemanticsAction(SemanticsActions.OnClick).assertIsSelected()
        onion.assertIsNotSelected()
        compose.onNode(hasSetTextAction()).performScrollTo().performTextInput("bawang")
        chili.assertIsNotSelected()
        onion.assertIsSelected()
        compose.onNodeWithText("Bawang merah").performScrollTo().assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextClearance()
        onion.assertIsSelected()
    }
}

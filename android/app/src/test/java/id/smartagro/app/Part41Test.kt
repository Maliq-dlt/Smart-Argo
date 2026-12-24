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

    @Test fun throwPassesThenRests() {
        val menu = MenuMotion()
        var top = 0f
        var wide = 0f
        var steps = 0
        while (menu.step(1f, 1f / 60) && steps < 300) { steps++; top = maxOf(top, menu.reach); wide = maxOf(wide, menu.extent) }
        assertTrue("rests, took $steps frames", steps in 30..200)
        assertTrue("edge peak $top", top in 1.08f..1.2f)
        assertTrue("size peak $wide", wide < 1.01f)
        assertEquals(1f, menu.reach, .01f)
        assertEquals(1f, menu.words, 0f)
        steps = 0
        while (menu.step(0f, 1f / 60) && steps < 300) steps++
        assertTrue("closes, took $steps frames", steps < 120)
        assertEquals(0f, menu.words, 0f)
        assertEquals(1f, menu.label, 0f)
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

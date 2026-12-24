package id.smartagro.app

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-mdpi")
class ActivityChoicesTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun open(): AgroViewModel {
        compose.onNodeWithText("Coba tanpa akun").performScrollTo().performClick()
        compose.onNodeWithText("Aktivitas").performClick()
        compose.waitForIdle()
        return ViewModelProvider(compose.activity)[AgroViewModel::class.java]
    }
    private fun pot(name: String) = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText(name)

    @Test fun aPotNarrowsTheNotesAndASecondTapShowsTheWholeGardenAgain() {
        val model = open()
        val target = compose.runOnIdle { model.state.units.last { it.id != model.state.selectedUnit?.id } }
        compose.runOnIdle { assertNull(model.state.activityPot) }
        compose.onNode(pot(target.name)).performSemanticsAction(SemanticsActions.OnClick)
        compose.onNode(pot(target.name)).assertIsSelected()
        compose.runOnIdle { assertEquals(target.id, model.state.activityPot); assertEquals(target.id, model.state.selectedUnit?.id) }
        compose.onNode(pot(target.name)).performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle { assertNull(model.state.activityPot) }
    }

    @Test fun graphsAlwaysBelongToOnePotAndShowItsThreeReadings() {
        val model = open()
        compose.onNodeWithText("Grafik").performSemanticsAction(SemanticsActions.OnClick)
        val target = compose.runOnIdle { model.state.units.last { it.id != model.state.selectedUnit?.id } }
        repeat(2) { compose.onNode(pot(target.name)).performSemanticsAction(SemanticsActions.OnClick) }
        compose.onNode(pot(target.name)).assertIsSelected()
        val list = compose.onNode(hasScrollToNodeAction() and hasAnyDescendant(hasText("Aktivitas") or hasClickAction()))
        for ((sensor, choice) in Sensor.entries.zip(listOf("Lembap", "Suhu", "pH"))) {
            val radio = hasText(choice) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
            list.performScrollToNode(radio)
            compose.onNode(radio).performSemanticsAction(SemanticsActions.OnClick)
            list.performScrollToNode(hasContentDescription("Geser jam ${lowerFirst(sensor.label)}"))
            compose.onNodeWithContentDescription("Geser jam ${lowerFirst(sensor.label)}").assertExists()
        }
    }

    @Config(sdk = [34], qualifiers = "w320dp-h640dp-mdpi")
    @Test fun largeTextKeepsTheActivityListAboveNagi() {
        compose.runOnIdle {
            val resources = compose.activity.resources
            val config = android.content.res.Configuration(resources.configuration).apply { fontScale = 2f }
            @Suppress("DEPRECATION")
            resources.updateConfiguration(config, resources.displayMetrics)
        }
        compose.activityRule.scenario.recreate()
        open()
        val viewport = compose.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("Grafik"))).fetchSemanticsNode().boundsInRoot
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        assertTrue("List ends above the bar and Nagi: $viewport in $screen", viewport.height > 0 && viewport.bottom <= screen.bottom - 138)
    }
}

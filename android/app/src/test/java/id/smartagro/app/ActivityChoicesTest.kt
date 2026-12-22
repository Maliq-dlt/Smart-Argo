package id.smartagro.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-mdpi")
class ActivityChoicesTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun changingPotThenFilteringAndClearingKeepsTheChosenPot() {
        compose.onNodeWithText("Coba tanpa akun").performScrollTo().performClick()
        compose.onNodeWithText("Aktivitas").performClick()
        val model = ViewModelProvider(compose.activity)[AgroViewModel::class.java]
        val target = compose.runOnIdle { model.state.units.last { it.id != model.state.selectedUnit?.id } }
        val choice = hasAnyAncestor(isPopup())
        val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab) and hasText(target.name)
        compose.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .performScrollToNode(tab)
        compose.onNode(tab).performSemanticsAction(SemanticsActions.OnClick)
        compose.onNode(tab).assertIsSelected()
        compose.runOnIdle { assertEquals(target.id, model.state.selectedUnit?.id) }
        compose.onNodeWithContentDescription("Filter sensor").performClick()
        compose.onNode(choice and hasText("Suhu tanah")).performClick()
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Suhu tanah")).assertExists()
        compose.onNodeWithContentDescription("Filter sensor").performClick()
        compose.onNode(choice and hasText("Suhu tanah")).assertIsSelected()
        compose.onNode(choice and hasText("Semua sensor")).performClick()
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Semua sensor")).assertExists()
        compose.runOnIdle { assertEquals(target.id, model.state.selectedUnit?.id) }
    }

    @Config(sdk = [34], qualifiers = "w320dp-h640dp-mdpi")
    @Test fun largeTextKeepsTheActivityListAboveNagiAndTheFilterReachable() {
        compose.runOnIdle {
            val resources = compose.activity.resources
            val config = android.content.res.Configuration(resources.configuration).apply { fontScale = 2f }
            @Suppress("DEPRECATION")
            resources.updateConfiguration(config, resources.displayMetrics)
        }
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Coba tanpa akun").performScrollTo().performClick()
        compose.onNodeWithText("Aktivitas").performClick()
        val filter = hasContentDescription("Filter sensor")
        val viewport = compose.onNode(hasScrollToIndexAction() and hasAnyDescendant(filter))
            .fetchSemanticsNode().boundsInRoot
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("List ends above the bar and Nagi: $viewport in $screen",
            viewport.height > 0 && viewport.bottom <= screen.bottom - 138)
        compose.onNode(filter).performScrollTo().performClick()
        compose.onNode(hasAnyAncestor(isPopup()) and hasText("Suhu tanah")).performScrollTo().performClick()
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Suhu tanah")).assertExists()
    }

    @Test fun weatherOpensFromTheStageAndClosesWithoutChangingPlants() {
        compose.onNodeWithText("Coba tanpa akun").performScrollTo().performClick()
        // The pot on the focus card.
        compose.onNodeWithText("Cabai halaman").performClick()
        compose.onNodeWithContentDescription("Cuaca:", substring = true).performClick()
        compose.onNodeWithText("Cuaca latihan untuk Cabai halaman.").assertIsDisplayed()
        compose.onNode(hasAnyAncestor(isPopup()) and hasText("Tutup")).performClick()
        compose.onNode(isPopup()).assertDoesNotExist()
        compose.onNodeWithText("Cabai halaman").assertIsDisplayed()
    }
}

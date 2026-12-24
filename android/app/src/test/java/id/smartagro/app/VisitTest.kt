package id.smartagro.app

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-mdpi")
class VisitTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    /** Scrolled out of the list and back, a part is made anew but does not build itself up again. */
    @Test fun scrollingBackDoesNotReplay() {
        val list = LazyListState()
        val built = mutableListOf<Boolean>()
        compose.runOnUiThread { compose.activity.setContent {
            CompositionLocalProvider(LocalVisit provides Visit(), LocalReducedMotion provides false) {
                LazyColumn(state = list) {
                    items(30) { i ->
                        if (i == 0) { val first = rememberFirst("Kendi"); LaunchedEffect(Unit) { built += first } }
                        Box(Modifier.fillMaxWidth().height(300.dp))
                    }
                }
            }
        } }
        compose.waitForIdle()
        compose.runOnIdle { runBlocking { list.scrollToItem(25) } }
        compose.waitForIdle()
        compose.runOnIdle { runBlocking { list.scrollToItem(0) } }
        compose.waitForIdle()
        assertEquals(listOf(true, false), built)
    }

    @Test fun replaysForAnotherChapterOrVersionOnly() {
        val visit = Visit()
        assertTrue(visit.first("Grafik", "lembap"))
        assertFalse(visit.first("Grafik", "lembap"))
        assertTrue(visit.first("Grafik", "suhu"))
        visit.turn()
        assertTrue(visit.first("Grafik", "suhu"))
        // Coming back from a page above: everything simply stands there.
        assertFalse(Visit(plays = false).first("Kendi"))
    }
}

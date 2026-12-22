package id.smartagro.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import java.util.regex.Pattern

class StartupProfile {
    @get:Rule val profile = BaselineProfileRule()

    @Test fun demo() = profile.collect(packageName = "id.smartagro.app", includeInStartupProfile = true) {
        fun find(selector: BySelector) = checkNotNull(device.wait(Until.findObject(selector), 10_000)) { selector.toString() }
        pressHome()
        startActivityAndWait()
        val demo = By.text("Coba tanpa akun")
        if (!device.wait(Until.hasObject(demo), 3_000)) {
            find(By.scrollable(true)).scroll(Direction.DOWN, 1f)
        }
        find(demo).click()
        find(By.text("Latihan"))
        device.waitForIdle()
        find(By.textContains("Data latihan")).click()
        // The pager lives on Rincian. Reopen the selected pot from its card after swiping.
        val stage = By.desc(Pattern.compile("(Gambar .*|Penampang pot).*"))
        val pot = find(stage)
        val before = pot.contentDescription
        pot.setGestureMargin(device.displayWidth / 8)
        pot.swipe(Direction.LEFT, .65f)
        check(device.wait(Until.gone(By.desc(before)), 5_000)) { "Pot tidak berpindah" }
        find(stage)
        device.pressBack()
        check(device.wait(Until.gone(stage), 5_000))
        find(By.textContains("Data latihan")).click()
        find(stage)
        device.pressBack()
        check(device.wait(Until.gone(stage), 5_000))
        find(By.text("Aktivitas")).click()
        device.waitForIdle()
        device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 4, 30)
        device.waitForIdle()
        find(By.text("Akun")).click()
        find(By.textContains("Masuk ke Tane"))
    }
}

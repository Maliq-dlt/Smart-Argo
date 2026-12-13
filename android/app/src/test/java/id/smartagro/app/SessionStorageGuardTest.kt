package id.smartagro.app

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.Instant
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Real SessionStore and AES-GCM, isolated files and disposable keys. No device keychain. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [WindowsAtomicFileShadow::class])
class SessionStorageGuardTest {
    @get:Rule val files = TemporaryFolder()
    private val context by lazy {
        object : ContextWrapper(ApplicationProvider.getApplicationContext<Context>()) {
            override fun getNoBackupFilesDir(): File = files.root
        }
    }
    private val primary = "https://garden.example.test"
    private val secondary = "https://other.example.test"
    private fun newKey() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val key = newKey()
    private val user = Session(
        "access-record-local", "refresh-record-local", Instant.now().epochSecond + 3600,
        "owner@example.test", "Kebun Atap"
    )

    private fun store(endpoint: String = primary, secret: SecretKey = key) =
        SessionStore(context, endpoint) { secret }

    private fun record() = files.root.listFiles()!!.single()

    @Test fun repeatedSavesUseFreshEncryptionAndLeaveNoReadableProfileOrToken() {
        store().save(user)
        val first = record().readBytes()
        store().save(user)
        val second = record().readBytes()
        assertFalse(first.contentEquals(second))
        for (bytes in listOf(first, second)) {
            val text = bytes.toString(Charsets.ISO_8859_1)
            for (field in listOf(user.accessToken, user.refreshToken, user.email, user.displayName)) {
                assertFalse(text.contains(field))
            }
        }
        assertEquals(user, store().read())
    }

    @Test fun clearingOneEndpointLeavesTheOtherIntactEvenWithASharedKey() {
        val other = user.copy(email = "second@example.test", accessToken = "second-local")
        store().save(user)
        assertNull(store(secondary).read())
        store(secondary).save(other)
        assertEquals(user, store("$primary/").read())
        store("$primary/").clear()
        assertNull(store().read())
        assertEquals(other, store(secondary).read())
    }

    @Test fun keyReplacementDiscardsUnreadableStateAndAllowsAFreshSession() {
        store().save(user)
        val replacement = newKey()
        assertNull(store(secret = replacement).read())
        assertNull(store().read())
        val fresh = user.copy(refreshToken = "fresh-local")
        store(secret = replacement).save(fresh)
        assertEquals(fresh, store(secret = replacement).read())
    }

    @Test fun incompleteOrDamagedEncryptedRecordsAreRemovedBeforeTheNextRead() {
        for (damage in listOf("truncated", "invalid-tag", "oversized")) {
            store().save(user)
            val file = record()
            val bytes = file.readBytes()
            file.writeBytes(when (damage) {
                "truncated" -> bytes.copyOf(12)
                "invalid-tag" -> bytes.apply { this[lastIndex] = (last().toInt() xor 1).toByte() }
                else -> ByteArray(32_769)
            })
            assertNull(damage, store().read())
            assertFalse(damage, file.exists())
            assertNull(damage, store().read())
        }
    }

    @Test fun failedKeyLookupDuringSaveDoesNotReplaceTheLastCompleteRecord() {
        store().save(user)
        val unavailable = SessionStore(context, primary) { error("Key unavailable in test") }
        assertThrows(IllegalStateException::class.java) {
            unavailable.save(user.copy(email = "other@example.test"))
        }
        assertEquals(user, store().read())
    }

    @Test fun completingOneReservationDoesNotConsumeAnotherOwnersOrEnvironmentsRetry() {
        val item = "garden-item"
        val other = "next@example.test"
        val a = store().rewardRequest(user.email, item)
        val b = store().rewardRequest(other, item)
        val c = store(secondary).rewardRequest(user.email, item)
        assertEquals(3, setOf(a, b, c).size)
        store().finishRewardRequest(user.email, item)
        assertEquals(b, store().rewardRequest(other, item))
        assertEquals(c, store(secondary).rewardRequest(user.email, item))
        assertNotEquals(a, store().rewardRequest(user.email, item))
    }
}

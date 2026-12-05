package app.scannerx

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.scannerx.update.ApkCheck
import app.scannerx.update.Updater
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class UpdaterVerifyTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun rejectsAnApkThatIsNotNewer() {
        // 已安装的自身：包名与签名都对，但版本号没有更高。
        assertEquals(ApkCheck.NOT_NEWER, Updater.verify(context, File(context.packageCodePath)))
    }

    @Test
    fun rejectsAnotherPackage() {
        val other = InstrumentationRegistry.getInstrumentation().context.packageCodePath
        assertEquals(ApkCheck.WRONG_PACKAGE, Updater.verify(context, File(other)))
    }

    @Test
    fun rejectsGarbage() {
        val file = File(context.cacheDir, "garbage.apk").apply { writeText("not an apk") }
        assertEquals(ApkCheck.UNREADABLE, Updater.verify(context, file))
        file.delete()
    }
}

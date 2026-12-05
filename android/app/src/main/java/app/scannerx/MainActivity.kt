package app.scannerx

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.scannerx.ui.ScannerXRoot
import app.scannerx.ui.theme.ScannerXTheme
import app.scannerx.update.Release
import app.scannerx.update.UpdateState
import app.scannerx.update.Updater
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val updater = (application as ScannerXApp).updater
        if (savedInstanceState == null) {
            if (BuildConfig.DEMO_HOOKS) demoHooks(updater) else updater.checkOnLaunch()
        }
        setContent {
            ScannerXTheme {
                ScannerXRoot()
            }
        }
    }

    /**
     * 仅调试构建与带 `-Pscannerx.demo=true` 的构建（用于截图和验证安装流程），正式发布包里不存在：
     * `--ez seed true` 生成示例文档；`--es demoUpdate 0.2.0` 显示更新对话框；
     * `--es installApk <文件名>` 对本机的安装包走一遍校验与安装。
     */
    private fun demoHooks(updater: Updater) {
        if (intent.getBooleanExtra("seed", false)) {
            repository.scope.launch { SampleSeeder.seed(applicationContext) }
        }
        intent.getStringExtra("demoUpdate")?.let { version ->
            updater.state.value = UpdateState.Available(Release(version, getString(R.string.demo_update_notes), null, null, 31_400_000))
        }
        // 文件名相对于应用的外部文件目录（Android/data/app.scannerx/files）。
        val source = File(getExternalFilesDir(null), intent.getStringExtra("installApk") ?: return)
        if (!source.isFile) return
        repository.scope.launch {
            val copy = File(cacheDir, "update").apply { mkdirs() }.resolve("local.apk")
            source.copyTo(copy, overwrite = true)
            updater.installVerified(copy)
        }
    }
}

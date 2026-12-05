package app.scannerx.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import app.scannerx.BuildConfig
import app.scannerx.R
import app.scannerx.ScannerXApp
import app.scannerx.data.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlin.coroutines.coroutineContext

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data object CheckFailed : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val percent: Int) : UpdateState
    data object Verifying : UpdateState
    /** 安装包已下载并通过校验，等用户在系统设置里允许本应用安装更新。 */
    data class NeedsPermission(val file: File) : UpdateState
    data object Installing : UpdateState
    class Failed(@StringRes val message: Int, vararg val args: Any, val release: Release? = null) : UpdateState
}

enum class ApkCheck { OK, UNREADABLE, WRONG_PACKAGE, NOT_NEWER, WRONG_SIGNER }

/**
 * 应用内更新：向 GitHub Releases 查询最新版本，下载安装包、校验后交给系统安装器。
 * 这是整个应用里唯一访问网络的地方；它只发出两类请求（查询版本、下载安装包），
 * 不携带任何文档内容或设备信息。
 */
class Updater(private val context: Context, private val settings: SettingsStore, private val scope: CoroutineScope) {
    val state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    private var job: Job? = null

    /** 正在进行的安装会话；取消后置空，迟到的回调据此忽略。 */
    @Volatile private var sessionId: Int? = null

    /** 系统安装器要求用户确认、但应用当时不在前台而没能弹出的确认界面；回到前台时补上。 */
    @Volatile private var pendingConfirm: Intent? = null
    @Volatile private var foreground = false
    private val directory = File(context.cacheDir, "update")

    /** 启动时的自动检查：设置里打开，且距上次检查超过 24 小时才联网；失败不打扰用户。 */
    fun checkOnLaunch() {
        if (state.value != UpdateState.Idle) return
        scope.launch {
            directory.deleteRecursively()
            if (!settings.flow.first().autoUpdate) return@launch
            if (System.currentTimeMillis() - settings.lastUpdateCheck() < CHECK_INTERVAL) return@launch
            check(manual = false)
        }
    }

    fun checkNow() {
        if (state.value == UpdateState.Checking) return
        scope.launch { check(manual = true) }
    }

    private suspend fun check(manual: Boolean) {
        if (manual) state.value = UpdateState.Checking
        val release = try {
            withContext(Dispatchers.IO) { fetchLatest() }
        } catch (e: Exception) {
            if (manual) state.value = UpdateState.CheckFailed
            return
        }
        settings.setLastUpdateCheck(System.currentTimeMillis())
        val newer = release != null && Versions.isNewer(release.version, BuildConfig.VERSION_NAME)
        state.value = when {
            release != null && newer && (manual || release.version != settings.skippedVersion()) -> UpdateState.Available(release)
            manual -> UpdateState.UpToDate
            else -> UpdateState.Idle
        }
    }

    /** 没有任何发布版本时（404）返回 null。 */
    private fun fetchLatest(): Release? {
        val connection = URL(LATEST_RELEASE).openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "ScannerX-Android")
            return when (val code = connection.responseCode) {
                200 -> Release.parse(connection.inputStream.bufferedReader().use { it.readText() })
                404 -> null
                else -> throw java.io.IOException("HTTP $code")
            }
        } finally {
            connection.disconnect()
        }
    }

    /** 关闭对话框或取消：停掉下载，放弃安装会话，删掉还没用上的安装包。 */
    fun dismiss() {
        job?.cancel()
        job = null
        (state.value as? UpdateState.NeedsPermission)?.file?.delete()
        pendingConfirm = null
        sessionId?.let { id ->
            sessionId = null
            runCatching { context.packageManager.packageInstaller.abandonSession(id) }
        }
        state.value = UpdateState.Idle
    }

    /** 界面回到前台：补弹没能弹出的确认界面，或在拿到安装权限后继续安装。 */
    fun onResume() {
        foreground = true
        launchConfirm()
        resumeInstall()
    }

    fun onPause() {
        foreground = false
    }

    internal fun onUserActionRequired(session: Int, confirm: Intent) {
        if (session != sessionId) return
        pendingConfirm = confirm
        // 后台拉起界面会被系统丢弃且不报错，所以只在前台时启动，否则留到 onResume。
        if (foreground) launchConfirm()
    }

    private fun launchConfirm() {
        val confirm = pendingConfirm ?: return
        pendingConfirm = null
        try {
            context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            dismiss()
            state.value = UpdateState.Failed(R.string.update_error_install, e.message ?: e.javaClass.simpleName)
        }
    }

    fun skip(release: Release) {
        scope.launch { settings.setSkippedVersion(release.version) }
        state.value = UpdateState.Idle
    }

    /** 下载 → 校验 → 安装。任何一步失败都会清掉已下载的文件并给出原因。 */
    fun update(release: Release) {
        val url = release.apkUrl
        if (url == null) {
            state.value = UpdateState.Failed(R.string.update_error_no_apk)
            return
        }
        job?.cancel()
        job = scope.launch {
            val file = File(directory.apply { deleteRecursively(); mkdirs() }, "ScannerX-${release.version}.apk")
            try {
                state.value = UpdateState.Downloading(release, 0)
                withContext(Dispatchers.IO) { download(url, release.apkSize, file) { state.value = UpdateState.Downloading(release, it) } }
            } catch (e: CancellationException) {
                file.delete()
                throw e
            } catch (e: Exception) {
                file.delete()
                state.value = UpdateState.Failed(R.string.update_error_download, release = release)
                return@launch
            }
            installVerified(file)
        }
    }

    /** 校验一个已经在本机的安装包并安装；应用内更新和演示入口共用。 */
    suspend fun installVerified(file: File) {
        state.value = UpdateState.Verifying
        val check = withContext(Dispatchers.IO) { verify(context, file) }
        if (check != ApkCheck.OK) {
            file.delete()
            state.value = UpdateState.Failed(R.string.update_error_verify)
            return
        }
        if (!context.packageManager.canRequestPackageInstalls()) {
            state.value = UpdateState.NeedsPermission(file)
            return
        }
        install(file)
    }

    /** 用户从系统设置返回后：权限已给就继续安装。先同步改状态，连续两次回到前台也只会安装一次。 */
    private fun resumeInstall() {
        val pending = state.value as? UpdateState.NeedsPermission ?: return
        if (!context.packageManager.canRequestPackageInstalls()) return
        state.value = UpdateState.Installing
        job = scope.launch { install(pending.file) }
    }

    private suspend fun download(url: String, expectedSize: Long, target: File, onProgress: (Int) -> Unit) {
        val connection = URL(url).openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("Accept", "application/octet-stream")
            connection.setRequestProperty("User-Agent", "ScannerX-Android")
            if (connection.responseCode != 200) throw java.io.IOException("HTTP ${connection.responseCode}")
            // 跳转后仍必须是 HTTPS。
            if (connection.url.protocol != "https") throw java.io.IOException("insecure redirect")
            val total = connection.contentLengthLong.takeIf { it > 0 } ?: expectedSize
            connection.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    var shown = -1
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (done > MAX_APK_BYTES) throw java.io.IOException("too large")
                        val percent = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
                        if (percent != shown) {
                            shown = percent
                            onProgress(percent)
                        }
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun install(file: File) {
        state.value = UpdateState.Installing
        val installer = context.packageManager.packageInstaller
        var created: Int? = null
        try {
            withContext(Dispatchers.IO) {
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(context.packageName)
                    setSize(file.length())
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                val id = installer.createSession(params)
                created = id
                sessionId = id
                installer.openSession(id).use { session ->
                    session.openWrite("base.apk", 0, file.length()).use { output ->
                        file.inputStream().use { it.copyTo(output, 256 * 1024) }
                        session.fsync(output)
                    }
                    val callback = PendingIntent.getBroadcast(
                        context,
                        id,
                        Intent(context, InstallReceiver::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                    )
                    session.commit(callback.intentSender)
                }
            }
        } catch (e: Exception) {
            // 写入或提交失败：会话不能留在系统里。用户主动取消时（sessionId 已被 dismiss 置空）不再报错。
            val cancelled = e is CancellationException || sessionId != created
            created?.let { id ->
                if (sessionId == id) sessionId = null
                runCatching { installer.abandonSession(id) }
            }
            if (e is CancellationException) throw e
            if (!cancelled) state.value = UpdateState.Failed(R.string.update_error_install, e.message ?: e.javaClass.simpleName)
        } finally {
            // 会话里已经有一份完整拷贝，缓存里的可以删了。
            file.delete()
        }
    }

    internal fun onInstallResult(session: Int, status: Int, message: String?) {
        // 已取消或已被新会话取代的回调不再改动界面。
        if (session != sessionId) return
        sessionId = null
        pendingConfirm = null
        state.value = when (status) {
            PackageInstaller.STATUS_SUCCESS -> UpdateState.Idle
            PackageInstaller.STATUS_FAILURE_ABORTED -> UpdateState.Failed(R.string.update_error_install_cancelled)
            else -> UpdateState.Failed(R.string.update_error_install, message ?: status.toString())
        }
    }

    companion object {
        const val LATEST_RELEASE = "https://api.github.com/repos/amemiya02/ScannerX/releases/latest"
        private const val CHECK_INTERVAL = 24L * 60 * 60 * 1000
        private const val MAX_APK_BYTES = 300L * 1024 * 1024

        /**
         * 安装前的校验：必须是本应用的包、版本号更高、签名证书与已安装的一致。
         * 系统安装器也会拒绝签名不符的更新，这里提前拦下并给出明确提示。
         */
        fun verify(context: Context, file: File): ApkCheck {
            val manager = context.packageManager
            val archive = archiveInfo(manager, file) ?: return ApkCheck.UNREADABLE
            if (archive.packageName != context.packageName) return ApkCheck.WRONG_PACKAGE
            val installed = manager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            if (archive.longVersionCode <= installed.longVersionCode) return ApkCheck.NOT_NEWER
            val expected = signers(installed)
            val actual = signers(archive)
            return if (expected.isNotEmpty() && expected == actual) ApkCheck.OK else ApkCheck.WRONG_SIGNER
        }

        @Suppress("DEPRECATION")
        private fun archiveInfo(manager: PackageManager, file: File): PackageInfo? {
            val info = manager.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNING_CERTIFICATES) ?: return null
            if (info.signingInfo != null) return info
            // 个别系统版本对安装包文件不返回 signingInfo，退回旧字段。
            return manager.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNATURES)
        }

        /** 签名证书的 SHA-256 集合。 */
        @Suppress("DEPRECATION")
        private fun signers(info: PackageInfo): Set<String> {
            val signatures = info.signingInfo?.apkContentsSigners ?: info.signatures ?: return emptySet()
            return signatures.map { signature ->
                MessageDigest.getInstance("SHA-256").digest(signature.toByteArray()).joinToString("") { "%02x".format(it) }
            }.toSet()
        }
    }
}

/** 接收系统安装器的回调：需要用户确认时把确认界面交给 [Updater]（前台立即弹出，后台则等回到前台），结果也交还给它。 */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updater = (context.applicationContext as ScannerXApp).updater
        val session = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            if (confirm != null) updater.onUserActionRequired(session, confirm)
            else updater.onInstallResult(session, PackageInstaller.STATUS_FAILURE, null)
            return
        }
        updater.onInstallResult(session, status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
    }
}

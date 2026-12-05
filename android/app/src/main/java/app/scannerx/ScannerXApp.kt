package app.scannerx

import android.app.Application
import android.content.Context
import androidx.room.Room
import app.scannerx.data.PageStore
import app.scannerx.data.Repository
import app.scannerx.data.ScanDatabase
import app.scannerx.data.SettingsStore
import app.scannerx.data.Workspace
import app.scannerx.update.Updater
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.request.crossfade
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

class ScannerXApp : Application(), SingletonImageLoader.Factory {
    val repository: Repository by lazy {
        val database = Room.databaseBuilder(this, ScanDatabase::class.java, "scannerx.db").build()
        Repository(this, database.dao(), PageStore(File(filesDir, "pages")), Workspace(this), SettingsStore(this))
    }

    val updater: Updater by lazy { Updater(this, repository.settings, repository.scope) }

    override fun onCreate() {
        super.onCreate()
        repository.scope.launch(Dispatchers.IO) { repository.workspace.purge() }
    }

    /** 缩略图按视图尺寸解码，内存缓存上限为可用堆的 20%；全部是本地文件，不需要磁盘缓存。 */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.20).build() }
            .diskCache(null)
            .crossfade(120)
            .build()
}

val Context.repository: Repository get() = (applicationContext as ScannerXApp).repository

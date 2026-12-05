package app.scannerx.ui.settings

import androidx.compose.ui.res.stringResource
import app.scannerx.R
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.scannerx.BuildConfig
import app.scannerx.ScannerXApp
import app.scannerx.update.UpdateState
import androidx.compose.foundation.clickable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import app.scannerx.data.ExportQuality
import app.scannerx.data.PageFilter
import app.scannerx.data.Settings
import app.scannerx.repository
import app.scannerx.ui.common.CardSurface
import app.scannerx.ui.common.SectionLabel
import app.scannerx.ui.common.formatBytes
import app.scannerx.ui.document.Segments
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val repository = LocalContext.current.repository
    val scope = rememberCoroutineScope()
    val settings by repository.settings.flow.collectAsStateWithLifecycle(initialValue = Settings())
    val storage by produceState<Long?>(null) { value = withContext(Dispatchers.IO) { repository.store.totalSize() } }
    fun update(next: Settings) = scope.launch { repository.settings.update(next) }
    val updater = (LocalContext.current.applicationContext as ScannerXApp).updater
    val updateState by updater.state.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background, scrolledContainerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 4.dp, bottom = 32.dp)) {
            SectionLabel(stringResource(R.string.settings_import_filter))
            Segments(PageFilter.entries, settings.importFilter, { it.title }) { update(settings.copy(importFilter = it)) }

            Spacer(Modifier.height(24.dp))
            SectionLabel(stringResource(R.string.settings_export_quality))
            Segments(ExportQuality.entries, settings.exportQuality, { it.title }) { update(settings.copy(exportQuality = it)) }

            Spacer(Modifier.height(24.dp))
            SectionLabel(stringResource(R.string.settings_ocr))
            CardSurface(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_auto_ocr), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.settings_auto_ocr_summary), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(settings.autoOcr, { update(settings.copy(autoOcr = it)) })
                }
            }

            Spacer(Modifier.height(24.dp))
            SectionLabel(stringResource(R.string.settings_storage))
            CardSurface(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_storage_used), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text(storage?.let(::formatBytes) ?: "…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Spacer(Modifier.height(24.dp))
            SectionLabel(stringResource(R.string.settings_updates))
            CardSurface(Modifier.fillMaxWidth()) {
                Column {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.settings_auto_update), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(R.string.settings_auto_update_summary), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(settings.autoUpdate, { update(settings.copy(autoUpdate = it)) })
                    }
                    HorizontalDivider(Modifier.padding(start = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = updateState != UpdateState.Checking, onClick = updater::checkNow).padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.settings_check_update), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                            val failed = updateState == UpdateState.CheckFailed
                            Text(
                                when (val current = updateState) {
                                    UpdateState.Checking -> stringResource(R.string.update_checking)
                                    UpdateState.UpToDate -> stringResource(R.string.update_up_to_date)
                                    UpdateState.CheckFailed -> stringResource(R.string.update_check_failed)
                                    is UpdateState.Available -> stringResource(R.string.update_available_summary, current.release.version)
                                    else -> stringResource(R.string.settings_version, BuildConfig.VERSION_NAME)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (updateState == UpdateState.Checking) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
            SectionLabel(stringResource(R.string.settings_privacy))
            CardSurface(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp)) {
                    Icon(Icons.Outlined.Lock, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        stringResource(R.string.settings_privacy_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(28.dp))
            Text(
                "ScannerX ${BuildConfig.VERSION_NAME}",
                Modifier.fillMaxWidth().padding(start = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

package app.scannerx.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.scannerx.BuildConfig
import app.scannerx.R
import app.scannerx.ScannerXApp
import app.scannerx.data.ExportQuality
import app.scannerx.data.PageFilter
import app.scannerx.data.Settings
import app.scannerx.repository
import app.scannerx.ui.common.CardSurface
import app.scannerx.ui.common.SectionLabel
import app.scannerx.ui.common.formatBytes
import app.scannerx.ui.document.Segments
import app.scannerx.update.UpdateState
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
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 40.dp)) {
            SectionLabel(stringResource(R.string.settings_import_filter))
            Segments(PageFilter.entries, settings.importFilter, { it.title }) { update(settings.copy(importFilter = it)) }

            Spacer(Modifier.height(24.dp))
            SectionLabel(stringResource(R.string.settings_export_quality))
            Segments(ExportQuality.entries, settings.exportQuality, { it.title }) { update(settings.copy(exportQuality = it)) }

            Spacer(Modifier.height(28.dp))
            CardSurface(Modifier.fillMaxWidth()) {
                Column {
                    SettingRow(stringResource(R.string.settings_auto_ocr), onClick = { update(settings.copy(autoOcr = !settings.autoOcr)) }) {
                        Switch(settings.autoOcr, { update(settings.copy(autoOcr = it)) })
                    }
                    Divider()
                    SettingRow(stringResource(R.string.settings_storage_used)) {
                        Value(storage?.let(::formatBytes) ?: "…")
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            CardSurface(Modifier.fillMaxWidth()) {
                Column {
                    SettingRow(stringResource(R.string.settings_auto_update), onClick = { update(settings.copy(autoUpdate = !settings.autoUpdate)) }) {
                        Switch(settings.autoUpdate, { update(settings.copy(autoUpdate = it)) })
                    }
                    Divider()
                    val status = when (val current = updateState) {
                        UpdateState.UpToDate -> stringResource(R.string.update_up_to_date)
                        UpdateState.CheckFailed -> stringResource(R.string.update_check_failed)
                        is UpdateState.Available -> stringResource(R.string.update_available_summary, current.release.version)
                        else -> null
                    }
                    SettingRow(
                        stringResource(R.string.settings_check_update),
                        status = status,
                        statusIsError = updateState == UpdateState.CheckFailed,
                        onClick = if (updateState != UpdateState.Checking) updater::checkNow else null,
                    ) {
                        if (updateState == UpdateState.Checking) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Value(BuildConfig.VERSION_NAME)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingRow(
    title: String,
    status: String? = null,
    statusIsError: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (status != null) {
                Text(
                    status,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (statusIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        trailing()
    }
}

@Composable
private fun Value(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Divider() {
    Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(MaterialTheme.colorScheme.outlineVariant))
}

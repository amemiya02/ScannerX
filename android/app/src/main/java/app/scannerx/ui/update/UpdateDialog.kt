package app.scannerx.ui.update

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.scannerx.R
import app.scannerx.ScannerXApp
import app.scannerx.ui.common.formatBytes
import app.scannerx.update.UpdateState
import app.scannerx.update.Updater

/** 应用内更新的对话框：有新版本、下载、校验、安装和失败都在这里呈现。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateDialog() {
    val context = LocalContext.current
    val updater: Updater = (context.applicationContext as ScannerXApp).updater
    val state by updater.state.collectAsStateWithLifecycle()

    // 回到前台时：从“允许安装应用”的系统设置返回后继续安装，或补弹后台时没能弹出的系统确认界面。
    LifecycleResumeEffect(Unit) {
        updater.onResume()
        onPauseOrDispose { updater.onPause() }
    }

    val current = state
    if (current is UpdateState.Idle || current is UpdateState.Checking || current is UpdateState.UpToDate || current is UpdateState.CheckFailed) return

    BasicAlertDialog(onDismissRequest = { if (current is UpdateState.Available || current is UpdateState.Failed) updater.dismiss() }) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLowest, tonalElevation = 0.dp) {
            Column(Modifier.padding(start = 24.dp, top = 24.dp, end = 24.dp, bottom = 16.dp)) {
                when (current) {
                    is UpdateState.Available -> {
                        val release = current.release
                        Header(stringResource(R.string.update_available_title))
                        Text(
                            if (release.apkSize > 0) stringResource(R.string.update_version_line, release.version, formatBytes(release.apkSize)) else "ScannerX ${release.version}",
                            Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(16.dp))
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                            Box(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()).padding(14.dp)) {
                                Text(release.notes.ifBlank { stringResource(R.string.update_no_notes) }, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                        Button(onClick = { updater.update(release) }, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                            Text(stringResource(R.string.update_action))
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { updater.skip(release) }) { Text(stringResource(R.string.update_skip), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            TextButton(onClick = updater::dismiss) { Text(stringResource(R.string.update_later)) }
                        }
                    }
                    is UpdateState.Downloading -> {
                        Header(stringResource(R.string.update_downloading, current.percent))
                        Spacer(Modifier.height(20.dp))
                        LinearProgressIndicator(progress = { current.percent / 100f }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(12.dp))
                        TextButton(onClick = updater::dismiss, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.action_cancel)) }
                    }
                    is UpdateState.Verifying, is UpdateState.Installing -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
                            Spacer(Modifier.width(16.dp))
                            Text(
                                stringResource(if (current is UpdateState.Verifying) R.string.update_verifying else R.string.update_installing),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        if (current is UpdateState.Installing) {
                            Spacer(Modifier.height(12.dp))
                            TextButton(onClick = updater::dismiss, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.action_cancel)) }
                        }
                    }
                    is UpdateState.NeedsPermission -> {
                        Header(stringResource(R.string.update_permission_title))
                        Text(stringResource(R.string.update_permission_message), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(20.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = updater::dismiss) { Text(stringResource(R.string.action_cancel)) }
                            Spacer(Modifier.width(8.dp))
                            Button(onClick = {
                                val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                                runCatching { context.startActivity(intent) }
                            }) { Text(stringResource(R.string.update_permission_action)) }
                        }
                    }
                    is UpdateState.Failed -> {
                        Text(stringResource(R.string.update_failed_title), style = MaterialTheme.typography.titleLarge)
                        Text(stringResource(current.message, *current.args), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(20.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = updater::dismiss) { Text(stringResource(R.string.action_close)) }
                            current.release?.let { release ->
                                Spacer(Modifier.width(8.dp))
                                Button(onClick = { updater.update(release) }) { Text(stringResource(R.string.action_retry)) }
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun Header(title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.SystemUpdateAlt, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.width(14.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
    }
}

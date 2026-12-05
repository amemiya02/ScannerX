package app.scannerx.ui.document

import androidx.compose.ui.res.stringResource
import app.scannerx.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.scannerx.repository
import app.scannerx.ui.common.CardSurface
import app.scannerx.ui.common.copyText
import app.scannerx.ui.common.shareText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextScreen(documentId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val repository = context.repository
    val document by remember(documentId) { repository.document(documentId) }.collectAsStateWithLifecycle(initialValue = null)
    val recognizing by repository.recognizing.collectAsStateWithLifecycle()
    val busy = documentId in recognizing
    val fullText = document?.fullText.orEmpty()

    // 进入时补识别尚未处理的页面。
    LaunchedEffect(documentId) { repository.recognize(documentId) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.text_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) } },
                actions = {
                    IconButton(onClick = { repository.recognize(documentId, force = true) }, enabled = !busy) { Icon(Icons.Outlined.Refresh, stringResource(R.string.text_rerecognize)) }
                    IconButton(onClick = { context.copyText(fullText) }, enabled = fullText.isNotBlank()) { Icon(Icons.Outlined.ContentCopy, stringResource(R.string.text_copy_all)) }
                    IconButton(onClick = { context.shareText(fullText) }, enabled = fullText.isNotBlank()) { Icon(Icons.Outlined.Share, stringResource(R.string.action_share)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background, scrolledContainerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                itemsIndexed(document?.ordered.orEmpty(), key = { _, page -> page.id }) { index, page ->
                    CardSurface(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(18.dp)) {
                            Text(stringResource(R.string.text_page_number, index + 1), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            val text = page.text
                            when {
                                text == null -> Text(
                                    if (busy) stringResource(R.string.ocr_running) else stringResource(R.string.ocr_pending),
                                    Modifier.padding(top = 10.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                text.isBlank() -> Text(stringResource(R.string.ocr_empty), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                else -> SelectionContainer {
                                    Text(text, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyLarge.copy(lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.15f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

package app.scannerx.ui.document

import androidx.compose.ui.res.stringResource
import app.scannerx.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.TextSnippet
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.scannerx.data.PageEntity
import app.scannerx.data.PageFilter
import app.scannerx.imaging.PageRenderer
import app.scannerx.repository
import app.scannerx.ui.common.PageImage
import app.scannerx.ui.common.Zoomable
import app.scannerx.ui.common.copyText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageScreen(documentId: String, initialPageId: String, onBack: () -> Unit, onCrop: (String) -> Unit) {
    val context = LocalContext.current
    val repository = context.repository
    val scope = rememberCoroutineScope()
    val document by remember(documentId) { repository.document(documentId) }.collectAsStateWithLifecycle(initialValue = null)
    val pages = document?.ordered.orEmpty()
    val recognizing by repository.recognizing.collectAsStateWithLifecycle()

    val pagerState = rememberPagerState { pages.size }
    var positioned by remember { mutableStateOf(false) }
    LaunchedEffect(pages.size) {
        if (!positioned && pages.isNotEmpty()) {
            pagerState.scrollToPage(pages.indexOfFirst { it.id == initialPageId }.coerceAtLeast(0))
            positioned = true
        }
    }
    val current = pages.getOrNull(pagerState.currentPage)

    var showFilters by remember { mutableStateOf(false) }
    var showText by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    fun edit(page: PageEntity, turns: Int = page.quarterTurns, filter: PageFilter = page.pageFilter) {
        repository.scope.launch { repository.busy(R.string.progress_processing) { repository.updatePage(page.id, page.pageQuad, turns, filter) } }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        topBar = {
            TopAppBar(
                title = { if (pages.isNotEmpty()) Text(stringResource(R.string.page_position, pagerState.currentPage + 1, pages.size), style = MaterialTheme.typography.titleMedium) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)) {
                Column(Modifier.navigationBarsPadding()) {
                    AnimatedVisibility(showFilters && current != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                        current?.let { page -> FilterStrip(page) { filter -> if (filter != page.pageFilter) edit(page, filter = filter) } }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        ToolButton(Icons.Rounded.Crop, stringResource(R.string.page_crop), enabled = current != null) { current?.let { onCrop(it.id) } }
                        ToolButton(Icons.Rounded.AutoFixHigh, stringResource(R.string.page_filter), enabled = current != null, active = showFilters) { showFilters = !showFilters }
                        ToolButton(Icons.AutoMirrored.Rounded.RotateRight, stringResource(R.string.page_rotate), enabled = current != null) { current?.let { edit(it, turns = it.quarterTurns + 1) } }
                        ToolButton(Icons.Outlined.TextSnippet, stringResource(R.string.page_text), enabled = current != null) { showText = true }
                        ToolButton(Icons.Outlined.Delete, stringResource(R.string.action_delete), enabled = current != null) { deleting = true }
                    }
                }
            }
        },
    ) { padding ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize().padding(padding),
            // 列表刷新的瞬间索引可能已失效，取不到时退回用索引作键。
            key = { pages.getOrNull(it)?.id ?: it },
            pageSpacing = 16.dp,
            beyondViewportPageCount = 1,
        ) { index ->
            pages.getOrNull(index)?.let { page ->
                Zoomable(Modifier.fillMaxSize()) {
                    PageImage(page, Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp))
                }
            }
        }
    }

    if (showText && current != null) {
        ModalBottomSheet(onDismissRequest = { showText = false }, containerColor = MaterialTheme.colorScheme.background) {
            Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 28.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.page_text_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                    if (!current.text.isNullOrBlank()) {
                        IconButton(onClick = { context.copyText(current.text) }) { Icon(Icons.Outlined.ContentCopy, stringResource(R.string.action_copy)) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                val text = current.text
                when {
                    text == null && documentId in recognizing -> Text(stringResource(R.string.ocr_running), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    text == null -> TextButton(onClick = { repository.recognize(documentId) }) { Text(stringResource(R.string.ocr_start)) }
                    text.isBlank() -> Text(stringResource(R.string.ocr_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> SelectionContainer(Modifier.verticalScroll(rememberScrollState())) { Text(text, style = MaterialTheme.typography.bodyLarge) }
                }
            }
        }
    }
    if (deleting && current != null) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.page_delete_title)) },
            text = { Text(stringResource(R.string.page_delete_message)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    val last = pages.size == 1
                    scope.launch {
                        repository.deletePage(current.id)
                        if (last) onBack()
                    }
                }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun ToolButton(icon: ImageVector, label: String, enabled: Boolean, active: Boolean = false, onClick: () -> Unit) {
    val tint = when {
        !enabled -> MaterialTheme.colorScheme.outline
        active -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Column(
        Modifier
            .clip(MaterialTheme.shapes.medium)
            .background(if (active) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label, Modifier.size(24.dp), tint = tint)
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = tint)
    }
}

/** 四种滤镜的实时小样：在后台用缩小后的原图渲染一次。 */
@Composable
private fun FilterStrip(page: PageEntity, onSelect: (PageFilter) -> Unit) {
    val context = LocalContext.current
    val previews by produceState<Map<PageFilter, ImageBitmap>>(emptyMap(), page.id, page.quad, page.quarterTurns) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                val source = PageRenderer.decode(context.repository.store.source(page), 360)
                PageFilter.entries.associateWith { PageRenderer.render(source, page.pageQuad, page.quarterTurns, it).asImageBitmap() }
            }.getOrDefault(emptyMap())
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        PageFilter.entries.forEach { filter ->
            val selected = filter == page.pageFilter
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clip(MaterialTheme.shapes.small).clickable { onSelect(filter) }.padding(4.dp)) {
                Box(
                    Modifier
                        .size(width = 60.dp, height = 78.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .border(
                            if (selected) 2.dp else 1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(10.dp),
                        ),
                ) {
                    previews[filter]?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(filter.title),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

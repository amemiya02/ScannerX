package app.scannerx.ui.document

import androidx.compose.ui.res.stringResource
import app.scannerx.ui.common.userMessage
import androidx.annotation.StringRes
import app.scannerx.R
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.TextSnippet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.scannerx.data.ExportQuality
import app.scannerx.data.PageEntity
import app.scannerx.data.Settings
import app.scannerx.pdf.PageSize
import app.scannerx.repository
import app.scannerx.ui.common.EmptyState
import app.scannerx.ui.common.PageImage
import app.scannerx.ui.common.Paper
import app.scannerx.ui.common.SectionLabel
import app.scannerx.ui.common.rememberImportActions
import app.scannerx.ui.common.shareFiles
import app.scannerx.ui.common.toast
import app.scannerx.ui.library.RenameDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentScreen(documentId: String, onBack: () -> Unit, onOpenPage: (String) -> Unit, onOpenText: () -> Unit) {
    val context = LocalContext.current
    val repository = context.repository
    val scope = rememberCoroutineScope()
    val document by remember(documentId) { repository.document(documentId) }.collectAsStateWithLifecycle(initialValue = null)
    val actions = rememberImportActions(documentId) { }

    var menu by remember { mutableStateOf(false) }
    var addMenu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }

    // 拖拽过程中用本地列表即时响应，松手后再写回数据库。
    var pages by remember { mutableStateOf(emptyList<PageEntity>()) }
    LaunchedEffect(document) { document?.let { pages = it.ordered } }
    val gridState = rememberLazyGridState()
    val reorderState = rememberReorderableLazyGridState(gridState) { from, to ->
        pages = pages.toMutableList().apply { add(to.index, removeAt(from.index)) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        document?.document?.title.orEmpty(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clip(MaterialTheme.shapes.small).clickable { renaming = true }.padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) } },
                actions = {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.action_more)) }
                    DropdownMenu(menu, onDismissRequest = { menu = false }, shape = MaterialTheme.shapes.medium) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.action_rename)) }, leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null) }, onClick = { menu = false; renaming = true })
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.document_delete), color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { menu = false; deleting = true },
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background, scrolledContainerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            if (document != null && pages.isEmpty() && document!!.pages.isEmpty()) {
                EmptyState(Icons.Rounded.NoteAdd, stringResource(R.string.document_empty_title), Modifier.padding(top = 96.dp))
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(150.dp),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 128.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                items(pages, key = { it.id }, contentType = { "page" }) { page ->
                    ReorderableItem(reorderState, key = page.id) { dragging ->
                        val scale by animateFloatAsState(if (dragging) 1.05f else 1f, label = "drag")
                        Column(
                            Modifier.scale(scale).longPressDraggableHandle(
                                onDragStopped = { scope.launch { repository.reorder(documentId, pages.map(PageEntity::id)) } },
                            ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Paper(
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.74f)
                                    .shadow(if (dragging) 16.dp else 0.dp, RoundedCornerShape(10.dp))
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onOpenPage(page.id) },
                                corner = 10,
                            ) {
                                PageImage(page, Modifier.fillMaxSize())
                            }
                            Spacer(Modifier.height(8.dp))
                            Text("${pages.indexOf(page) + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            // 悬浮操作栏
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shadowElevation = 10.dp,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
            ) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box {
                        TextButton(onClick = { addMenu = true }) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.document_add))
                        }
                        DropdownMenu(addMenu, onDismissRequest = { addMenu = false }, shape = MaterialTheme.shapes.medium) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.import_scan)) }, leadingIcon = { Icon(Icons.Rounded.DocumentScanner, null) }, onClick = { addMenu = false; actions.scan() })
                            DropdownMenuItem(text = { Text(stringResource(R.string.import_camera)) }, leadingIcon = { Icon(Icons.Outlined.PhotoCamera, null) }, onClick = { addMenu = false; actions.camera() })
                            DropdownMenuItem(text = { Text(stringResource(R.string.import_gallery)) }, leadingIcon = { Icon(Icons.Outlined.PhotoLibrary, null) }, onClick = { addMenu = false; actions.gallery() })
                            DropdownMenuItem(text = { Text(stringResource(R.string.import_files)) }, leadingIcon = { Icon(Icons.Outlined.FolderOpen, null) }, onClick = { addMenu = false; actions.files() })
                        }
                    }
                    TextButton(onClick = onOpenText, enabled = pages.isNotEmpty()) {
                        Icon(Icons.Outlined.TextSnippet, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.document_text))
                    }
                    Button(onClick = { exporting = true }, enabled = pages.isNotEmpty()) {
                        Icon(Icons.Rounded.IosShare, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.document_export))
                    }
                }
            }
        }
    }

    if (renaming) {
        RenameDialog(document?.document?.title.orEmpty(), onDismiss = { renaming = false }) { title ->
            scope.launch { repository.rename(documentId, title) }
            renaming = false
        }
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.library_delete_title)) },
            text = { Text(stringResource(R.string.document_delete_message)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    onBack()
                    repository.scope.launch { repository.deleteDocument(documentId) }
                }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    if (exporting) {
        ExportSheet(documentId, hasText = document?.pages?.any { !it.text.isNullOrBlank() } == true, onDismiss = { exporting = false })
    }
}

private enum class ExportFormat(@StringRes val title: Int) { PDF(R.string.format_pdf), IMAGES(R.string.export_format_images), TEXT(R.string.export_format_text) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportSheet(documentId: String, hasText: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val repository = context.repository
    val scope = rememberCoroutineScope()
    val settings by repository.settings.flow.collectAsStateWithLifecycle(initialValue = Settings())

    var format by remember { mutableStateOf(ExportFormat.PDF) }
    var quality by remember(settings.exportQuality) { mutableStateOf(settings.exportQuality) }
    var pageSize by remember { mutableStateOf(PageSize.FIT) }
    var searchable by remember { mutableStateOf(true) }
    var pendingSave by remember { mutableStateOf<File?>(null) }

    suspend fun produce(): List<File> = repository.busy(R.string.progress_exporting) {
        when (format) {
            ExportFormat.PDF -> listOf(repository.exportPdf(documentId, quality, pageSize, searchable))
            ExportFormat.IMAGES -> repository.exportImages(documentId, quality)
            ExportFormat.TEXT -> listOf(repository.exportText(documentId))
        }
    }

    fun save(uri: android.net.Uri?) {
        val file = pendingSave ?: return
        pendingSave = null
        if (uri == null) return
        scope.launch {
            withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } }
            context.toast(R.string.toast_saved)
            onDismiss()
        }
    }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf"), ::save)
    val saveText = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain"), ::save)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 28.dp)) {
            Text(stringResource(R.string.document_export), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(20.dp))
            SectionLabel(stringResource(R.string.export_format))
            Segments(ExportFormat.entries, format, { it.title }) { format = it }
            if (format != ExportFormat.TEXT) {
                Spacer(Modifier.height(20.dp))
                SectionLabel(stringResource(R.string.export_quality))
                Segments(ExportQuality.entries, quality, { it.title }) { quality = it }
            }
            if (format == ExportFormat.PDF) {
                Spacer(Modifier.height(20.dp))
                SectionLabel(stringResource(R.string.export_page_size))
                Segments(PageSize.entries, pageSize, { it.title }) { pageSize = it }
                Spacer(Modifier.height(16.dp))
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.export_searchable), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Switch(searchable, { searchable = it })
                    }
                }
            }
            if (format == ExportFormat.TEXT && !hasText) {
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.export_no_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (format != ExportFormat.IMAGES) {
                    FilledTonalButton(
                        onClick = {
                            scope.launch {
                                runCatching { produce().first() }.onSuccess { file ->
                                    pendingSave = file
                                    (if (format == ExportFormat.PDF) savePdf else saveText).launch(file.name)
                                }.onFailure { context.toast(it.userMessage(context, R.string.error_export_failed)) }
                            }
                        },
                        modifier = Modifier.weight(1f).height(52.dp),
                    ) { Text(stringResource(R.string.action_save_to_device)) }
                }
                Button(
                    onClick = {
                        scope.launch {
                            runCatching { produce() }.onSuccess { files ->
                                context.shareFiles(files)
                                onDismiss()
                            }.onFailure { context.toast(it.userMessage(context, R.string.error_export_failed)) }
                        }
                    },
                    modifier = Modifier.weight(1f).height(52.dp),
                ) { Text(stringResource(R.string.action_share)) }
            }
        }
    }
}

/** 分段选择：浅灰底槽里滑动的白色滑块。 */
@Composable
fun <T> Segments(options: List<T>, selected: T, label: (T) -> Int, onSelect: (T) -> Unit) {
    val index = options.indexOf(selected).coerceAtLeast(0)
    val position by animateFloatAsState(index.toFloat(), spring(dampingRatio = 0.85f, stiffness = 600f), label = "segment")
    val dark = isSystemInDarkTheme()
    val colors = MaterialTheme.colorScheme
    val thumb = if (dark) Color(0xFF3A3A40) else Color.White
    val edge = colors.outline.copy(alpha = if (dark) 0f else 0.22f)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceContainerHigh)
            .padding(3.dp)
            .drawBehind {
                val width = size.width / options.size
                val corner = CornerRadius(9.dp.toPx())
                val topLeft = Offset(width * position, 0f)
                drawRoundRect(thumb, topLeft, Size(width, size.height), corner)
                drawRoundRect(edge, topLeft, Size(width, size.height), corner, style = Stroke(0.5.dp.toPx()))
            },
    ) {
        options.forEachIndexed { i, option ->
            val active = i == index
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 36.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .selectable(selected = active, role = Role.RadioButton, onClick = { onSelect(option) })
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(label(option)),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium),
                    color = if (active) colors.onSurface else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

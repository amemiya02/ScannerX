package app.scannerx.ui.toolbox

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.scannerx.ui.common.userMessage
import app.scannerx.R
import android.app.Application
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.scannerx.pdf.CompressionLevel
import app.scannerx.repository
import app.scannerx.ui.common.CardSurface
import app.scannerx.ui.common.Paper
import app.scannerx.ui.common.SectionLabel
import app.scannerx.ui.common.copyText
import app.scannerx.ui.common.formatBytes
import app.scannerx.ui.common.shareFiles
import app.scannerx.ui.common.shareText
import app.scannerx.ui.common.toast
import app.scannerx.ui.document.Segments
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolScreen(tool: Tool, onBack: () -> Unit, onOpenDocument: (String) -> Unit) {
    val context = LocalContext.current
    val application = context.applicationContext as Application
    val model = viewModel(key = tool.name) { ToolViewModel(application, tool) }

    LaunchedEffect(model.message) {
        model.message?.let {
            context.toast(it)
            model.message = null
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(tool.title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background, scrolledContainerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            if (model.result == null) {
                Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Button(onClick = model::run, enabled = model.canRun, modifier = Modifier.fillMaxWidth().height(54.dp)) {
                        if (model.running) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(10.dp))
                            Text(stringResource(R.string.progress_working))
                        } else {
                            Text(stringResource(tool.actionTitle))
                        }
                    }
                }
            }
        },
    ) { padding ->
        AnimatedContent(model.result, Modifier.fillMaxSize().padding(padding), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "result") { result ->
            when {
                result != null -> ResultView(model, result, onOpenDocument)
                tool == Tool.ORGANIZE && model.organizerPages.isNotEmpty() -> Organizer(model)
                else -> Form(model)
            }
        }
    }
}

private val Tool.actionTitle: Int
    get() = when (this) {
        Tool.MERGE -> R.string.tool_merge_action
        Tool.SPLIT -> R.string.tool_split_action
        Tool.ORGANIZE -> R.string.tool_organize_action
        Tool.COMPRESS -> R.string.tool_compress_action
        Tool.ENCRYPT -> R.string.tool_encrypt_action
        Tool.DECRYPT -> R.string.tool_decrypt_action
        Tool.WATERMARK -> R.string.tool_watermark_action
        Tool.TO_IMAGES -> R.string.tool_to_images_action
        Tool.FROM_IMAGES -> R.string.tool_from_images_action
        Tool.EXTRACT_TEXT -> R.string.tool_extract_text_action
    }

// MARK: 表单

@Composable
private fun Form(model: ToolViewModel) {
    val tool = model.tool
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 4.dp, bottom = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 20.dp)) {
            ToolIcon(tool, 48)
            Spacer(Modifier.width(14.dp))
            Text(stringResource(tool.description), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        SectionLabel(stringResource(if (tool == Tool.FROM_IMAGES) R.string.tool_images else R.string.tool_files))
        CardSurface(Modifier.fillMaxWidth()) {
            Column {
                model.inputs.forEachIndexed { index, input ->
                    InputRow(
                        input = input,
                        isImage = tool == Tool.FROM_IMAGES,
                        onRemove = { model.remove(input.id) },
                        onUp = if (tool.multipleInputs && index > 0) ({ model.move(index, index - 1) }) else null,
                        onDown = if (tool.multipleInputs && index < model.inputs.lastIndex) ({ model.move(index, index + 1) }) else null,
                        showOrder = tool.multipleInputs,
                    )
                    Box(Modifier.padding(start = 64.dp).fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
                }
                AddInput(model)
            }
        }

        when (tool) {
            Tool.SPLIT -> {
                Spacer(Modifier.height(24.dp))
                SectionLabel(stringResource(R.string.split_mode))
                Segments(listOf(false, true), model.splitEachPage, { if (it) R.string.split_each else R.string.split_range }) { model.splitEachPage = it }
                if (!model.splitEachPage) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        model.range, { model.range = it },
                        label = { Text(stringResource(R.string.split_range_label)) },
                        placeholder = { Text(stringResource(R.string.split_range_hint)) },
                        supportingText = { model.inputs.firstOrNull()?.let { Text(pluralStringResource(R.plurals.total_pages, it.pageCount, it.pageCount)) } },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Tool.COMPRESS -> {
                Spacer(Modifier.height(24.dp))
                SectionLabel(stringResource(R.string.compress_level))
                Segments(CompressionLevel.entries, model.level, { it.title }) { model.level = it }
                Hint(stringResource(R.string.compress_hint, stringResource(model.level.detail)))
            }
            Tool.ENCRYPT, Tool.DECRYPT -> {
                Spacer(Modifier.height(24.dp))
                SectionLabel(stringResource(if (tool == Tool.ENCRYPT) R.string.password_set else R.string.password_current))
                OutlinedTextField(
                    model.password, { model.password = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    leadingIcon = { Icon(Icons.Outlined.Lock, null) },
                    placeholder = { Text(stringResource(R.string.password_hint)) },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (tool == Tool.ENCRYPT) Hint(stringResource(R.string.password_note))
            }
            Tool.WATERMARK -> {
                Spacer(Modifier.height(24.dp))
                SectionLabel(stringResource(R.string.watermark_text))
                OutlinedTextField(
                    model.watermarkText, { model.watermarkText = it },
                    placeholder = { Text(stringResource(R.string.watermark_hint)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(20.dp))
                SectionLabel(stringResource(R.string.watermark_opacity, (model.watermarkOpacity * 100).toInt()))
                Slider(model.watermarkOpacity, { model.watermarkOpacity = it }, valueRange = 0.05f..0.5f)
            }
            else -> Unit
        }
    }
}

private val Tool.description: Int
    get() = when (this) {
        Tool.MERGE -> R.string.tool_merge_description
        Tool.SPLIT -> R.string.tool_split_description
        Tool.ORGANIZE -> R.string.tool_organize_description
        Tool.COMPRESS -> R.string.tool_compress_description
        Tool.ENCRYPT -> R.string.tool_encrypt_description
        Tool.DECRYPT -> R.string.tool_decrypt_description
        Tool.WATERMARK -> R.string.tool_watermark_description
        Tool.TO_IMAGES -> R.string.tool_to_images_description
        Tool.FROM_IMAGES -> R.string.tool_from_images_description
        Tool.EXTRACT_TEXT -> R.string.tool_extract_text_description
    }

@Composable
private fun Hint(text: String) {
    Text(text, Modifier.padding(start = 4.dp, top = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun InputRow(input: InputFile, isImage: Boolean, onRemove: () -> Unit, onUp: (() -> Unit)?, onDown: (() -> Unit)?, showOrder: Boolean) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(36.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.errorContainer.copy(alpha = if (isImage) 0f else 1f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (isImage) Icons.Outlined.Image else Icons.Rounded.PictureAsPdf,
                null,
                Modifier.size(20.dp),
                tint = if (isImage) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(input.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Text(
                listOfNotNull(
                    if (input.locked) stringResource(R.string.input_encrypted) else if (!isImage) pluralStringResource(R.plurals.page_count, input.pageCount, input.pageCount) else null,
                    formatBytes(input.size),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (showOrder) {
            IconButton(onClick = { onUp?.invoke() }, enabled = onUp != null, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.action_move_up)) }
            IconButton(onClick = { onDown?.invoke() }, enabled = onDown != null, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.action_move_down)) }
        }
        IconButton(onClick = onRemove, modifier = Modifier.size(40.dp)) { Icon(Icons.Rounded.Close, stringResource(R.string.action_remove), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddInput(model: ToolViewModel) {
    val context = LocalContext.current
    val tool = model.tool
    var menu by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) model.addPdfs(if (tool.multipleInputs) uris else uris.take(1))
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(100)) { uris -> if (uris.isNotEmpty()) model.addImages(uris) }
    val replace = !tool.multipleInputs && model.inputs.isNotEmpty()

    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(enabled = !model.loading) {
                    if (tool == Tool.FROM_IMAGES) imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) else menu = true
                }
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(36.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                if (model.loading) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Rounded.Add, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                when {
                    tool == Tool.FROM_IMAGES -> stringResource(R.string.input_add_images)
                    replace -> stringResource(R.string.input_replace)
                    else -> stringResource(R.string.input_add_file)
                },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        DropdownMenu(menu, onDismissRequest = { menu = false }, shape = MaterialTheme.shapes.medium) {
            DropdownMenuItem(text = { Text(stringResource(R.string.input_from_files)) }, leadingIcon = { Icon(Icons.Outlined.FolderOpen, null) }, onClick = { menu = false; pdfPicker.launch(arrayOf("application/pdf")) })
            DropdownMenuItem(text = { Text(stringResource(R.string.input_from_library)) }, leadingIcon = { Icon(Icons.Outlined.Description, null) }, onClick = { menu = false; picking = true })
        }
    }

    if (picking) {
        val documents by remember { context.repository.documents() }.collectAsStateWithLifecycle(initialValue = emptyList())
        ModalBottomSheet(onDismissRequest = { picking = false }, containerColor = MaterialTheme.colorScheme.background) {
            Text(stringResource(R.string.input_from_library), Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.headlineSmall)
            LazyColumn(Modifier.heightIn(max = 460.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)) {
                if (documents.isEmpty()) {
                    item { Text(stringResource(R.string.library_is_empty), Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                items(documents.filter { it.pages.isNotEmpty() }, key = { it.document.id }) { document ->
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable {
                            picking = false
                            model.addDocument(document.document.id)
                        }.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Paper(Modifier.size(width = 42.dp, height = 56.dp), corner = 6) {
                            app.scannerx.ui.common.PageImage(document.ordered.first(), Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
                        }
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(document.document.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(pluralStringResource(R.plurals.page_count, document.pages.size, document.pages.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

// MARK: 页面整理

@Composable
private fun Organizer(model: ToolViewModel) {
    val gridState = rememberLazyGridState()
    val reorderState = rememberReorderableLazyGridState(gridState) { from, to ->
        // 第一个格子是说明栏，不参与排序。
        val a = from.index - 1
        val b = to.index - 1
        if (a in model.organizerPages.indices && b in model.organizerPages.indices) {
            model.organizerPages = model.organizerPages.toMutableList().apply { add(b, removeAt(a)) }
        }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(104.dp),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "bar", span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (model.selection.isEmpty()) stringResource(R.string.organizer_hint) else pluralStringResource(R.plurals.organizer_selected, model.selection.size, model.selection.size),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                IconButton(
                    onClick = { model.organizerPages = model.organizerPages.map { if (it.key in model.selection) it.copy(quarterTurns = (it.quarterTurns + 1) % 4) else it } },
                    enabled = model.selection.isNotEmpty(),
                ) { Icon(Icons.AutoMirrored.Rounded.RotateRight, stringResource(R.string.page_rotate)) }
                IconButton(
                    onClick = {
                        model.organizerPages = model.organizerPages.filterNot { it.key in model.selection }
                        model.selection = emptySet()
                    },
                    enabled = model.selection.isNotEmpty() && model.selection.size < model.organizerPages.size,
                ) { Icon(Icons.Outlined.Delete, stringResource(R.string.action_delete)) }
                TextButton(onClick = model::reset) { Text(stringResource(R.string.input_replace)) }
            }
        }
        items(model.organizerPages, key = { it.key }) { page ->
            ReorderableItem(reorderState, key = page.key) { dragging ->
                val selected = page.key in model.selection
                val scale by animateFloatAsState(if (dragging) 1.06f else 1f, label = "drag")
                val rotation by animateFloatAsState(page.quarterTurns * 90f, label = "rotate")
                val thumbnail by produceState<ImageBitmap?>(null, page.sourceIndex) { value = model.thumbnail(page.sourceIndex) }
                Column(Modifier.scale(scale).longPressDraggableHandle(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.74f)
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(
                                if (selected) 2.dp else 1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                MaterialTheme.shapes.small,
                            )
                            .clickable { model.selection = if (selected) model.selection - page.key else model.selection + page.key },
                        contentAlignment = Alignment.Center,
                    ) {
                        thumbnail?.let {
                            // 横过来时缩小到格子宽度以内，避免旋转后的页面被裁掉。
                            val fit = 1f - 0.3f * kotlin.math.abs(kotlin.math.sin(Math.toRadians(rotation.toDouble()))).toFloat()
                            Image(it, null, Modifier.fillMaxSize().padding(6.dp).scale(fit).rotate(rotation), contentScale = ContentScale.Fit)
                        }
                        if (selected) {
                            Box(
                                Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icons.Rounded.Check, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimary) }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("${page.sourceIndex + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

// MARK: 结果

@Composable
private fun ResultView(model: ToolViewModel, result: ToolResult, onOpenDocument: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingSave by remember { mutableStateOf<File?>(null) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val file = pendingSave
        pendingSave = null
        if (uri != null && file != null) {
            scope.launch {
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } }
                context.toast(R.string.toast_saved)
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(Color(0xFF16A36A).copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Check, null, Modifier.size(36.dp), tint = Color(0xFF16A36A))
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.result_done), style = MaterialTheme.typography.headlineSmall)

        when (result) {
            is ToolResult.Files -> {
                result.note?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(24.dp))
                CardSurface(Modifier.fillMaxWidth()) {
                    Column {
                        result.files.take(5).forEach { file ->
                            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                val pdf = file.extension == "pdf"
                                Icon(if (pdf) Icons.Rounded.PictureAsPdf else Icons.Outlined.Image, null, tint = if (pdf) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(12.dp))
                                Text(file.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                                Spacer(Modifier.width(8.dp))
                                Text(formatBytes(file.length()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (result.files.size > 5) {
                            Text(pluralStringResource(R.plurals.result_more_files, result.files.size - 5, result.files.size - 5), Modifier.padding(start = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
                Button(onClick = { context.shareFiles(result.files) }, modifier = Modifier.fillMaxWidth().height(54.dp)) {
                    Icon(Icons.Outlined.Share, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_share))
                }
                val single = result.files.singleOrNull()?.takeIf { it.extension == "pdf" }
                if (single != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilledTonalButton(onClick = { pendingSave = single; saver.launch(single.name) }, modifier = Modifier.weight(1f).height(50.dp)) { Text(stringResource(R.string.action_save_to_device)) }
                        if (model.tool != Tool.ENCRYPT) {
                            FilledTonalButton(
                                onClick = {
                                    scope.launch {
                                        runCatching { model.importToLibrary(single) }
                                            .onSuccess { id -> if (id != null) onOpenDocument(id) }
                                            .onFailure { context.toast(it.userMessage(context, R.string.error_import_failed)) }
                                    }
                                },
                                modifier = Modifier.weight(1f).height(50.dp),
                            ) { Text(stringResource(R.string.result_save_to_library)) }
                        }
                    }
                }
            }
            is ToolResult.Text -> {
                Spacer(Modifier.height(20.dp))
                if (result.text.isBlank()) {
                    Text(stringResource(R.string.result_no_text), color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    CardSurface(Modifier.fillMaxWidth()) {
                        SelectionContainer { Text(result.text, Modifier.padding(18.dp), style = MaterialTheme.typography.bodyLarge) }
                    }
                    Spacer(Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilledTonalButton(onClick = { context.copyText(result.text) }, modifier = Modifier.weight(1f).height(52.dp)) {
                            Icon(Icons.Outlined.ContentCopy, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.action_copy))
                        }
                        Button(onClick = { context.shareText(result.text) }, modifier = Modifier.weight(1f).height(52.dp)) { Text(stringResource(R.string.action_share)) }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = model::reset) { Text(stringResource(R.string.result_again)) }
    }
}

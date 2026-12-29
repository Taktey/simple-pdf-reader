package com.taktey.simplepdfreader

import android.graphics.Bitmap
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDecay
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.Job
import kotlin.math.abs
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.NavigateBefore
import androidx.compose.material.icons.automirrored.outlined.NavigateNext
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.horizontalScrollAxisRange
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderApp(state: ReaderState, onOpen: () -> Unit, onClose: () -> Unit,
              onPosition: (Int, Int) -> Unit, onShare: (PdfSource) -> Unit,
              recentDocuments: List<RecentDocument> = emptyList(), onRecentOpen: (RecentDocument) -> Unit = {},
              onRecentDelete: (RecentDocument) -> Unit = {}, onRecentClear: () -> Unit = {},
              protectScreen: Boolean = false, onProtectionChange: (Boolean) -> Unit = {}) {
    var showRecent by rememberSaveable { mutableStateOf(false) }
    val session = (state as? ReaderState.Ready)?.session
    var fullScreen by rememberSaveable(session) { mutableStateOf(false) }
    val immersive = fullScreen && session != null
    val window = LocalActivity.current?.window
    if (immersive && window != null) {
        DisposableEffect(window) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            val previousBehavior = controller.systemBarsBehavior
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            onDispose {
                controller.show(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = previousBehavior
            }
        }
    }
    BackHandler(enabled = showRecent) { showRecent = false }
    BackHandler(enabled = state != ReaderState.Empty, onBack = onClose)
    BackHandler(enabled = immersive) { fullScreen = false }
    Scaffold(
        contentWindowInsets = when {
            immersive -> WindowInsets(0, 0, 0, 0)
            session != null -> ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Vertical)
            else -> ScaffoldDefaults.contentWindowInsets
        },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (!immersive) TopAppBar(
                title = {
                    Column {
                        Text(if (state is ReaderState.Ready) state.session.file.name else stringResource(R.string.app_name),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        if (state is ReaderState.Ready) {
                            Text(stringResource(R.string.pages_total, state.session.pageCount),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                navigationIcon = {
                    if (state != ReaderState.Empty) ActionIcon(Icons.AutoMirrored.Outlined.ArrowBack, R.string.close, onClose)
                },
                actions = {
                    if (state is ReaderState.Ready) {
                        ActionIcon(Icons.Outlined.FolderOpen, R.string.open_another, onOpen)
                        ActionIcon(Icons.Outlined.IosShare, R.string.share, { onShare(state.session) })
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets)) {
            when (state) {
                ReaderState.Empty -> if (showRecent) {
                    RecentDocuments(recentDocuments, { showRecent = false }, onRecentDelete, onRecentClear) {
                        showRecent = false
                        onRecentOpen(it)
                    }
                } else Welcome(onOpen, { showRecent = true }, protectScreen, onProtectionChange)
                ReaderState.Loading -> Column(Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.loading))
                    TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) }
                }
                is ReaderState.Error -> Column(Modifier.align(Alignment.Center).padding(32.dp).widthIn(max = 420.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Icon(Icons.Outlined.Description, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.error)
                    Text(stringResource(R.string.error_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    Text(stringResource(state.message), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = onOpen) { Text(stringResource(R.string.open_another)) }
                }
                is ReaderState.Ready -> key(state.session) {
                    DocumentReader(state, onPosition, immersive) { fullScreen = !fullScreen }
                }
            }
        }
    }
}

@Composable
private fun Welcome(onOpen: () -> Unit, onRecent: () -> Unit, protectScreen: Boolean, onProtectionChange: (Boolean) -> Unit) {
    val protectionLabel = stringResource(R.string.protect_screen)
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
          horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Column(Modifier.widthIn(max = 400.dp).padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(Icons.Outlined.Description, null, Modifier.padding(24.dp).size(48.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text(stringResource(R.string.welcome_title), fontSize = 36.sp, lineHeight = 42.sp,
                fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
            Text(stringResource(R.string.welcome_body), style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onOpen, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = RoundedCornerShape(16.dp)) {
                Icon(Icons.Outlined.FolderOpen, null)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.open_pdf))
            }
            OutlinedButton(onClick = onRecent, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = RoundedCornerShape(16.dp)) {
                Icon(Icons.Outlined.History, null)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.recent_documents))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.protect_screen), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = protectScreen, onCheckedChange = onProtectionChange,
                    modifier = Modifier.semantics { contentDescription = protectionLabel })
            }
        }
      }
        Row(Modifier.padding(top = 20.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Lock, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.local_note), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RecentDocuments(documents: List<RecentDocument>, onBack: () -> Unit,
                            onDelete: (RecentDocument) -> Unit, onClear: () -> Unit, onOpen: (RecentDocument) -> Unit) {
    var deleting by remember { mutableStateOf<RecentDocument?>(null) }
    var clearing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        TextButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.back_home))
        }
        Text(stringResource(R.string.recent_documents), style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(vertical = 16.dp))
        Text(stringResource(R.string.recent_hint), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = { clearing = true }) { Text(stringResource(R.string.clear_documents)) }
        if (documents.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.recent_empty))
            }
        } else {
            val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
            LazyColumn(contentPadding = PaddingValues(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(documents, key = { it.path }) { document ->
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                        Row(Modifier.fillMaxWidth().clickable { onOpen(document) }.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Description, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f)) {
                                Text(document.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(dateFormat.format(Date(document.openedAt)), style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            ActionIcon(Icons.Outlined.DeleteOutline, R.string.delete_document, { deleting = document })
                        }
                    }
                }
            }
        }
    }
    if (deleting != null || clearing) {
        AlertDialog(onDismissRequest = { deleting = null; clearing = false },
            title = { Text(stringResource(if (clearing) R.string.clear_documents else R.string.delete_document)) },
            text = { Text(stringResource(if (clearing) R.string.confirm_clear else R.string.confirm_delete)) },
            confirmButton = { TextButton(onClick = {
                if (clearing) onClear() else deleting?.let(onDelete)
                deleting = null; clearing = false
            }) { Text(stringResource(R.string.delete_confirm)) } },
            dismissButton = { TextButton(onClick = { deleting = null; clearing = false }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
private fun DocumentReader(ready: ReaderState.Ready, onPosition: (Int, Int) -> Unit,
                           fullScreen: Boolean, toggleControls: () -> Unit) {
    val session = ready.session
    val list = rememberLazyListState(ready.initialPage, ready.initialOffset)
    var horizontalOffset by rememberSaveable { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    var flingJob by remember { mutableStateOf<Job?>(null) }
    val decay = rememberSplineBasedDecay<Offset>()
    fun setZoom(target: Float) {
        flingJob?.cancel()
        val next = target.coerceIn(1f, 3f)
        val factor = next / zoom
        list.requestScrollToItem(list.firstVisibleItemIndex, (list.firstVisibleItemScrollOffset * factor).roundToInt())
        horizontalOffset = if (next == 1f) 0f else horizontalOffset * factor
        zoom = next
    }
    var showPageInput by rememberSaveable { mutableStateOf(false) }
    var pageNumber by rememberSaveable { mutableStateOf("") }
    val toggleLabel = stringResource(if (fullScreen) R.string.show_controls else R.string.hide_controls)
    fun toggleReaderUi() {
        showPageInput = false
        toggleControls()
    }
    BackHandler(enabled = showPageInput) { showPageInput = false }
    val currentPage by remember {
        derivedStateOf {
            val layout = list.layoutInfo
            val mostVisible = layout.visibleItemsInfo.maxByOrNull { item ->
                (minOf(item.offset + item.size, layout.viewportEndOffset) -
                    maxOf(item.offset, layout.viewportStartOffset)).coerceAtLeast(0)
            }
            (mostVisible?.index ?: ready.initialPage) + 1
        }
    }
    LaunchedEffect(list) {
        snapshotFlow { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }
            .collect { (page, offset) -> onPosition(page, offset) }
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds()
            .background(MaterialTheme.colorScheme.surfaceVariant)) {
            val viewportWidth = with(LocalDensity.current) { maxWidth.toPx() }
            LaunchedEffect(viewportWidth, zoom) {
                horizontalOffset = horizontalOffset.coerceIn(0f, viewportWidth * (zoom - 1f))
            }
            Box(Modifier.fillMaxSize().testTag("document-viewport")
                .semantics {
                    onClick(label = toggleLabel) { toggleReaderUi(); true }
                    horizontalScrollAxisRange = ScrollAxisRange({ horizontalOffset }, { viewportWidth * (zoom - 1f) })
                    scrollBy { x, y ->
                        horizontalOffset = (horizontalOffset + x).coerceIn(0f, viewportWidth * (zoom - 1f))
                        list.dispatchRawDelta(y)
                        true
                    }
                }
                .pointerInput(session) {
                    detectReaderGestures(stopFling = {
                        val moving = flingJob?.isActive == true
                        flingJob?.cancel()
                        moving
                    }, onTap = { toggleReaderUi() }, onTransform = { centroid, pan, zoomChange ->
                        val oldZoom = zoom
                        val newZoom = (oldZoom * zoomChange).coerceIn(1f, 3f)
                        val factor = newZoom / oldZoom
                        horizontalOffset = ((horizontalOffset + centroid.x) * factor - centroid.x - pan.x)
                            .coerceIn(0f, size.width * (newZoom - 1f))
                        zoom = newZoom
                        if (factor != 1f) {
                            val offset = ((list.firstVisibleItemScrollOffset + centroid.y) * factor - centroid.y - pan.y).roundToInt()
                            list.requestScrollToItem(list.firstVisibleItemIndex, offset)
                        } else {
                            list.dispatchRawDelta(-pan.y)
                        }
                    }, onFling = { speed ->
                        flingJob = scope.launch {
                            var previous = Offset.Zero
                            AnimationState(Offset.VectorConverter, Offset.Zero, Offset(-speed.x, -speed.y)).animateDecay(decay) {
                                val delta = value - previous
                                previous = value
                                val oldX = horizontalOffset
                                horizontalOffset = (oldX + delta.x).coerceIn(0f, size.width * (zoom - 1f))
                                val consumedY = list.dispatchRawDelta(delta.y)
                                val xStopped = abs(velocity.x) < 1f || abs(horizontalOffset - oldX - delta.x) > .5f
                                val yStopped = abs(velocity.y) < 1f || abs(consumedY - delta.y) > .5f
                                if (xStopped && yStopped) cancelAnimation()
                            }
                        }
                    })
                }) {
                LazyColumn(state = list, userScrollEnabled = false,
                    modifier = Modifier.fillMaxHeight().layout { measurable, constraints ->
                        val contentWidth = (constraints.maxWidth * zoom).roundToInt()
                        val page = measurable.measure(constraints.copy(minWidth = contentWidth, maxWidth = contentWidth))
                        layout(constraints.maxWidth, page.height) { page.place(-horizontalOffset.roundToInt(), 0) }
                    },
                    contentPadding = PaddingValues(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(session.pageCount, key = { it }) { index ->
                        PageSurface(session, index)
                    }
                }
            }
        }
        if (!fullScreen) Surface(tonalElevation = 2.dp) {
            Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center) {
                    ActionIcon(Icons.AutoMirrored.Outlined.NavigateBefore, R.string.previous_page,
                        { flingJob?.cancel(); scope.launch { list.scrollToItem((currentPage - 2).coerceAtLeast(0)) } }, currentPage > 1)
                    TextButton(onClick = { showPageInput = !showPageInput }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.page_count, currentPage, session.pageCount))
                    }
                    ActionIcon(Icons.AutoMirrored.Outlined.NavigateNext, R.string.next_page,
                        { flingJob?.cancel(); scope.launch { list.scrollToItem(currentPage.coerceAtMost(session.pageCount - 1)) } }, currentPage < session.pageCount)
                }
                if (showPageInput) {
                    val target = pageNumber.toIntOrNull()?.takeIf { it in 1..session.pageCount }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = pageNumber,
                            onValueChange = { pageNumber = it.filter(Char::isDigit).take(7) },
                            modifier = Modifier.weight(1f),
                            label = { Text(stringResource(R.string.page_number, session.pageCount)) }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        TextButton(enabled = target != null, onClick = {
                            target?.let { flingJob?.cancel(); scope.launch { list.scrollToItem(it - 1) } }
                            showPageInput = false
                        }) { Text(stringResource(R.string.go)) }
                        ActionIcon(Icons.Outlined.Close, R.string.cancel, { showPageInput = false })
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center) {
                    ActionIcon(Icons.Outlined.Remove, R.string.zoom_out, { setZoom(zoom - .25f) }, zoom > 1f)
                    Text(stringResource(R.string.zoom_percent, (zoom * 100).roundToInt()), Modifier.width(56.dp), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelLarge)
                    ActionIcon(Icons.Outlined.Add, R.string.zoom_in, { setZoom(zoom + .25f) }, zoom < 3f)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { setZoom(1f) }) {
                        Text(stringResource(R.string.reset_zoom))
                    }
                }
            }
        }
    }
}

@Composable
private fun PageSurface(session: PdfSource, index: Int) {
    var retry by remember { mutableIntStateOf(0) }
    var aspect by remember { mutableFloatStateOf(.707f) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    var workerFailed by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val renderWidth = with(density) { maxWidth.roundToPx() }
        LaunchedEffect(session, index, renderWidth, retry) {
            failed = false
            workerFailed = false
            try {
                aspect = session.pageSize(index).ratio.coerceIn(.08f, 12f)
                // Keep the previous bitmap visible while a pinch gesture changes the layout.
                if (bitmap != null) delay(180)
                bitmap = session.render(index, renderWidth)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                failed = true
                workerFailed = error is WorkerFailure || error is WorkerTimeout
            }
        }
        Surface(Modifier.fillMaxWidth().aspectRatio(aspect), color = Color.White, shadowElevation = 2.dp) {
            Box(contentAlignment = Alignment.Center) {
                val page = bitmap
                if (page != null) Image(page.asImageBitmap(), stringResource(R.string.page_label, index + 1), Modifier.fillMaxSize())
                if (failed) {
                    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(if (workerFailed) R.string.error_worker else R.string.error_page), color = Color.DarkGray, textAlign = TextAlign.Center)
                        if (!workerFailed) TextButton(onClick = { retry++ }) { Text(stringResource(R.string.retry)) }
                    }
                } else if (page == null) CircularProgressIndicator(Modifier.size(28.dp))
            }
        }
    }
}

@Composable
private fun ActionIcon(icon: ImageVector, description: Int, onClick: () -> Unit, enabled: Boolean = true) {
    IconButton(onClick = onClick, enabled = enabled) { Icon(icon, contentDescription = stringResource(description)) }
}

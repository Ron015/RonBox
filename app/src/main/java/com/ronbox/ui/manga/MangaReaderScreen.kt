package com.ronbox.ui.manga

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DataSaverOn
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import com.ronbox.data.model.MangaChapter
import com.ronbox.data.model.MangaItem
import com.ronbox.data.model.MangaPageSet
import com.ronbox.data.model.MangaReaderMode
import com.ronbox.data.model.MangaReadingProgress
import com.ronbox.data.model.SUPPORTED_MANGA_LANGUAGES
import com.ronbox.data.model.mangaLanguageByCode
import com.ronbox.data.network.MangaMultiSourceClient
import com.ronbox.data.network.MangaProgressStore
import com.ronbox.ui.theme.AccentAmber
import com.ronbox.ui.theme.CinematicRed
import com.ronbox.ui.theme.ObsidianCard
import com.ronbox.ui.theme.ObsidianDark
import com.ronbox.ui.theme.TextPrimary
import com.ronbox.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MangaReaderScreen(
    manga: MangaItem,
    chapters: List<MangaChapter>,
    initialChapterIndex: Int,
    initialPageIndex: Int = 0,
    onLanguageChangeRequested: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentChapterIndex by remember(chapters) {
        mutableIntStateOf(initialChapterIndex.coerceIn(0, (chapters.size - 1).coerceAtLeast(0)))
    }
    val currentChapter = chapters.getOrNull(currentChapterIndex)

    var readerMode by remember { mutableStateOf(MangaProgressStore.getReaderMode(context)) }
    var dataSaver by remember { mutableStateOf(MangaProgressStore.isDataSaver(context)) }
    var hudVisible by remember { mutableStateOf(true) }
    var showLanguageDialog by remember { mutableStateOf(false) }

    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var pageSet by remember { mutableStateOf(MangaPageSet(emptyList())) }
    var activePageIndex by remember { mutableIntStateOf(initialPageIndex.coerceAtLeast(0)) }
    var reloadKey by remember { mutableIntStateOf(0) }

    BackHandler { onBack() }

    LaunchedEffect(currentChapter?.id, dataSaver, reloadKey) {
        if (currentChapter == null) {
            isLoading = false
            loadError = "No chapter available."
            return@LaunchedEffect
        }
        isLoading = true
        loadError = null
        val fetched = MangaMultiSourceClient.fetchChapterPages(currentChapter, dataSaver = dataSaver)
        if (fetched.pages.isEmpty()) {
            loadError = "Could not load pages from ${currentChapter.source.displayName}. Try another language or source."
            pageSet = MangaPageSet(emptyList())
        } else {
            pageSet = fetched
            activePageIndex = if (currentChapterIndex == initialChapterIndex && reloadKey == 0) {
                initialPageIndex.coerceIn(0, fetched.pages.lastIndex)
            } else {
                0
            }
        }
        isLoading = false
    }

    // Save reading progress whenever active page or chapter changes
    LaunchedEffect(currentChapter?.id, activePageIndex, pageSet.pages.size) {
        if (currentChapter != null && pageSet.pages.isNotEmpty()) {
            MangaProgressStore.saveProgress(
                context,
                MangaReadingProgress(
                    mangaKey = manga.key,
                    title = manga.title,
                    coverUrl = manga.coverUrl,
                    sourceId = currentChapter.source.id,
                    sourceMangaId = currentChapter.mangaId,
                    chapterId = currentChapter.id,
                    chapterNumber = currentChapter.number,
                    chapterTitle = currentChapter.title,
                    language = currentChapter.language,
                    pageIndex = activePageIndex,
                    totalPages = pageSet.pages.size,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    // Prefetch next 2 pages smoothly
    LaunchedEffect(activePageIndex, pageSet.pages) {
        val pages = pageSet.pages
        if (pages.isEmpty()) return@LaunchedEffect
        for (offset in 1..2) {
            val nextIdx = activePageIndex + offset
            if (nextIdx in pages.indices) {
                val req = ImageRequest.Builder(context)
                    .data(pages[nextIdx])
                    .apply {
                        if (pageSet.referer.isNotBlank()) addHeader("Referer", pageSet.referer)
                    }
                    .build()
                context.imageLoader.enqueue(req)
            }
        }
    }

    val listState = rememberLazyListState()
    val visibleWebtoonPage by remember {
        derivedStateOf { listState.firstVisibleItemIndex }
    }
    LaunchedEffect(visibleWebtoonPage, readerMode, pageSet.pages.size) {
        if (readerMode == MangaReaderMode.WEBTOON && pageSet.pages.isNotEmpty()) {
            activePageIndex = visibleWebtoonPage.coerceIn(0, pageSet.pages.lastIndex)
        }
    }

    val hasPrevChapter = currentChapterIndex < chapters.lastIndex
    val hasNextChapter = currentChapterIndex > 0

    // Note: chapters list defaults newest-first; handle both nicely using numeric order
    val isNewestFirst = remember(chapters) {
        if (chapters.size >= 2) chapters.first().numericOrder >= chapters.last().numericOrder else true
    }
    val canGoPrev = if (isNewestFirst) hasPrevChapter else currentChapterIndex > 0
    val canGoNext = if (isNewestFirst) hasNextChapter else currentChapterIndex < chapters.lastIndex

    fun goPrevChapter() {
        if (!canGoPrev) return
        currentChapterIndex = if (isNewestFirst) currentChapterIndex + 1 else currentChapterIndex - 1
    }

    fun goNextChapter() {
        if (!canGoNext) return
        currentChapterIndex = if (isNewestFirst) currentChapterIndex - 1 else currentChapterIndex + 1
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        when {
            isLoading -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(
                        color = CinematicRed,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Loading ${currentChapter?.displayTitle ?: "chapter"}...",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
            loadError != null -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Filled.BrokenImage,
                        contentDescription = null,
                        tint = CinematicRed,
                        modifier = Modifier.size(36.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = loadError ?: "Failed to load chapter",
                        color = TextPrimary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            color = ObsidianCard,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .clickable { reloadKey++ }
                                .testTag("manga_reader_retry_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Retry", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Surface(
                            color = CinematicRed,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.clickable { showLanguageDialog = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Language, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Language", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
            readerMode == MangaReaderMode.WEBTOON -> {
                var webtoonZoom by remember { mutableFloatStateOf(1f) }
                var webtoonOffsetX by remember { mutableFloatStateOf(0f) }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { hudVisible = !hudVisible },
                                onDoubleTap = {
                                    webtoonZoom = if (webtoonZoom > 1.2f) 1f else 2f
                                    if (webtoonZoom == 1f) webtoonOffsetX = 0f
                                }
                            )
                        }
                        .pointerInput(webtoonZoom) {
                            if (webtoonZoom > 1.05f) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val newZoom = (webtoonZoom * zoom).coerceIn(1f, 3f)
                                    webtoonZoom = newZoom
                                    if (newZoom <= 1.05f) {
                                        webtoonOffsetX = 0f
                                    } else {
                                        val maxPan = (size.width * (newZoom - 1f)) / 2f
                                        webtoonOffsetX = (webtoonOffsetX + pan.x).coerceIn(-maxPan, maxPan)
                                    }
                                }
                            }
                        }
                        .graphicsLayer {
                            scaleX = webtoonZoom
                            scaleY = webtoonZoom
                            translationX = webtoonOffsetX
                        },
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    itemsIndexed(
                        items = pageSet.pages,
                        key = { idx, url -> "${idx}_$url" }
                    ) { index, imageUrl ->
                        MangaPageImage(
                            url = imageUrl,
                            referer = pageSet.referer,
                            pageNumber = index + 1,
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp, horizontal = 20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Finished ${currentChapter?.displayTitle ?: "chapter"}",
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                if (canGoNext) {
                                    Surface(
                                        color = CinematicRed,
                                        shape = RoundedCornerShape(22.dp),
                                        modifier = Modifier
                                            .clickable { goNextChapter() }
                                            .testTag("manga_next_chapter_end_button")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("Next Chapter", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                val pagerState = rememberPagerState(
                    initialPage = activePageIndex.coerceIn(0, (pageSet.pages.size - 1).coerceAtLeast(0)),
                    pageCount = { pageSet.pages.size }
                )
                LaunchedEffect(pagerState.currentPage) {
                    activePageIndex = pagerState.currentPage
                }
                HorizontalPager(
                    state = pagerState,
                    reverseLayout = (readerMode == MangaReaderMode.PAGED_RTL),
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    ZoomablePagedImage(
                        url = pageSet.pages[page],
                        referer = pageSet.referer,
                        pageNumber = page + 1,
                        onTap = { hudVisible = !hudVisible }
                    )
                }
            }
        }

        // Tiny persistent page counter badge (visible when HUD is hidden)
        if (!hudVisible && !isLoading && pageSet.pages.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 12.dp, bottom = 10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "${activePageIndex + 1} / ${pageSet.pages.size}",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Minimal Top Reader HUD
        AnimatedVisibility(
            visible = hudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.90f), Color.Black.copy(alpha = 0.45f), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("manga_reader_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = manga.title,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(currentChapter?.displayTitle ?: "Chapter")
                            currentChapter?.let {
                                append(" • ")
                                append(it.source.shortTag)
                                append(" • ")
                                append(mangaLanguageByCode(it.language).shortCode)
                            }
                        },
                        color = AccentAmber,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = {
                        val next = readerMode.next()
                        readerMode = next
                        MangaProgressStore.setReaderMode(context, next)
                    },
                    modifier = Modifier.testTag("manga_reader_mode_toggle")
                ) {
                    Icon(
                        imageVector = if (readerMode == MangaReaderMode.WEBTOON) Icons.Filled.ViewAgenda else Icons.AutoMirrored.Filled.MenuBook,
                        contentDescription = "Reading Mode: ${readerMode.label}",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = {
                        val next = !dataSaver
                        dataSaver = next
                        MangaProgressStore.setDataSaver(context, next)
                    }
                ) {
                    Icon(
                        imageVector = Icons.Filled.DataSaverOn,
                        contentDescription = "Data Saver",
                        tint = if (dataSaver) Color(0xFF2DD4BF) else Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = { showLanguageDialog = true }) {
                    Icon(Icons.Filled.Language, contentDescription = "Language", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }

        // Minimal Bottom Reader HUD
        AnimatedVisibility(
            visible = hudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f), Color.Black.copy(alpha = 0.94f))
                        )
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                if (pageSet.pages.size > 1) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "${activePageIndex + 1}",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(26.dp)
                        )
                        Slider(
                            value = activePageIndex.toFloat(),
                            onValueChange = { newVal ->
                                val target = newVal.toInt().coerceIn(0, pageSet.pages.lastIndex)
                                activePageIndex = target
                                if (readerMode == MangaReaderMode.WEBTOON) {
                                    scope.launch { listState.scrollToItem(target) }
                                }
                            },
                            valueRange = 0f..pageSet.pages.lastIndex.toFloat().coerceAtLeast(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = CinematicRed,
                                activeTrackColor = CinematicRed,
                                inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${pageSet.pages.size}",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            textAlign = TextAlign.End,
                            modifier = Modifier.width(26.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { goPrevChapter() }, enabled = canGoPrev) {
                        Icon(
                            Icons.AutoMirrored.Filled.NavigateBefore,
                            contentDescription = "Previous Chapter",
                            tint = if (canGoPrev) Color.White else Color.White.copy(alpha = 0.28f)
                        )
                    }
                    Surface(
                        color = ObsidianCard.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                    ) {
                        Text(
                            text = readerMode.label,
                            color = Color.White,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    IconButton(onClick = { goNextChapter() }, enabled = canGoNext) {
                        Icon(
                            Icons.AutoMirrored.Filled.NavigateNext,
                            contentDescription = "Next Chapter",
                            tint = if (canGoNext) Color.White else Color.White.copy(alpha = 0.28f)
                        )
                    }
                }
            }
        }
    }

    if (showLanguageDialog) {
        val currentLang = currentChapter?.language ?: MangaProgressStore.getLanguage(context)
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            containerColor = ObsidianCard,
            title = { Text("Chapter Language", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(SUPPORTED_MANGA_LANGUAGES) { lang ->
                        val selected = lang.code.equals(currentLang, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) CinematicRed.copy(alpha = 0.2f) else Color.Transparent)
                                .clickable {
                                    MangaProgressStore.setLanguage(context, lang.code)
                                    showLanguageDialog = false
                                    onLanguageChangeRequested(lang.code)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${lang.label} (${lang.shortCode})",
                                color = if (selected) CinematicRed else TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            )
                            if (selected) {
                                Icon(Icons.Filled.Check, contentDescription = null, tint = CinematicRed, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguageDialog = false }) {
                    Text("Close", color = CinematicRed)
                }
            }
        )
    }
}

@Composable
private fun ZoomablePagedImage(
    url: String,
    referer: String,
    pageNumber: Int,
    onTap: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        if (scale > 1.2f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.2f
                        }
                    }
                )
            }
            .pointerInput(scale) {
                if (scale > 1.05f) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val newScale = (scale * zoom).coerceIn(1f, 3.2f)
                        scale = newScale
                        if (newScale <= 1.05f) {
                            offset = Offset.Zero
                        } else {
                            val maxX = (size.width * (newScale - 1f)) / 2f
                            val maxY = (size.height * (newScale - 1f)) / 2f
                            offset = Offset(
                                (offset.x + pan.x).coerceIn(-maxX, maxX),
                                (offset.y + pan.y).coerceIn(-maxY, maxY)
                            )
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        MangaPageImage(
            url = url,
            referer = referer,
            pageNumber = pageNumber,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                }
        )
    }
}

@Composable
private fun MangaPageImage(
    url: String,
    referer: String,
    pageNumber: Int,
    contentScale: ContentScale,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var retryToken by remember { mutableIntStateOf(0) }
    val request = remember(url, referer, retryToken) {
        ImageRequest.Builder(context)
            .data(url)
            .crossfade(true)
            .apply {
                if (referer.isNotBlank()) addHeader("Referer", referer)
                addHeader("User-Agent", "Mozilla/5.0 (Android 14; Mobile) RonBox/1.17")
            }
            .build()
    }
    SubcomposeAsyncImage(
        model = request,
        contentDescription = "Page $pageNumber",
        contentScale = contentScale,
        modifier = modifier,
        loading = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .background(Color(0xFF0A0F18)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(
                        color = CinematicRed.copy(alpha = 0.7f),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Page $pageNumber", color = TextSecondary, fontSize = 10.sp)
                }
            }
        },
        error = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .background(Color(0xFF0D1420))
                    .clickable { retryToken++ },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Retry page", tint = CinematicRed, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Page $pageNumber failed • Tap to retry", color = TextSecondary, fontSize = 11.sp)
                }
            }
        }
    )
}

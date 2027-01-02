package com.ronbox.ui.manga

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.ronbox.data.model.MangaChapter
import com.ronbox.data.model.MangaItem
import com.ronbox.data.model.MangaReadingProgress
import com.ronbox.data.model.MangaSource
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

private data class ReaderSession(
    val manga: MangaItem,
    val chapters: List<MangaChapter>,
    val chapterIndex: Int,
    val pageIndex: Int
)

@Composable
fun MangaRootShell(
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    var selectedLanguage by remember { mutableStateOf(MangaProgressStore.getLanguage(context)) }
    var selectedSource by remember { mutableStateOf(MangaSource.ALL) }
    var isSearchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var submittedQuery by remember { mutableStateOf("") }

    var isLoading by remember { mutableStateOf(true) }
    var trendingItems by remember { mutableStateOf<List<MangaItem>>(emptyList()) }
    var latestItems by remember { mutableStateOf<List<MangaItem>>(emptyList()) }
    var searchResults by remember { mutableStateOf<List<MangaItem>>(emptyList()) }
    var continueList by remember { mutableStateOf(MangaProgressStore.loadAllProgress(context)) }

    var selectedManga by remember { mutableStateOf<MangaItem?>(null) }
    var readerSession by remember { mutableStateOf<ReaderSession?>(null) }

    LaunchedEffect(selectedLanguage, selectedSource) {
        isLoading = true
        val (trend, latest) = MangaMultiSourceClient.fetchHomeCatalog(selectedLanguage, selectedSource)
        trendingItems = trend
        latestItems = latest
        isLoading = false
    }

    LaunchedEffect(submittedQuery, selectedLanguage, selectedSource) {
        if (submittedQuery.isBlank()) {
            searchResults = emptyList()
        } else {
            isLoading = true
            searchResults = MangaMultiSourceClient.searchMultiSource(submittedQuery, selectedLanguage, selectedSource)
            isLoading = false
        }
    }

    LaunchedEffect(readerSession, selectedManga) {
        continueList = MangaProgressStore.loadAllProgress(context)
    }

    Box(modifier = Modifier.fillMaxSize().background(ObsidianDark)) {
        // Main Browse Feed
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            // Sleek Editorial Header
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = buildAnnotatedString {
                            append("RON")
                            withStyle(SpanStyle(color = AccentAmber)) { append("MANGA") }
                        },
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.5.sp,
                        color = TextPrimary
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                isSearchOpen = !isSearchOpen
                                if (!isSearchOpen) {
                                    searchQuery = ""
                                    submittedQuery = ""
                                }
                            },
                            modifier = Modifier.testTag("manga_search_toggle")
                        ) {
                            Icon(
                                if (isSearchOpen) Icons.Filled.Close else Icons.Filled.Search,
                                contentDescription = "Search Manga",
                                tint = TextPrimary
                            )
                        }
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("manga_settings_button")
                        ) {
                            Icon(
                                Icons.Filled.Settings,
                                contentDescription = "Settings / Switch Provider",
                                tint = TextPrimary
                            )
                        }
                    }
                }
            }

            // Expandable Search Field
            if (isSearchOpen) {
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search manga across MangaDex, ComicK, MAL...", fontSize = 12.sp, color = TextSecondary) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submittedQuery = searchQuery.trim() }),
                        trailingIcon = {
                            IconButton(onClick = { submittedQuery = searchQuery.trim() }) {
                                Icon(Icons.Filled.Search, contentDescription = "Run search", tint = CinematicRed)
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CinematicRed,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedContainerColor = ObsidianCard,
                            unfocusedContainerColor = ObsidianCard
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag("manga_search_input")
                    )
                }
            }

            // Language Chips
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 6.dp)
                ) {
                    items(SUPPORTED_MANGA_LANGUAGES) { lang ->
                        val selected = selectedLanguage == lang.code
                        FilterChip(
                            selected = selected,
                            onClick = {
                                selectedLanguage = lang.code
                                MangaProgressStore.setLanguage(context, lang.code)
                            },
                            label = {
                                Text(
                                    text = "${lang.shortCode} • ${lang.label}",
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CinematicRed,
                                selectedLabelColor = Color.White,
                                containerColor = ObsidianCard,
                                labelColor = TextSecondary
                            ),
                            border = null
                        )
                    }
                }
            }

            // Source Filter Chips
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)
                ) {
                    items(MangaSource.entries) { src ->
                        val selected = selectedSource == src
                        Surface(
                            color = if (selected) AccentAmber.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .border(
                                    0.75.dp,
                                    if (selected) AccentAmber else Color.White.copy(alpha = 0.12f),
                                    RoundedCornerShape(16.dp)
                                )
                                .clickable { selectedSource = src }
                        ) {
                            Text(
                                text = src.displayName,
                                color = if (selected) AccentAmber else TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }

            if (isLoading && trendingItems.isEmpty() && searchResults.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = CinematicRed, strokeWidth = 2.5.dp, modifier = Modifier.size(30.dp))
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                "Syncing MangaDex, ComicK & MAL...",
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            } else if (submittedQuery.isNotBlank()) {
                item {
                    Text(
                        text = "Results for \"$submittedQuery\" (${searchResults.size})",
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                if (searchResults.isEmpty()) {
                    item {
                        Text(
                            text = "No manga found. Try another title or switch source to All Sources.",
                            color = TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp)
                        )
                    }
                } else {
                    items(searchResults.chunked(3)) { rowItems ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowItems.forEach { manga ->
                                MangaGridCard(
                                    manga = manga,
                                    modifier = Modifier.weight(1f),
                                    onClick = { selectedManga = manga }
                                )
                            }
                            repeat(3 - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            } else {
                // Hero Featured Banner
                val featured = trendingItems.firstOrNull()
                if (featured != null) {
                    item {
                        FeaturedMangaHero(
                            manga = featured,
                            onReadClick = { selectedManga = featured }
                        )
                    }
                }

                // Continue Reading Strip
                if (continueList.isNotEmpty()) {
                    item {
                        SectionHeader("Continue Reading")
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(continueList.take(10), key = { it.mangaKey }) { prog ->
                                ContinueReadingCard(
                                    progress = prog,
                                    onClick = {
                                        val src = MangaSource.fromId(prog.sourceId)
                                        selectedManga = MangaItem(
                                            key = prog.mangaKey,
                                            title = prog.title,
                                            coverUrl = prog.coverUrl,
                                            primarySource = src,
                                            sourceIds = mapOf(src to prog.sourceMangaId),
                                            latestChapter = prog.chapterNumber
                                        )
                                    }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }
                }

                // Trending Now Shelf
                if (trendingItems.isNotEmpty()) {
                    item {
                        SectionHeader("Trending • ${mangaLanguageByCode(selectedLanguage).label}")
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(trendingItems, key = { it.key }) { manga ->
                                MangaGridCard(
                                    manga = manga,
                                    modifier = Modifier.width(124.dp),
                                    onClick = { selectedManga = manga }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(18.dp))
                    }
                }

                // Latest Updates Grid
                if (latestItems.isNotEmpty()) {
                    item {
                        SectionHeader("Latest Chapters")
                    }
                    items(latestItems.chunked(3)) { rowItems ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowItems.forEach { manga ->
                                MangaGridCard(
                                    manga = manga,
                                    modifier = Modifier.weight(1f),
                                    onClick = { selectedManga = manga }
                                )
                            }
                            repeat(3 - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // Detail Overlay
        AnimatedVisibility(
            visible = selectedManga != null && readerSession == null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            selectedManga?.let { manga ->
                MangaDetailScreen(
                    manga = manga,
                    initialLanguage = selectedLanguage,
                    onBack = { selectedManga = null },
                    onStartReading = { chapters, startIdx, startPage ->
                        readerSession = ReaderSession(manga, chapters, startIdx, startPage)
                    }
                )
            }
        }

        // Reader Overlay
        AnimatedVisibility(
            visible = readerSession != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            readerSession?.let { session ->
                MangaReaderScreen(
                    manga = session.manga,
                    chapters = session.chapters,
                    initialChapterIndex = session.chapterIndex,
                    initialPageIndex = session.pageIndex,
                    onLanguageChangeRequested = { newLang ->
                        selectedLanguage = newLang
                        readerSession = null
                    },
                    onBack = { readerSession = null }
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        color = TextPrimary,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

@Composable
private fun FeaturedMangaHero(
    manga: MangaItem,
    onReadClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .height(230.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(ObsidianCard)
            .clickable { onReadClick() }
    ) {
        AsyncImage(
            model = manga.coverUrl,
            contentDescription = manga.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.15f), Color.Black.copy(alpha = 0.65f), Color(0xFF0A0F18))
                    )
                )
        )
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            manga.sourceIds.keys.take(3).forEach { src ->
                Surface(color = Color.Black.copy(alpha = 0.65f), shape = RoundedCornerShape(8.dp)) {
                    Text(
                        text = src.shortTag,
                        color = AccentAmber,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(16.dp)
        ) {
            Text(
                text = manga.title,
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (manga.genres.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = manga.genres.take(3).joinToString(" • "),
                    color = TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Surface(color = CinematicRed, shape = RoundedCornerShape(18.dp)) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Read Now", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ContinueReadingCard(
    progress: MangaReadingProgress,
    onClick: () -> Unit
) {
    val fraction = if (progress.totalPages > 0) {
        ((progress.pageIndex + 1).toFloat() / progress.totalPages.toFloat()).coerceIn(0f, 1f)
    } else 0f
    Column(
        modifier = Modifier
            .width(118.dp)
            .clickable { onClick() }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f)
                .clip(RoundedCornerShape(10.dp))
                .background(ObsidianCard)
        ) {
            AsyncImage(
                model = progress.coverUrl,
                contentDescription = progress.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "Ch. ${progress.chapterNumber.ifBlank { "?" }} • ${progress.pageIndex + 1}/${progress.totalPages}",
                    color = AccentAmber,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { fraction },
            color = CinematicRed,
            trackColor = Color.White.copy(alpha = 0.14f),
            modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp))
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = progress.title,
            color = TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MangaGridCard(
    manga: MangaItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier.clickable { onClick() }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .clip(RoundedCornerShape(10.dp))
                .background(ObsidianCard)
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(manga.coverUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = manga.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                manga.sourceIds.keys.take(2).forEach { src ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = src.shortTag,
                            color = if (src == MangaSource.MANGADEX) AccentAmber else Color(0xFF2DD4BF),
                            fontSize = 8.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
            if (manga.latestChapter.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(CinematicRed.copy(alpha = 0.88f))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "Ch.${manga.latestChapter}",
                        color = Color.White,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = manga.title,
            color = TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            lineHeight = 13.sp,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun MangaDetailScreen(
    manga: MangaItem,
    initialLanguage: String,
    onBack: () -> Unit,
    onStartReading: (chapters: List<MangaChapter>, chapterIndex: Int, pageIndex: Int) -> Unit
) {
    val context = LocalContext.current
    var selectedLang by remember { mutableStateOf(initialLanguage) }
    var preferredSource by remember {
        mutableStateOf(
            if (manga.primarySource == MangaSource.COMICK) MangaSource.COMICK else MangaSource.MANGADEX
        )
    }
    var activeSource by remember { mutableStateOf(preferredSource) }
    var chapters by remember { mutableStateOf<List<MangaChapter>>(emptyList()) }
    var isLoadingChapters by remember { mutableStateOf(true) }
    var sortNewestFirst by remember { mutableStateOf(true) }
    var expandedDesc by remember { mutableStateOf(false) }

    val savedProgress = remember(manga.key) { MangaProgressStore.progressFor(context, manga.key) }

    BackHandler { onBack() }

    LaunchedEffect(manga.key, selectedLang, preferredSource) {
        isLoadingChapters = true
        val (resolvedSrc, fetched) = MangaMultiSourceClient.fetchChapters(
            manga = manga,
            language = selectedLang,
            preferredSource = preferredSource
        )
        activeSource = resolvedSrc
        chapters = fetched
        isLoadingChapters = false
    }

    val sortedChapters = remember(chapters, sortNewestFirst) {
        if (sortNewestFirst) chapters.sortedByDescending { it.numericOrder }
        else chapters.sortedBy { it.numericOrder }
    }

    Box(modifier = Modifier.fillMaxSize().background(ObsidianDark)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 86.dp)
        ) {
            // Backdrop + Cover Header
            item {
                Box(modifier = Modifier.fillMaxWidth().height(250.dp)) {
                    AsyncImage(
                        model = manga.coverUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Black.copy(alpha = 0.45f), ObsidianDark.copy(alpha = 0.85f), ObsidianDark)
                                )
                            )
                    )
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .statusBarsPadding()
                            .padding(8.dp)
                            .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                            .testTag("manga_detail_back")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        AsyncImage(
                            model = manga.coverUrl,
                            contentDescription = manga.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(102.dp)
                                .aspectRatio(0.68f)
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = manga.title,
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = listOfNotNull(
                                    manga.status.takeIf { it.isNotBlank() },
                                    manga.year.takeIf { it.isNotBlank() },
                                    manga.rating.takeIf { it.isNotBlank() }?.let { "★ $it" }
                                ).joinToString(" • "),
                                color = AccentAmber,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (manga.author.isNotBlank()) {
                                Text(
                                    text = manga.author,
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Synopsis
            if (manga.description.isNotBlank()) {
                item {
                    Text(
                        text = manga.description.replace(Regex("<[^>]*>"), ""),
                        color = TextSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        maxLines = if (expandedDesc) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .clickable { expandedDesc = !expandedDesc }
                    )
                }
            }

            // Source Switcher
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Source:", color = TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    listOf(MangaSource.MANGADEX, MangaSource.COMICK).forEach { src ->
                        val selected = activeSource == src
                        Surface(
                            color = if (selected) CinematicRed else ObsidianCard,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.clickable { preferredSource = src }
                        ) {
                            Text(
                                text = src.displayName,
                                color = if (selected) Color.White else TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            // Language Switcher
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    items(SUPPORTED_MANGA_LANGUAGES) { lang ->
                        val selected = selectedLang.equals(lang.code, ignoreCase = true)
                        Surface(
                            color = if (selected) AccentAmber.copy(alpha = 0.22f) else ObsidianCard,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .border(0.75.dp, if (selected) AccentAmber else Color.Transparent, RoundedCornerShape(12.dp))
                                .clickable {
                                    selectedLang = lang.code
                                    MangaProgressStore.setLanguage(context, lang.code)
                                }
                        ) {
                            Text(
                                text = "${lang.shortCode} ${lang.label}",
                                color = if (selected) AccentAmber else TextSecondary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            // Chapter Header
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${sortedChapters.size} Chapters (${activeSource.shortTag})",
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = { sortNewestFirst = !sortNewestFirst }) {
                        Icon(Icons.Filled.SwapVert, contentDescription = "Sort Chapters", tint = TextPrimary, modifier = Modifier.size(20.dp))
                    }
                }
            }

            if (isLoadingChapters) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = CinematicRed, strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
                    }
                }
            } else if (sortedChapters.isEmpty()) {
                item {
                    Text(
                        text = "No chapters found in ${mangaLanguageByCode(selectedLang).label}. Try switching Language or Source above.",
                        color = TextSecondary,
                        fontSize = 12.5.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp)
                    )
                }
            } else {
                itemsIndexed(sortedChapters, key = { _, ch -> "${ch.source.id}_${ch.id}" }) { index, ch ->
                    val isLastRead = savedProgress?.chapterId == ch.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 3.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isLastRead) CinematicRed.copy(alpha = 0.16f) else ObsidianCard)
                            .clickable {
                                onStartReading(sortedChapters, index, if (isLastRead) savedProgress.pageIndex else 0)
                            }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ch.displayTitle,
                                color = if (isLastRead) AccentAmber else TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = if (isLastRead) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val meta = listOfNotNull(
                                ch.groupName.takeIf { it.isNotBlank() },
                                ch.publishedAt.takeIf { it.isNotBlank() },
                                if (ch.pagesCount > 0) "${ch.pagesCount}p" else null
                            ).joinToString(" • ")
                            if (meta.isNotBlank()) {
                                Text(meta, color = TextSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (isLastRead) {
                            Text("Resume", color = AccentAmber, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Start / Resume FAB
        if (sortedChapters.isNotEmpty()) {
            val resumeIdx = savedProgress?.let { p -> sortedChapters.indexOfFirst { it.id == p.chapterId } } ?: -1
            val targetIdx = if (resumeIdx >= 0) resumeIdx else sortedChapters.lastIndex
            val targetPage = if (resumeIdx >= 0) savedProgress?.pageIndex ?: 0 else 0
            val label = if (resumeIdx >= 0) "Continue Ch. ${savedProgress?.chapterNumber}" else "Start Reading"

            ExtendedFloatingActionButton(
                onClick = { onStartReading(sortedChapters, targetIdx, targetPage) },
                containerColor = CinematicRed,
                contentColor = Color.White,
                icon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
                text = { Text(label, fontWeight = FontWeight.Bold) },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(16.dp)
                    .testTag("manga_start_reading_fab")
            )
        }
    }
}

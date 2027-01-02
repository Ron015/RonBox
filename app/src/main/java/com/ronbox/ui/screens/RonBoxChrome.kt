package com.ronbox.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ronbox.R
import com.ronbox.ui.theme.*
import com.ronbox.ui.viewmodel.MovieViewModel

@Composable
fun RonBoxTopBar(
    activeTab: String,
    isLoggedIn: Boolean,
    onSearchClick: () -> Unit,
    onHistoryClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    Surface(
        color = ObsidianDark.copy(alpha = 0.96f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(58.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Brand identity
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_popup_logo),
                        contentDescription = "RonBox Logo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(
                                width = 1.dp,
                                color = AccentAmber.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(10.dp)
                            )
                    )
                    Column {
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = TextPrimary, fontWeight = FontWeight.ExtraBold)) {
                                    append("Ron")
                                }
                                withStyle(SpanStyle(color = AccentAmber, fontWeight = FontWeight.ExtraBold)) {
                                    append("Box")
                                }
                            },
                            fontSize = 19.sp,
                            letterSpacing = 0.3.sp
                        )
                        val subtitle = when (activeTab) {
                            "search" -> "Discover & Search"
                            "livetv" -> "Live Channels"
                            "download" -> "Download/RonBox"
                            "profile" -> "Account & Library"
                            else -> "v2.2"
                        }
                        if (subtitle.isNotEmpty()) {
                            Text(
                                text = subtitle,
                                fontSize = 10.sp,
                                color = TextSecondary,
                                lineHeight = 11.sp
                            )
                        }
                    }
                }

                // Right actions: Search, History & Settings on top bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = onSearchClick,
                        modifier = Modifier.testTag("top_search_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (activeTab == "search") CinematicRed.copy(alpha = 0.22f)
                                    else ObsidianCard
                                )
                                .border(
                                    1.dp,
                                    if (activeTab == "search") AccentAmber.copy(alpha = 0.55f)
                                    else Color.White.copy(alpha = 0.1f),
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = "Search",
                                tint = if (activeTab == "search") AccentAmber else TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onHistoryClick,
                        modifier = Modifier.testTag("top_history_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(ObsidianCard)
                                .border(
                                    1.dp,
                                    Color.White.copy(alpha = 0.1f),
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.History,
                                contentDescription = "Watch History",
                                tint = TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onSettingsClick,
                        modifier = Modifier.testTag("top_settings_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(ObsidianCard)
                                .border(
                                    1.dp,
                                    Color.White.copy(alpha = 0.1f),
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = "Settings",
                                tint = TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
            HorizontalDivider(
                thickness = 1.dp,
                color = AccentAmber.copy(alpha = 0.10f)
            )
        }
    }
}

private data class RonBoxNavItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

@Composable
fun RonBoxFloatingBottomBar(
    activeTab: String,
    isForceUpdateActive: Boolean,
    onSelectTab: (String) -> Unit
) {
    val items = remember(isForceUpdateActive) {
        if (isForceUpdateActive) {
            listOf(
                RonBoxNavItem("download", "Downloads", Icons.Filled.Download, Icons.Outlined.Download, "nav_download")
            )
        } else {
            listOf(
                RonBoxNavItem("home", "Home", Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
                RonBoxNavItem("livetv", "Live TV", Icons.Filled.LiveTv, Icons.Outlined.LiveTv, "nav_livetv"),
                RonBoxNavItem("download", "Downloads", Icons.Filled.Download, Icons.Outlined.Download, "nav_download"),
                RonBoxNavItem("profile", "Profile", Icons.Filled.Person, Icons.Outlined.Person, "nav_profile")
            )
        }
    }

    val selectedIndex = items.indexOfFirst { it.route == activeTab }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 40.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 216.dp, max = 300.dp),
            shape = RoundedCornerShape(26.dp),
            color = Color(0xFF0D1726),
            border = BorderStroke(
                width = 1.dp,
                color = AccentAmber.copy(alpha = 0.22f)
            )
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                val itemWidth = maxWidth / items.size
                val density = androidx.compose.ui.platform.LocalDensity.current
                val itemWidthPx = with(density) { itemWidth.toPx() }
                val targetX = if (selectedIndex >= 0) itemWidthPx * selectedIndex else 0f
                val indicatorTranslationX by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = targetX,
                    animationSpec = androidx.compose.animation.core.tween(durationMillis = 140),
                    label = "nav_indicator_x"
                )

                if (selectedIndex >= 0) {
                    Box(
                        modifier = Modifier
                            .width(itemWidth)
                            .fillMaxHeight()
                            .graphicsLayer { translationX = indicatorTranslationX }
                            .padding(horizontal = 6.dp, vertical = 5.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(CinematicRed.copy(alpha = 0.22f))
                            .border(
                                width = 1.dp,
                                color = AccentAmber.copy(alpha = 0.36f),
                                shape = RoundedCornerShape(20.dp)
                            )
                    )
                }

                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items.forEach { item ->
                        val isSelected = activeTab == item.route

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { onSelectTab(item.route) }
                                .testTag(item.testTag),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isSelected) item.selectedIcon else item.unselectedIcon,
                                contentDescription = item.label,
                                tint = if (isSelected) AccentAmber else TextSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RonBoxProfileScreen(
    viewModel: MovieViewModel,
    onBack: () -> Unit,
    onNavigateToWatchlist: () -> Unit,
    onNavigateToHistory: () -> Unit
) {
    val context = LocalContext.current
    var showAuthSheet by remember { mutableStateOf(false) }

    BackHandler {
        if (showAuthSheet) showAuthSheet = false else onBack()
    }

    if (showAuthSheet) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianDark)
                .padding(horizontal = 16.dp)
        ) {
            AuthSheet(
                viewModel = viewModel,
                onDismiss = { showAuthSheet = false }
            )
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        // Header: Profile only
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("profile_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = TextPrimary
                )
            }
            Text(
                text = "Profile",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Account Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = ObsidianCard),
            border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.22f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(CrimsonRed, AccentAmber)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Person,
                        contentDescription = "User Avatar",
                        tint = Color.White,
                        modifier = Modifier.size(38.dp)
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = if (viewModel.isLoggedIn) {
                        viewModel.currentUserProfile?.nickname?.ifBlank { null }
                            ?: viewModel.currentUserProfile?.username?.ifBlank { null }
                            ?: "RonBox Member"
                    } else {
                        "RonBox Guest"
                    },
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = if (viewModel.isLoggedIn) {
                        viewModel.currentUserProfile?.username?.ifBlank { null }
                            ?: "Signed in"
                    } else {
                        "Sign in to sync your profile & history"
                    },
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(16.dp))
                if (viewModel.isLoggedIn) {
                    OutlinedButton(
                        onClick = {
                            viewModel.logoutUser {
                                Toast.makeText(context, "Signed out", Toast.LENGTH_SHORT).show()
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CinematicRed.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text("Sign Out", color = AccentAmber, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Button(
                        onClick = { showAuthSheet = true },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CinematicRed),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("profile_signin_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sign In / Create Account", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "My Library",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = AccentAmber,
            modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = ObsidianCard)
        ) {
            Column {
                ProfileRow(Icons.Filled.Bookmark, "Watchlist", "Saved movies, series & anime", onNavigateToWatchlist)
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 14.dp))
                ProfileRow(Icons.Filled.History, "Watch History", "Resume where you left off", onNavigateToHistory)
            }
        }

        Spacer(modifier = Modifier.height(90.dp))
    }
}

@Composable
private fun ProfileRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = title, tint = AccentAmber, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = TextSecondary, fontSize = 12.sp)
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
    }
}

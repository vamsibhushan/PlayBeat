package com.example.playbeat.ui.screens

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.util.Log
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.example.playbeat.R
import com.example.playbeat.data.model.Song
import com.example.playbeat.ui.navigation.Destinations
import com.example.playbeat.viewmodel.HomeScreenViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun HomeScreen(
    navController: NavController,
    onSongClick: (Song) -> Unit,
    viewModel: HomeScreenViewModel = hiltViewModel()
) {
    val isLoading by viewModel.isLoading.collectAsState()
    val isNewUser by viewModel.isNewUser.collectAsState()
    val localSongs by viewModel.localSongs.collectAsState()
    val onlineSongs by viewModel.onlineSongs.collectAsState()
    val context = LocalContext.current
    var downloadingIds by remember { mutableStateOf(setOf<Long>()) }
    val scope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    var showFavoritesOnly by remember { mutableStateOf(false) }

    // Add state for section selection
    var selectedSection by remember { mutableStateOf("Local") }

    // Filter songs based on search query and favorites toggle
    val filteredLocalSongs by remember(localSongs, searchQuery, showFavoritesOnly) {
        derivedStateOf {
            localSongs.filter { song ->
                val matchesSearch = song.title.contains(searchQuery, ignoreCase = true) ||
                        song.artist.contains(searchQuery, ignoreCase = true)
                val matchesFavorites = !showFavoritesOnly || song.isFavorite
                matchesSearch && matchesFavorites
            }
        }
    }

    val filteredOnlineSongs by remember(onlineSongs, searchQuery, showFavoritesOnly) {
        derivedStateOf {
            onlineSongs.filter { song ->
                val matchesSearch = song.title.contains(searchQuery, ignoreCase = true) ||
                        song.artist.contains(searchQuery, ignoreCase = true)
                val matchesFavorites = !showFavoritesOnly || song.isFavorite
                matchesSearch && matchesFavorites
            }
        }
    }

    // Download receiver implementation remains the same...
    val downloadReceiver = remember {
        object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == DownloadManager.ACTION_DOWNLOAD_COMPLETE) {
                    val downloadId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1)
                    if (downloadId == -1L) return

                    downloadingIds = downloadingIds - downloadId

                    val downloadManager = context?.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
                        ?: return

                    val query = DownloadManager.Query().setFilterById(downloadId)
                    val cursor = downloadManager.query(query)

                    try {
                        if (cursor.moveToFirst()) {
                            val statusIndex = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                            val reasonIndex = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)

                            when (cursor.getInt(statusIndex)) {
                                DownloadManager.STATUS_SUCCESSFUL -> {
                                    Toast.makeText(context, "Download completed successfully!", Toast.LENGTH_SHORT).show()
                                }
                                DownloadManager.STATUS_FAILED -> {
                                    val reason = if (reasonIndex != -1) cursor.getInt(reasonIndex) else 0
                                    val errorMessage = when (reason) {
                                        DownloadManager.ERROR_CANNOT_RESUME -> "Cannot resume download"
                                        DownloadManager.ERROR_DEVICE_NOT_FOUND -> "Storage device not found"
                                        DownloadManager.ERROR_FILE_ERROR -> "File error"
                                        DownloadManager.ERROR_HTTP_DATA_ERROR -> "Network error"
                                        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Insufficient storage space"
                                        DownloadManager.ERROR_TOO_MANY_REDIRECTS -> "Too many redirects"
                                        DownloadManager.ERROR_UNHANDLED_HTTP_CODE -> "Unhandled HTTP code"
                                        DownloadManager.ERROR_UNKNOWN -> "Unknown error"
                                        else -> "Download failed"
                                    }
                                    Toast.makeText(context, errorMessage, Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    } finally {
                        cursor.close()
                    }
                }
            }
        }
    }

    // Register download receiver
    DisposableEffect(Unit) {
        val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        context.registerReceiver(downloadReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        onDispose {
            try {
                context.unregisterReceiver(downloadReceiver)
            } catch (e: Exception) {
                Log.e("HomeScreen", "Error unregistering receiver", e)
            }
        }
    }

    // Check storage permission function remains the same...
    fun checkStoragePermission(onGranted: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            onGranted()
        } else {
            if (ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) == PackageManager.PERMISSION_GRANTED) {
                onGranted()
            } else {
                Toast.makeText(
                    context,
                    "Storage permission required to download songs",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // Download handler function remains the same...
    val handleDownload = { song: Song ->
        checkStoragePermission {
            try {
                val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                val uri = Uri.parse(song.url)
                val filename = "${song.title}_${song.artist}.mp3".replace(Regex("[^a-zA-Z0-9._-]"), "_")

                val request = DownloadManager.Request(uri).apply {
                    setTitle("Downloading ${song.title}")
                    setDescription("Downloading song by ${song.artist}")
                    setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        setDestinationInExternalPublicDir(Environment.DIRECTORY_MUSIC, filename)
                    } else {
                        val path = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
                        setDestinationUri(Uri.withAppendedPath(Uri.fromFile(path), filename))
                    }
                }

                val downloadId = downloadManager.enqueue(request)
                downloadingIds = downloadingIds + downloadId

                Toast.makeText(context, "Starting download: ${song.title}", Toast.LENGTH_SHORT).show()

                scope.launch(Dispatchers.IO) {
                    var downloading = true
                    var lastProgressUpdate = 0

                    while (downloading) {
                        val query = DownloadManager.Query().setFilterById(downloadId)
                        val cursor = downloadManager.query(query)

                        try {
                            if (cursor.moveToFirst()) {
                                val bytesDownloaded = cursor.getLong(
                                    cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                                )
                                val bytesTotal = cursor.getLong(
                                    cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                                )

                                when (cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                                    DownloadManager.STATUS_FAILED -> {
                                        downloading = false
                                    }
                                    DownloadManager.STATUS_SUCCESSFUL -> {
                                        downloading = false
                                    }
                                    DownloadManager.STATUS_RUNNING -> {
                                        if (bytesTotal > 0) {
                                            val progress = (bytesDownloaded * 100L / bytesTotal).toInt()
                                            if (progress >= lastProgressUpdate + 20) {
                                                withContext(Dispatchers.Main) {
                                                    Toast.makeText(
                                                        context,
                                                        "Downloading ${song.title}: $progress%",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                                lastProgressUpdate = progress
                                            }
                                        }
                                    }
                                }
                            } else {
                                downloading = false
                            }
                        } finally {
                            cursor.close()
                        }
                        delay(1000)
                    }
                }
            } catch (e: Exception) {
                Log.e("HomeScreen", "Download error", e)
                Toast.makeText(context, "Error starting download: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            isLoading -> {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            isNewUser -> {
                NewUserScreen(navController)
            }
            localSongs.isEmpty() && onlineSongs.isEmpty() -> {
                Text(
                    text = "No songs available",
                    modifier = Modifier.align(Alignment.Center),
                    style = MaterialTheme.typography.bodyLarge
                )
            }
            else -> {
                Column {
                    // Search and Filter Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier
                                .weight(1f)
                                .border(
                                    width = 1.dp,
                                    color = Color.Black,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .background(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(8.dp)
                                ),
                            placeholder = { Text("Search songs...") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Search"
                                )
                            },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            )
                        )

                        IconButton(
                            onClick = { showFavoritesOnly = !showFavoritesOnly },
                            modifier = Modifier
                                .background(
                                    color = if (showFavoritesOnly) Color.Black
                                    else MaterialTheme.colorScheme.surface,
                                    shape = CircleShape
                                )
                        ) {
                            Icon(
                                imageVector = if (showFavoritesOnly)
                                    Icons.Filled.Favorite
                                else
                                    Icons.Outlined.FavoriteBorder,
                                contentDescription = "Toggle Favorites",
                                        tint = if (showFavoritesOnly)
                                    Color(0xFFE91E63)
                                else
                                    MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    // Section Toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("Local", "Online").forEach { section ->
                            Button(
                                onClick = { selectedSection = section },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (selectedSection == section)
                                        Color.Black
                                    else
                                        MaterialTheme.colorScheme.surface
                                )
                            ) {
                                Text(
                                    text = "$section Songs",
                                    color = if (selectedSection == section)
                                        MaterialTheme.colorScheme.onPrimary
                                    else
                                        MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        when (selectedSection) {
                            "Local" -> {
                                if (filteredLocalSongs.isEmpty()) {
                                    item {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(16.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = if (showFavoritesOnly)
                                                    "No favorite local songs found"
                                                else
                                                    "No local songs match your search",
                                                style = MaterialTheme.typography.bodyLarge,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                } else {
                                    items(filteredLocalSongs.size) { index ->
                                        val song = filteredLocalSongs[index]
                                        MusicItem(
                                            song = song,
                                            onSongClick = { onSongClick(song) },
                                            onToggleFavorite = { viewModel.toggleFavorite(song) },
                                            showDownload = false
                                        )
                                    }
                                }
                            }
                            "Online" -> {
                                if (filteredOnlineSongs.isEmpty()) {
                                    item {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(16.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = if (showFavoritesOnly)
                                                    "No favorite online songs found"
                                                else
                                                    "No online songs match your search",
                                                style = MaterialTheme.typography.bodyLarge,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                } else {
                                    items(filteredOnlineSongs.size) { index ->
                                        val song = filteredOnlineSongs[index]
                                        MusicItem(
                                            song = song,
                                            onSongClick = { onSongClick(song) },
                                            onToggleFavorite = { viewModel.toggleFavorite(song) },
                                            showDownload = true,
                                            onDownload = { handleDownload(song) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicItem(
    song: Song,
    onSongClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    showDownload: Boolean,
    onDownload: (() -> Unit)? = null
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp)
            .clickable(onClick = onSongClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(4.dp)
    ) {
        Row(
            modifier = Modifier
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = song.artwork,
                contentDescription = "Album Art",
                placeholder = painterResource(id = R.drawable.default_album_art),
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(8.dp)),
                contentScale = ContentScale.Crop
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (song.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = "Toggle Favorite",
                    tint = if (song.isFavorite) Color(0xFFE91E63) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }

            if (showDownload && onDownload != null) {
                IconButton(onClick = onDownload) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = "Download Song",
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }
}



@Composable
private fun NewUserScreen(navController: NavController) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF2D2D2D),
                            Color(0xFF494949),
                            Color(0xFFB0B0B0)
                        )
                    )
                )
        ) {
            Spacer(modifier = Modifier.height(20.dp))
            Card(
                modifier = Modifier
                    .fillMaxWidth(0.9f)
                    .height(300.dp)
                    .align(Alignment.Center),

                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF232323)),
                elevation = CardDefaults.elevatedCardElevation(8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),

                    verticalArrangement = Arrangement.SpaceEvenly,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.logo),
                        contentDescription = "Welcome Logo",
                        modifier = Modifier
                            .size(100.dp)
                            .background(Color(0xFF232323), shape = RoundedCornerShape(8.dp))
                            .padding(8.dp),
                        contentScale = ContentScale.Crop
                    )

                    Text(
                        text = "Welcome to PlayBeat!",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        ),
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = "Your ultimate music companion.",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = Color.Gray
                        ),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )

                    Button(
                        onClick = { navController.navigate(Destinations.PROFILE )},
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFE0E0E0),
                            contentColor = Color.DarkGray
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(0.8f)
                    ) {
                        Text(
                            text = "Get Started",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }
            }
        }
    }
}



package com.mitra.music

import android.Manifest
import android.content.ComponentName
import android.content.ContentUris
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.Slider
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

private val Background = Color(0xFF080808)
private val Gold = Color(0xFFE5B95C)
private val Card = Color(0xFF171717)
private val Muted = Color(0xFF9A9A9A)

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = durationMs.coerceAtLeast(0L) / 1000L
    return "%d:%02d".format(totalSeconds / 60L, totalSeconds % 60L)
}

private data class AudioTrack(val title: String, val artist: String, val durationMs: Long, val uri: Uri, val coverUri: Uri?)
internal data class OnlineTrack(
    val title: String,
    val artist: String,
    val streamUrl: String,
    val license: String,
    val landingPage: String
)

class MainActivity : ComponentActivity() {
    private var controller: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private val songs = mutableStateListOf<AudioTrack>()
    private val favourites = mutableStateListOf<String>()
    private val playlistNames = mutableStateListOf<String>()
    private val onlineResults = mutableStateListOf<OnlineTrack>()
    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var onlineLoading by mutableStateOf(false)
    private var onlineMessage by mutableStateOf("Search music shared under free licenses.")
    private var streamingQuality by mutableStateOf(preferences.getString("streaming_quality", "Auto") ?: "Auto")
    private var isOnlineMode by mutableStateOf(false)
    private var currentTitle by mutableStateOf("Nothing playing")
    private var isPlaying by mutableStateOf(false)
    private var currentPosition by mutableStateOf(0L)
    private var currentDuration by mutableStateOf(0L)
    private var shuffleEnabled by mutableStateOf(false)
    private var repeatEnabled by mutableStateOf(false)
    private var statusMessage by mutableStateOf("Tap Scan device to find your music.")
    private var searchQuery by mutableStateOf("")
    private var selectedLibrary by mutableStateOf("All Songs")
    private var showCreatePlaylist by mutableStateOf(false)
    private var newPlaylistName by mutableStateOf("")
    private var playlistRevision by mutableStateOf(0)

    private val preferences by lazy { getSharedPreferences("mitra_music_library", MODE_PRIVATE) }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) { shuffleEnabled = shuffleModeEnabled }
        override fun onRepeatModeChanged(repeatMode: Int) { repeatEnabled = repeatMode != Player.REPEAT_MODE_OFF }
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            currentTitle = mediaItem?.mediaMetadata?.title?.toString() ?: "Nothing playing"
        }
    }

    private val audioPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) loadSongs()
            else statusMessage = "Audio permission is needed to show songs on your device."
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        favourites.addAll(preferences.getStringSet("favourites", emptySet()) ?: emptySet())
        playlistNames.addAll(preferences.getStringSet("playlist_names", emptySet()) ?: emptySet())
        connectPlaybackService()
        setContent {
            MaterialTheme {
                MitraMusicHome(
                    songs = songs,
                    favourites = favourites,
                    playlistNames = playlistNames,
                    selectedLibrary = selectedLibrary,
                    searchQuery = searchQuery,
                    currentTitle = currentTitle,
                    isPlaying = isPlaying,
                    currentPosition = currentPosition,
                    currentDuration = currentDuration,
                    shuffleEnabled = shuffleEnabled,
                    repeatEnabled = repeatEnabled,
                    statusMessage = statusMessage,
                    showCreatePlaylist = showCreatePlaylist,
                    newPlaylistName = newPlaylistName,
                    playlistRevision = playlistRevision,
                    onlineResults = onlineResults,
                    onlineLoading = onlineLoading,
                    onlineMessage = onlineMessage,
                    isOnlineMode = isOnlineMode,
                    streamingQuality = streamingQuality,
                    onStreamingQualityChange = { quality ->
                        streamingQuality = quality
                        preferences.edit().putString("streaming_quality", quality).apply()
                    },
                    onSearchChange = { searchQuery = it },
                    onModeChange = { enabled ->
                        isOnlineMode = enabled
                        if (enabled && onlineResults.isEmpty() && !onlineLoading) loadOnlineMusic()
                    },
                    onOnlineSearch = { query -> searchOnlineMusic(query) },
                    onPlayOnline = { track -> playOnlineTrack(track) },
                    onSelectLibrary = { selectedLibrary = it },
                    onCreatePlaylistClick = { newPlaylistName = ""; showCreatePlaylist = true },
                    onPlaylistNameChange = { newPlaylistName = it },
                    onCreatePlaylist = { createPlaylist() },
                    onDismissPlaylist = { showCreatePlaylist = false },
                    onScan = { scanDeviceAudio() },
                    onPlaySong = { index -> playSong(index) },
                    onToggleFavourite = { song -> toggleFavourite(song) },
                    onAddSongToPlaylist = { song, name -> addSongToPlaylist(song, name) },
                    onRemoveSongFromPlaylist = { song, name -> removeSongFromPlaylist(song, name) },
                    onTogglePlayback = { togglePlayback() },
                    onSeek = { position -> controller?.seekTo(position) },
                    onToggleShuffle = { toggleShuffle() },
                    onToggleRepeat = { toggleRepeat() },
                    onNext = { skipNext() },
                    onPrevious = { skipPrevious() }
                )
            }
        }
        scanDeviceAudio()
    }

    private fun searchOnlineMusic(query: String) {
        val term = query.trim()
        if (term.isNotEmpty() && term.length < 2) {
            onlineMessage = "Type at least 2 letters, or leave it blank to browse all songs."
            return
        }
        loadOnlineMusic(term.ifBlank { null })
    }

    private fun loadOnlineMusic(term: String? = null) {
        activityScope.launch {
            onlineLoading = true
            onlineMessage = if (term.isNullOrBlank()) "Finding playable songs in all languages…" else "Searching songs…"
            onlineResults.clear()
            try {
                // Audius is the primary open music catalog; Internet Archive is a fallback.
                val audius = if (term.isNullOrBlank()) AudiusCatalog.browse()
                    else AudiusCatalog.search(term)
                val found = if (audius.isNotEmpty()) audius else {
                    if (term.isNullOrBlank()) InternetArchiveCatalog.browse()
                    else InternetArchiveCatalog.search(term)
                }
                onlineResults.addAll(found)
                onlineMessage = when {
                    found.isEmpty() -> "No playable tracks returned by music catalogs. Check internet and Refresh."
                    audius.isNotEmpty() -> "${found.size} tracks • Audius open music catalog."
                    else -> "${found.size} tracks • Internet Archive catalog."
                }
            } catch (error: Exception) {
                onlineMessage = "Online catalog is unavailable right now. Check internet and tap Refresh."
            } finally {
                onlineLoading = false
            }
        }
    }

    private fun playOnlineTrack(track: OnlineTrack) {
        val musicPlayer = controller ?: run {
            onlineMessage = "Player is starting. Try again in a moment."
            return
        }
        val item = MediaItem.Builder()
            .setUri(track.streamUrl)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist).build())
            .build()
        musicPlayer.setMediaItem(item)
        musicPlayer.prepare()
        musicPlayer.play()
        statusMessage = "Streaming: ${track.title} • ${track.license}"
    }

    private fun connectPlaybackService() {
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future
        future.addListener({
            try {
                controller = future.get().also { it.addListener(playerListener) }
                statusMessage = "Player ready. Scan your device to load songs."
            } catch (_: Exception) {
                statusMessage = "Could not connect to the music player. Please reopen the app."
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun scanDeviceAudio() {
        val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE
        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) {
            loadSongs()
        } else audioPermissionLauncher.launch(permission)
    }

    private fun loadSongs() {
        songs.clear()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.ALBUM_ID)
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
        try {
            contentResolver.query(collection, projection, selection, null, sortOrder)?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val albumColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idColumn)
                    val title = cursor.getString(titleColumn) ?: "Unknown title"
                    val artist = cursor.getString(artistColumn)?.takeIf { it.isNotBlank() } ?: "Unknown artist"
                    val albumId = cursor.getLong(albumColumn)
                    val coverUri = if (albumId > 0L) Uri.parse("content://media/external/audio/albumart/$albumId") else null
                    songs.add(AudioTrack(title, artist, cursor.getLong(durationColumn), ContentUris.withAppendedId(collection, id), coverUri))
                }
            }
            statusMessage = if (songs.isEmpty()) "No music found. Add audio files to your phone and scan again."
            else "${songs.size} songs found on this device."
        } catch (_: SecurityException) {
            statusMessage = "Permission issue. Please allow music and audio access."
        }
    }

    private fun playSong(index: Int) {
        val musicPlayer = controller ?: run {
            statusMessage = "Music player is still starting. Try again in a moment."
            return
        }
        val tappedSong = songs.getOrNull(index) ?: return
        val playlistSongs = when (selectedLibrary) {
            "Favourites" -> songs.filter { favourites.contains(it.uri.toString()) }
            "All Songs" -> songs.toList()
            else -> songs.filter { playlistUris(selectedLibrary).contains(it.uri.toString()) }
        }
        val startIndex = playlistSongs.indexOfFirst { it.uri == tappedSong.uri }
        if (startIndex < 0) return
        val items = playlistSongs.map { song ->
            MediaItem.Builder().setUri(song.uri).setMediaMetadata(
                MediaMetadata.Builder().setTitle(song.title).setArtist(song.artist).setArtworkUri(song.coverUri).build()
            ).build()
        }
        musicPlayer.setMediaItems(items, startIndex, 0L)
        musicPlayer.prepare()
        musicPlayer.play()
    }

    private fun toggleShuffle() {
        val p = controller ?: return
        p.shuffleModeEnabled = !p.shuffleModeEnabled
        shuffleEnabled = p.shuffleModeEnabled
    }

    private fun toggleRepeat() {
        val p = controller ?: return
        p.repeatMode = if (p.repeatMode == Player.REPEAT_MODE_OFF) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
        repeatEnabled = p.repeatMode != Player.REPEAT_MODE_OFF
    }

    private fun togglePlayback() {
        val musicPlayer = controller ?: return
        if (musicPlayer.mediaItemCount == 0) {
            if (songs.isNotEmpty()) playSong(0)
        } else if (musicPlayer.isPlaying) musicPlayer.pause() else musicPlayer.play()
    }

    private fun skipNext() {
        val p = controller ?: return
        if (p.mediaItemCount > 0 && p.hasNextMediaItem()) { p.seekToNextMediaItem(); p.play() }
    }

    private fun skipPrevious() {
        val p = controller ?: return
        if (p.mediaItemCount > 0) {
            if (p.currentPosition > 3000L) p.seekTo(0L)
            else if (p.hasPreviousMediaItem()) p.seekToPreviousMediaItem()
            p.play()
        }
    }

    private fun toggleFavourite(song: AudioTrack) {
        val key = song.uri.toString()
        if (favourites.contains(key)) favourites.remove(key) else favourites.add(key)
        preferences.edit().putStringSet("favourites", favourites.toSet()).apply()
    }

    private fun createPlaylist() {
        val name = newPlaylistName.trim()
        if (name.isNotEmpty() && !playlistNames.contains(name) && name != "All Songs" && name != "Favourites") {
            playlistNames.add(name)
            preferences.edit().putStringSet("playlist_names", playlistNames.toSet()).apply()
            selectedLibrary = name
        }
        showCreatePlaylist = false
    }

    private fun playlistUris(name: String): Set<String> =
        preferences.getStringSet("playlist_$name", emptySet()) ?: emptySet()

    private fun addSongToPlaylist(song: AudioTrack, name: String) {
        val updated = playlistUris(name).toMutableSet()
        updated.add(song.uri.toString())
        preferences.edit().putStringSet("playlist_$name", updated).apply()
        playlistRevision++
        statusMessage = "\"" + song.title + "\" added to " + name + "."
    }

    private fun removeSongFromPlaylist(song: AudioTrack, name: String) {
        val updated = playlistUris(name).toMutableSet()
        updated.remove(song.uri.toString())
        preferences.edit().putStringSet("playlist_$name", updated).apply()
        playlistRevision++
        statusMessage = "\"" + song.title + "\" removed from " + name + "."
    }

    override fun onDestroy() {
        controller?.removeListener(playerListener)
        controller = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        activityScope.cancel()
        super.onDestroy()
    }

    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    @androidx.compose.runtime.Composable
    private fun MitraMusicHome(
        songs: List<AudioTrack>,
        favourites: List<String>,
        playlistNames: List<String>,
        selectedLibrary: String,
        searchQuery: String,
        currentTitle: String,
        isPlaying: Boolean,
        currentPosition: Long,
        currentDuration: Long,
        shuffleEnabled: Boolean,
        repeatEnabled: Boolean,
        statusMessage: String,
        showCreatePlaylist: Boolean,
        newPlaylistName: String,
        playlistRevision: Int,
        onlineResults: List<OnlineTrack>,
        onlineLoading: Boolean,
        onlineMessage: String,
        isOnlineMode: Boolean,
        streamingQuality: String,
        onStreamingQualityChange: (String) -> Unit,
        onSearchChange: (String) -> Unit,
        onModeChange: (Boolean) -> Unit,
        onOnlineSearch: (String) -> Unit,
        onPlayOnline: (OnlineTrack) -> Unit,
        onSelectLibrary: (String) -> Unit,
        onCreatePlaylistClick: () -> Unit,
        onPlaylistNameChange: (String) -> Unit,
        onCreatePlaylist: () -> Unit,
        onDismissPlaylist: () -> Unit,
        onScan: () -> Unit,
        onPlaySong: (Int) -> Unit,
        onToggleFavourite: (AudioTrack) -> Unit,
        onAddSongToPlaylist: (AudioTrack, String) -> Unit,
        onRemoveSongFromPlaylist: (AudioTrack, String) -> Unit,
        onTogglePlayback: () -> Unit,
        onSeek: (Long) -> Unit,
        onToggleShuffle: () -> Unit,
        onToggleRepeat: () -> Unit,
        onNext: () -> Unit,
        onPrevious: () -> Unit
    ) {
        var showNowPlaying by remember { mutableStateOf(false) }
        var showQueue by remember { mutableStateOf(false) }
        var showSleepTimer by remember { mutableStateOf(false) }
        var showQualityDialog by remember { mutableStateOf(false) }
        var songForPlaylistOptions by remember { mutableStateOf<AudioTrack?>(null) }
        var sleepTimerMinutes by remember { mutableStateOf(0) }
        var livePosition by remember(currentTitle) { mutableLongStateOf(currentPosition) }
        var liveDuration by remember(currentTitle) { mutableLongStateOf(currentDuration) }
        LaunchedEffect(sleepTimerMinutes) {
            if (sleepTimerMinutes > 0) {
                delay(sleepTimerMinutes * 60_000L)
                controller?.pause()
                sleepTimerMinutes = 0
            }
        }
        LaunchedEffect(isPlaying, currentTitle) {
            while (true) {
                livePosition = controller?.currentPosition?.coerceAtLeast(0L) ?: 0L
                liveDuration = controller?.duration?.takeIf { it > 0L } ?: 0L
                delay(500)
            }
        }
        val currentPlaylistRevision = playlistRevision
        val visibleSongs = songs.withIndex().filter { (_, song) ->
            val matchesSearch = song.title.contains(searchQuery, true) || song.artist.contains(searchQuery, true)
            val matchesLibrary = when (selectedLibrary) {
                "Favourites" -> favourites.contains(song.uri.toString())
                "All Songs" -> true
                else -> playlistUris(selectedLibrary).contains(song.uri.toString())
            }
            matchesSearch && matchesLibrary
        }
        val currentTrack = songs.firstOrNull { it.title == currentTitle }
        Surface(modifier = Modifier.fillMaxSize(), color = Background) {
            Column(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 20.dp)) {
                Text("MITRA MUSIC", color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                Spacer(Modifier.height(14.dp))
                Text("Your music.\nYour world.", color = Color.White, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    LibraryChip("On Device", !isOnlineMode) { onModeChange(false) }
                    LibraryChip("Free Online", isOnlineMode) { onModeChange(true) }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { showQualityDialog = true }) { Text("Quality: $streamingQuality", color = Gold, fontSize = 11.sp) }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(if (isOnlineMode) "Search free-licensed music" else "Search songs or artists") }
                )
                if (isOnlineMode) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { onOnlineSearch(searchQuery) }, enabled = !onlineLoading) {
                            Text(if (onlineLoading) "Loading…" else "Search online")
                        }
                        TextButton(onClick = { onOnlineSearch("") }, enabled = !onlineLoading) {
                            Text("Refresh / All Songs")
                        }
                    }
                    Text("Discover songs in all languages", color = Gold, fontSize = 11.sp)
                    Text(onlineMessage, color = Muted, fontSize = 11.sp)
                } else {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LibraryChip("All Songs", selectedLibrary == "All Songs", onSelectLibrary)
                        LibraryChip("Favourites", selectedLibrary == "Favourites", onSelectLibrary)
                        LibraryChip("＋ Playlist", false) { onCreatePlaylistClick() }
                    }
                    if (playlistNames.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            playlistNames.forEach { name -> LibraryChip(name, selectedLibrary == name, onSelectLibrary) }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(statusMessage, color = Muted, fontSize = 11.sp)
                    Spacer(Modifier.height(8.dp))
                    Text("${selectedLibrary.uppercase()}  •  ${visibleSongs.size}", color = Gold, fontSize = 11.sp, letterSpacing = 1.sp)
                }
                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    if (isOnlineMode) {
                        itemsIndexed(onlineResults) { _, track ->
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .background(Card, RoundedCornerShape(13.dp))
                                    .clickable { onPlayOnline(track) }
                                    .padding(horizontal = 12.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("♫", color = Gold, fontSize = 25.sp)
                                Spacer(Modifier.size(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(track.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
                                    Text(track.artist, color = Muted, fontSize = 11.sp, maxLines = 1)
                                    Text(track.license, color = Gold, fontSize = 9.sp, maxLines = 1)
                                }
                                Text("▶", color = Gold, fontSize = 15.sp)
                            }
                        }
                    } else {
                    itemsIndexed(visibleSongs) { _, entry ->
                        val originalIndex = entry.index
                        val song = entry.value
                        val isFavourite = favourites.contains(song.uri.toString())
                        Row(
                            modifier = Modifier.fillMaxWidth().background(Card, RoundedCornerShape(13.dp)).padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = song.coverUri,
                                contentDescription = "${song.title} album art",
                                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(9.dp)).background(Color(0xFF292929)),
                                contentScale = ContentScale.Crop
                            )
                            Spacer(Modifier.size(11.dp))
                            Column(modifier = Modifier.weight(1f).combinedClickable(
                                onClick = { onPlaySong(originalIndex) },
                                onLongClick = { songForPlaylistOptions = song }
                            )) {
                                Text(song.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text("${song.artist}  •  ${formatDuration(song.durationMs)}", color = Muted, fontSize = 11.sp, maxLines = 1)
                            }
                            Text(if (isFavourite) "★" else "☆", color = Gold, fontSize = 21.sp,
                                modifier = Modifier.clickable { onToggleFavourite(song) }.padding(horizontal = 7.dp))
                            Text("▶", color = Gold, fontSize = 14.sp,
                                modifier = Modifier.clickable { onPlaySong(originalIndex) }.padding(start = 10.dp))
                        }
                    }
                    }
                }
                Column(modifier = Modifier.fillMaxWidth().background(Color(0xFF191919), RoundedCornerShape(20.dp)).padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(
                            model = currentTrack?.coverUri,
                            contentDescription = "Now playing album art",
                            modifier = Modifier.size(54.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF303030)).clickable { showNowPlaying = true },
                            contentScale = ContentScale.Crop
                        )
                        Spacer(Modifier.size(12.dp))
                        Column(modifier = Modifier.weight(1f).clickable { showNowPlaying = true }) {
                            Text("NOW PLAYING", color = Gold, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                            Spacer(Modifier.height(4.dp))
                            Text(currentTitle, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(currentTrack?.artist ?: "Mitra Music", color = Muted, fontSize = 11.sp, maxLines = 1)
                        }
                        Text("|◀", color = Color.White, fontSize = 18.sp, modifier = Modifier.clickable(onClick = onPrevious).padding(8.dp))
                        Text(if (isPlaying) "Ⅱ" else "▶", color = Gold, fontSize = 25.sp, modifier = Modifier.clickable(onClick = onTogglePlayback).padding(8.dp))
                        Text("▶|", color = Color.White, fontSize = 18.sp, modifier = Modifier.clickable(onClick = onNext).padding(6.dp))
                    }
                    Slider(
                        value = if (liveDuration > 0L) livePosition.coerceIn(0L, liveDuration).toFloat() else 0f,
                        onValueChange = { onSeek(it.toLong()) },
                        valueRange = 0f..liveDuration.coerceAtLeast(1L).toFloat(),
                        enabled = liveDuration > 0L,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatDuration(livePosition), color = Muted, fontSize = 10.sp)
                        Text(formatDuration(liveDuration), color = Muted, fontSize = 10.sp)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("☷ Queue", color = Gold, fontSize = 10.sp, modifier = Modifier.clickable { showQueue = true }.padding(vertical = 5.dp))
                        Text(if (sleepTimerMinutes > 0) "Sleep: ${sleepTimerMinutes}m" else "Sleep Timer", color = if (sleepTimerMinutes > 0) Gold else Muted, fontSize = 10.sp, modifier = Modifier.clickable { showSleepTimer = true }.padding(vertical = 5.dp))
                        Text(if (shuffleEnabled) "🔀 Shuffle On" else "Shuffle Off", color = if (shuffleEnabled) Gold else Muted, fontSize = 10.sp, modifier = Modifier.clickable(onClick = onToggleShuffle).padding(vertical = 5.dp))
                        Text(if (repeatEnabled) "Repeat: All" else "Repeat: Off", color = if (repeatEnabled) Gold else Muted, fontSize = 10.sp, modifier = Modifier.clickable(onClick = onToggleRepeat).padding(vertical = 5.dp))
                    }
                }
            }
        }
        if (showNowPlaying) {
            Dialog(onDismissRequest = { showNowPlaying = false }) {
                Column(
                    modifier = Modifier.fillMaxWidth().background(Background, RoundedCornerShape(28.dp)).padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("NOW PLAYING", color = Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                        Text("⌄", color = Color.White, fontSize = 26.sp, modifier = Modifier.clickable { showNowPlaying = false })
                    }
                    Spacer(Modifier.height(24.dp))
                    AsyncImage(
                        model = currentTrack?.coverUri,
                        contentDescription = "Large album artwork",
                        modifier = Modifier.fillMaxWidth().height(250.dp).clip(RoundedCornerShape(22.dp)).background(Card),
                        contentScale = ContentScale.Crop
                    )
                    Spacer(Modifier.height(24.dp))
                    Text(currentTitle, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(currentTrack?.artist ?: "Mitra Music", color = Muted, fontSize = 14.sp, maxLines = 1)
                    Spacer(Modifier.height(18.dp))
                    Slider(
                        value = if (liveDuration > 0L) livePosition.coerceIn(0L, liveDuration).toFloat() else 0f,
                        onValueChange = { onSeek(it.toLong()) },
                        valueRange = 0f..liveDuration.coerceAtLeast(1L).toFloat(),
                        enabled = liveDuration > 0L
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatDuration(livePosition), color = Muted, fontSize = 11.sp)
                        Text(formatDuration(liveDuration), color = Muted, fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        Text("⤨", color = if (shuffleEnabled) Gold else Muted, fontSize = 22.sp, modifier = Modifier.clickable(onClick = onToggleShuffle))
                        Text("|◀", color = Color.White, fontSize = 28.sp, modifier = Modifier.clickable(onClick = onPrevious))
                        Text(if (isPlaying) "Ⅱ" else "▶", color = Gold, fontSize = 38.sp, modifier = Modifier.clickable(onClick = onTogglePlayback))
                        Text("▶|", color = Color.White, fontSize = 28.sp, modifier = Modifier.clickable(onClick = onNext))
                        Text("↻", color = if (repeatEnabled) Gold else Muted, fontSize = 22.sp, modifier = Modifier.clickable(onClick = onToggleRepeat))
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
        if (showQualityDialog) {
            AlertDialog(
                onDismissRequest = { showQualityDialog = false },
                title = { Text("Streaming quality") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("Auto", "Standard (128 kbps)", "High (320 kbps)", "Lossless").forEach { quality ->
                            Text(
                                (if (streamingQuality == quality) "✓  " else "") + quality,
                                color = if (streamingQuality == quality) Gold else Color.White,
                                modifier = Modifier.fillMaxWidth().clickable {
                                    onStreamingQualityChange(quality)
                                    showQualityDialog = false
                                }.padding(vertical = 9.dp)
                            )
                        }
                        Text(
                            "The selected preference is saved. Actual bitrate/format depends on the label's licensed stream variants; current open catalogs may provide only one stream.",
                            color = Muted,
                            fontSize = 11.sp
                        )
                    }
                },
                confirmButton = { TextButton(onClick = { showQualityDialog = false }) { Text("Close") } }
            )
        }
        if (showSleepTimer) {
            AlertDialog(
                onDismissRequest = { showSleepTimer = false },
                title = { Text("Sleep Timer") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Pause music automatically after:", color = Muted)
                        listOf(5, 10, 15, 30, 60).forEach { minutes ->
                            Text("$minutes minutes", color = Gold, modifier = Modifier.fillMaxWidth().clickable {
                                sleepTimerMinutes = minutes
                                showSleepTimer = false
                            }.padding(vertical = 8.dp))
                        }
                        if (sleepTimerMinutes > 0) {
                            Text("Cancel active timer", color = Color.White, modifier = Modifier.fillMaxWidth().clickable {
                                sleepTimerMinutes = 0
                                showSleepTimer = false
                            }.padding(vertical = 8.dp))
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showSleepTimer = false }) { Text("Close") } }
            )
        }
        if (showQueue) {
            Dialog(onDismissRequest = { showQueue = false }) {
                Column(modifier = Modifier.fillMaxWidth().background(Background, RoundedCornerShape(24.dp)).padding(18.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("PLAY QUEUE", color = Gold, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                        Text("✕", color = Color.White, modifier = Modifier.clickable { showQueue = false }.padding(6.dp))
                    }
                    Spacer(Modifier.height(12.dp))
                    val queueCount = controller?.mediaItemCount ?: 0
                    if (queueCount == 0) {
                        Text("Queue is empty. Play a song to start.", color = Muted, fontSize = 13.sp)
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxWidth().height(320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            itemsIndexed((0 until queueCount).toList()) { _, queueIndex ->
                                val queueItem = controller?.getMediaItemAt(queueIndex)
                                val queueTitle = queueItem?.mediaMetadata?.title?.toString() ?: "Unknown title"
                                val queueArtist = queueItem?.mediaMetadata?.artist?.toString() ?: "Unknown artist"
                                val isCurrent = controller?.currentMediaItemIndex == queueIndex
                                Row(modifier = Modifier.fillMaxWidth().background(if (isCurrent) Color(0xFF302719) else Card, RoundedCornerShape(12.dp)).clickable {
                                    controller?.seekTo(queueIndex, 0L)
                                    controller?.play()
                                    showQueue = false
                                }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(if (isCurrent) "♫" else "${queueIndex + 1}", color = Gold, fontSize = 13.sp)
                                    Spacer(Modifier.size(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(queueTitle, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        Text(queueArtist, color = Muted, fontSize = 10.sp, maxLines = 1)
                                    }
                                    if (isCurrent) Text("PLAYING", color = Gold, fontSize = 9.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (songForPlaylistOptions != null) {
            val selectedSong = songForPlaylistOptions!!
            AlertDialog(
                onDismissRequest = { songForPlaylistOptions = null },
                title = { Text("Manage playlist") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(selectedSong.title, color = Muted, fontSize = 12.sp)
                        if (selectedLibrary !in listOf("All Songs", "Favourites") &&
                            playlistUris(selectedLibrary).contains(selectedSong.uri.toString())) {
                            Text("Remove from $selectedLibrary", color = Gold,
                                modifier = Modifier.fillMaxWidth().clickable {
                                    onRemoveSongFromPlaylist(selectedSong, selectedLibrary)
                                    songForPlaylistOptions = null
                                }.padding(vertical = 9.dp))
                        }
                        if (playlistNames.isEmpty()) {
                            Text("Create a playlist first to add songs.", color = Muted)
                        } else {
                            Text("Add to playlist", color = Color.White, fontWeight = FontWeight.SemiBold)
                            playlistNames.forEach { name ->
                                val alreadyAdded = playlistUris(name).contains(selectedSong.uri.toString())
                                Text(
                                    if (alreadyAdded) "✓ $name (already added)" else "＋ $name",
                                    color = if (alreadyAdded) Muted else Gold,
                                    modifier = Modifier.fillMaxWidth().clickable(enabled = !alreadyAdded) {
                                        onAddSongToPlaylist(selectedSong, name)
                                        songForPlaylistOptions = null
                                    }.padding(vertical = 8.dp)
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { songForPlaylistOptions = null }) { Text("Done") }
                }
            )
        }
        if (showCreatePlaylist) {
            AlertDialog(
                onDismissRequest = onDismissPlaylist,
                title = { Text("Create playlist") },
                text = {
                    OutlinedTextField(value = newPlaylistName, onValueChange = onPlaylistNameChange, singleLine = true, label = { Text("Playlist name") })
                },
                confirmButton = { TextButton(onClick = onCreatePlaylist) { Text("Create") } },
                dismissButton = { TextButton(onClick = onDismissPlaylist) { Text("Cancel") } }
            )
        }
    }
}

@androidx.compose.runtime.Composable
private fun LibraryChip(label: String, selected: Boolean, onClick: (String) -> Unit) {
    Text(
        label,
        color = if (selected) Background else Gold,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.background(if (selected) Gold else Card, RoundedCornerShape(30.dp))
            .clickable { onClick(label) }.padding(horizontal = 12.dp, vertical = 9.dp)
    )
}

package com.mitra.music

import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer

private val Background = Color(0xFF080808)
private val Gold = Color(0xFFE5B95C)
private val Card = Color(0xFF171717)
private val Muted = Color(0xFF9A9A9A)

private data class AudioTrack(
    val title: String,
    val artist: String,
    val uri: Uri
)

class MainActivity : ComponentActivity() {
    private lateinit var player: ExoPlayer
    private val songs = mutableStateListOf<AudioTrack>()
    private var currentTitle by mutableStateOf("Nothing playing")
    private var isPlaying by mutableStateOf(false)
    private var statusMessage by mutableStateOf("Tap Scan device to find your music.")

    private val audioPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                loadSongs()
            } else {
                statusMessage = "Audio permission is needed to show songs on your device."
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        player = ExoPlayer.Builder(this).build()
        setContent {
            MaterialTheme {
                MitraMusicHome(
                    songs = songs,
                    currentTitle = currentTitle,
                    isPlaying = isPlaying,
                    statusMessage = statusMessage,
                    onScan = { scanDeviceAudio() },
                    onPlaySong = { index -> playSong(index) },
                    onTogglePlayback = { togglePlayback() },
                    onNext = { skipNext() },
                    onPrevious = { skipPrevious() }
                )
            }
        }
    }

    private fun scanDeviceAudio() {
        val permission = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) {
            loadSongs()
        } else {
            audioPermissionLauncher.launch(permission)
        }
    }

    private fun loadSongs() {
        songs.clear()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        try {
            contentResolver.query(collection, projection, selection, null, sortOrder)?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idColumn)
                    val title = cursor.getString(titleColumn) ?: "Unknown title"
                    val artist = cursor.getString(artistColumn)?.takeIf { it.isNotBlank() }
                        ?: "Unknown artist"
                    val songUri = ContentUris.withAppendedId(collection, id)
                    songs.add(AudioTrack(title, artist, songUri))
                }
            }
            statusMessage = if (songs.isEmpty()) {
                "No music found. Add audio files to your phone and scan again."
            } else {
                "${songs.size} songs found on this device."
            }
        } catch (_: SecurityException) {
            statusMessage = "Permission issue. Please allow music and audio access."
        }
    }

    private fun playSong(index: Int) {
        if (index !in songs.indices) return
        val mediaItems = songs.map { MediaItem.fromUri(it.uri) }
        player.setMediaItems(mediaItems, index, 0L)
        player.prepare()
        player.play()
        currentTitle = songs[index].title
        isPlaying = true
    }

    private fun togglePlayback() {
        if (player.mediaItemCount == 0) {
            if (songs.isNotEmpty()) playSong(0)
            return
        }
        if (player.isPlaying) {
            player.pause()
            isPlaying = false
        } else {
            player.play()
            isPlaying = true
        }
    }

    private fun skipNext() {
        if (player.mediaItemCount > 0 && player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
            currentTitle = songs.getOrNull(player.currentMediaItemIndex)?.title ?: currentTitle
            player.play()
            isPlaying = true
        }
    }

    private fun skipPrevious() {
        if (player.mediaItemCount > 0) {
            if (player.currentPosition > 3000L) {
                player.seekTo(0L)
            } else if (player.hasPreviousMediaItem()) {
                player.seekToPreviousMediaItem()
                currentTitle = songs.getOrNull(player.currentMediaItemIndex)?.title ?: currentTitle
            }
            player.play()
            isPlaying = true
        }
    }

    override fun onDestroy() {
        player.release()
        super.onDestroy()
    }
}

@androidx.compose.runtime.Composable
private fun MitraMusicHome(
    songs: List<AudioTrack>,
    currentTitle: String,
    isPlaying: Boolean,
    statusMessage: String,
    onScan: () -> Unit,
    onPlaySong: (Int) -> Unit,
    onTogglePlayback: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize(), color = Background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 24.dp)
        ) {
            Text(
                text = "MITRA MUSIC",
                color = Gold,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp
            )
            Spacer(modifier = Modifier.height(22.dp))
            Text(
                text = "Your music.\nYour world.",
                color = Color.White,
                fontSize = 32.sp,
                lineHeight = 38.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text("Offline music from your phone", color = Muted, fontSize = 13.sp)
            Spacer(modifier = Modifier.height(22.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Card, RoundedCornerShape(16.dp))
                    .clickable(onClick = onScan)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("SCAN DEVICE", color = Gold, fontSize = 11.sp, letterSpacing = 1.5.sp)
                    Text("Find music on this phone", color = Color.White, fontSize = 14.sp)
                }
                Text("↻", color = Gold, fontSize = 26.sp)
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(statusMessage, color = Muted, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(12.dp))
            Text("ALL SONGS  •  ${songs.size}", color = Gold, fontSize = 12.sp, letterSpacing = 1.sp)
            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(songs) { index, song ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Card, RoundedCornerShape(14.dp))
                            .clickable { onPlaySong(index) }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("♫", color = Gold, fontSize = 22.sp)
                        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(song.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(song.artist, color = Muted, fontSize = 11.sp, maxLines = 1)
                        }
                        Text("PLAY", color = Gold, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF202020), RoundedCornerShape(18.dp))
                    .padding(14.dp)
            ) {
                Text("NOW PLAYING", color = Gold, fontSize = 10.sp, letterSpacing = 1.5.sp)
                Text(currentTitle, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("|◀", color = Color.White, fontSize = 22.sp, modifier = Modifier.clickable(onClick = onPrevious).padding(horizontal = 22.dp))
                    Text(if (isPlaying) "Ⅱ" else "▶", color = Gold, fontSize = 28.sp, modifier = Modifier.clickable(onClick = onTogglePlayback).padding(horizontal = 22.dp))
                    Text("▶|", color = Color.White, fontSize = 22.sp, modifier = Modifier.clickable(onClick = onNext).padding(horizontal = 22.dp))
                }
            }
        }
    }
}

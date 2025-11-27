package com.example.playbeat.data.repository

import android.content.Context
import android.database.Cursor
import android.provider.MediaStore
import android.util.Log
import com.example.playbeat.data.model.Song
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SongRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val context: Context
) {
    private val _onlineSongs = MutableStateFlow<List<Song>>(emptyList())
    val onlineSongs: StateFlow<List<Song>> get() = _onlineSongs

    private val _localSongs = MutableStateFlow<List<Song>>(emptyList())
    val localSongs: StateFlow<List<Song>> get() = _localSongs

    suspend fun getAllOnlineSongs(): List<Song> = withContext(Dispatchers.IO) {
        try {
            val snapshot = firestore.collection("songs")
                .get()
                .await()

            snapshot.documents.mapNotNull { document ->
                try {
                    Song(
                        id = document.id,
                        title = document.getString("title") ?: "",
                        artist = document.getString("artist") ?: "",
                        url = document.getString("url") ?: "",
                        artwork = document.getString("artwork"),
                        isLocal = false
                    ).also {
                        Log.d("PlayBeat", "Loaded online song: ${it.title} with ID: ${it.id}")
                    }
                } catch (e: Exception) {
                    Log.e("PlayBeat", "Error parsing song document: ${document.id}", e)
                    null
                }
            }
        } catch (e: Exception) {
            Log.e("PlayBeat", "Error getting songs from Firestore", e)
            emptyList()
        }
    }

    suspend fun fetchLocalSongs() = withContext(Dispatchers.IO) {
        try {
            val songs = mutableListOf<Song>()

            // URI and projection for querying media
            val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.DATA,
                MediaStore.Audio.Media.ALBUM_ID,
                MediaStore.Audio.Media.MIME_TYPE
            )

            // Selection criteria for audio files
            val selection = "${MediaStore.Audio.Media.MIME_TYPE} IN (?, ?, ?, ?, ?)"
            val selectionArgs = arrayOf(
                "audio/mpeg",    // MP3
                "audio/x-wav",   // WAV
                "audio/ogg",     // OGG
                "audio/aac",     // AAC
                "audio/x-m4a"    // M4A
            )
            val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

            // Query the media store
            context.contentResolver.query(
                collection,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val dataIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
                val albumIdIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)

                while (cursor.moveToNext()) {
                    try {
                        val id = cursor.getLong(idIndex)
                        val title = cursor.getString(titleIndex) ?: "Unknown Title"
                        val artist = cursor.getString(artistIndex) ?: "Unknown Artist"
                        val path = cursor.getString(dataIndex)
                        val albumId = cursor.getLong(albumIdIndex)


                        val file = java.io.File(path)
                        if (!file.exists() || file.length() < 25 * 1024) continue // Skip invalid files

                        val artworkUri = "content://media/external/audio/albumart/$albumId"

                        songs.add(
                            Song(
                                id = id.toString(),
                                title = title,
                                artist = artist,
                                url = path,
                                artwork = artworkUri,
                                isLocal = true
                            )
                        )
                    } catch (e: Exception) {
                        Log.e("PlayBeat", "Error processing song from cursor", e)
                    }
                }
            }

            // Update the local songs state
            _localSongs.value = songs
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("PlayBeat", "Error fetching local songs", e)
            Result.failure(e)
        }
    }

    suspend fun fetchOnlineSongsFromFirestore(): Result<Unit> {
        return try {
            val snapshot = firestore.collection("songs").get().await()
            val songList = snapshot.documents.mapNotNull { document ->
                val id = document.id
                val title = document.getString("title") ?: ""
                val artist = document.getString("artist") ?: ""
                val artwork = document.getString("artwork")
                val url = document.getString("url") ?: ""
                val isFavorite = document.getBoolean("isFavorite") ?: false

                if (title.isNotEmpty() && artist.isNotEmpty() && url.isNotEmpty()) {
                    Song(id, title, artist, artwork, url, isFavorite, isLocal = false)
                } else null
            }
            _onlineSongs.value = songList
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("PlayBeat", "Error fetching online songs: ${e.message}", e)
            Result.failure(e)
        }
    }
    suspend fun getAllSongs(): List<Song> = withContext(Dispatchers.IO) {
        val localSongsList = localSongs.value
        val onlineSongsList = onlineSongs.value
        localSongsList + onlineSongsList
    }

    suspend fun toggleFavorite(song: Song): Result<Unit> {
        return try {
            if (!song.isLocal) {
                val songRef = firestore.collection("songs").document(song.id)
                val newFavoriteStatus = !song.isFavorite
                songRef.update("isFavorite", newFavoriteStatus).await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("PlayBeat", "Error toggling favorite for song: ${song.title}", e)
            Result.failure(e)
        }
    }
}
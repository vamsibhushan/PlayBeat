package com.example.playbeat.media

import com.example.playbeat.data.model.Song

interface MusicController {
    var mediaControllerCallback: ((
        playerState: PlayerState,
        currentSong: Song?,
        currentPosition: Long,
        totalDuration: Long,
        isShuffleEnabled: Boolean,
        isRepeatOneEnabled: Boolean
    ) -> Unit)?

    fun addMediaItems(songs: List<Song>)
    fun play(mediaItemIndex: Int = 0)
    fun resume()
    fun pause()
    fun seekTo(position: Long)
    fun skipToNextSong()
    fun skipToPreviousSong()
    fun getCurrentPosition(): Long
    fun getCurrentSong(): Song?
    fun toggleShuffle()
    fun toggleRepeatOne()
    fun destroy()
} 
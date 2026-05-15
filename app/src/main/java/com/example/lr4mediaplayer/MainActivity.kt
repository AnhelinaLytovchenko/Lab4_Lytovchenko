package com.example.lr4mediaplayer

import android.app.AlertDialog
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

@UnstableApi
class MainActivity : AppCompatActivity() {
    private lateinit var player: ExoPlayer
    private lateinit var playerView: PlayerView
    private lateinit var metadataText: TextView
    private lateinit var adapter: ArrayAdapter<String>

    private val playlist = mutableListOf<MediaEntry>()
    private var currentIndex = -1

    private val pickMedia = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@registerForActivityResult
        contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addToPlaylist(uri, getDisplayName(uri), isRemote = false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        player = ExoPlayer.Builder(this).build()
        playerView = findViewById(R.id.playerView)
        playerView.player = player
        metadataText = findViewById(R.id.metadataText)

        adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, mutableListOf())
        findViewById<ListView>(R.id.playlistView).adapter = adapter

        bindButtons()
        bindPlayerEvents()
    }

    private fun bindButtons() {
        findViewById<Button>(R.id.openFileButton).setOnClickListener {
            val mimeTypes = if (findViewById<RadioButton>(R.id.audioRadio).isChecked) {
                arrayOf("audio/*")
            } else {
                arrayOf("video/*")
            }
            pickMedia.launch(mimeTypes)
        }

        findViewById<Button>(R.id.addUrlButton).setOnClickListener { showUrlDialog() }
        findViewById<Button>(R.id.playButton).setOnClickListener { playSelectedOrFirst() }
        findViewById<Button>(R.id.pauseButton).setOnClickListener { player.pause() }
        findViewById<Button>(R.id.stopButton).setOnClickListener { player.stop(); player.seekTo(0) }
        findViewById<Button>(R.id.nextButton).setOnClickListener { playNext() }
        findViewById<Button>(R.id.previousButton).setOnClickListener { playPrevious() }
        findViewById<Button>(R.id.shuffleButton).setOnClickListener { shufflePlaylist() }

        findViewById<ListView>(R.id.playlistView).setOnItemClickListener { _, _, position, _ ->
            playEntry(position)
        }
    }

    private fun bindPlayerEvents() {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) playNext()
            }
        })
    }

    private fun showUrlDialog() {
        val input = EditText(this).apply {
            hint = "https://example.com/media.mp3 або .mp4"
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle("Завантажити файл з Інтернету")
            .setMessage("Вставте пряме посилання на аудіо або відео файл")
            .setView(input)
            .setPositiveButton("Додати") { _, _ ->
                val url = input.text.toString().trim()
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    addToPlaylist(Uri.parse(url), url.substringAfterLast('/'), isRemote = true)
                } else {
                    Toast.makeText(this, "Некоректне посилання", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Скасувати", null)
            .show()
    }

    private fun addToPlaylist(uri: Uri, title: String, isRemote: Boolean) {
        val entry = MediaEntry(uri = uri, title = title.ifBlank { "Media file" }, isRemote = isRemote)
        playlist.add(entry)
        adapter.add("${playlist.size}. ${entry.title}${if (isRemote) "  [Internet]" else ""}")
        adapter.notifyDataSetChanged()
        if (currentIndex == -1) playEntry(0) else showMetadata(entry)
    }

    private fun playSelectedOrFirst() {
        if (playlist.isEmpty()) {
            Toast.makeText(this, "Спочатку виберіть файл або URL", Toast.LENGTH_SHORT).show()
            return
        }
        if (currentIndex == -1) playEntry(0) else player.play()
    }

    private fun playEntry(index: Int) {
        if (index !in playlist.indices) return
        currentIndex = index
        val entry = playlist[index]
        player.setMediaItem(MediaItem.fromUri(entry.uri))
        player.prepare()
        player.play()
        showMetadata(entry)
    }

    private fun playNext() {
        if (playlist.isEmpty()) return
        val next = if (currentIndex + 1 < playlist.size) currentIndex + 1 else 0
        playEntry(next)
    }

    private fun playPrevious() {
        if (playlist.isEmpty()) return
        val previous = if (currentIndex - 1 >= 0) currentIndex - 1 else playlist.lastIndex
        playEntry(previous)
    }

    private fun shufflePlaylist() {
        if (playlist.size < 2) return
        playlist.shuffle()
        currentIndex = 0
        adapter.clear()
        playlist.forEachIndexed { index, entry -> adapter.add("${index + 1}. ${entry.title}${if (entry.isRemote) "  [Internet]" else ""}") }
        adapter.notifyDataSetChanged()
        playEntry(0)
    }

    private fun showMetadata(entry: MediaEntry) {
        if (entry.isRemote) {
            metadataText.text = "Назва: ${entry.title}\nДжерело: Інтернет\nURI: ${entry.uri}\nТип: потокове відтворення через ExoPlayer"
            return
        }

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(this, entry.uri)
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: entry.title
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: "невідомо"
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: "невідомо"
            val year = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR) ?: "невідомо"
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val duration = formatDuration(durationMs)
            metadataText.text = "Назва: $title\nВиконавець: $artist\nАльбом: $album\nРік: $year\nТривалість: $duration\nURI: ${entry.uri}"
        } catch (e: Exception) {
            metadataText.text = "Назва: ${entry.title}\nМетадані недоступні для цього файлу\nURI: ${entry.uri}"
        } finally {
            retriever.release()
        }
    }

    private fun getDisplayName(uri: Uri): String {
        var name = "media_file"
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && nameIndex >= 0) name = cursor.getString(nameIndex)
        }
        return name
    }

    private fun formatDuration(ms: Long): String {
        val totalSeconds = ms / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return "%02d:%02d".format(minutes, seconds)
    }

    override fun onDestroy() {
        player.release()
        super.onDestroy()
    }
}

data class MediaEntry(
    val uri: Uri,
    val title: String,
    val isRemote: Boolean
)

package com.cyankstudios.eternalvhs

import android.content.ContentValues
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.effect.SingleColorLut
import androidx.media3.common.Effect
import com.cyankstudios.eternalvhs.effects.EffectPreset
import com.cyankstudios.eternalvhs.effects.CubeLut
import com.cyankstudios.eternalvhs.effects.EffectPresets
import com.cyankstudios.eternalvhs.effects.VideoVhsEffects
import com.cyankstudios.eternalvhs.effects.withScanlines
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(UnstableApi::class)
class VideoEditorActivity : ComponentActivity() {
    private lateinit var playerView: PlayerView
    private lateinit var presetStrip: LinearLayout
    private lateinit var status: TextView
    private lateinit var sourceUri: android.net.Uri
    private var player: ExoPlayer? = null
    private var selectedPreset: EffectPreset = EffectPresets.all.first()
    private var exporting = false
    private var importedLut: CubeLut? = null
    private var previewLut: SingleColorLut? = null
    private var activeTransformer: Transformer? = null
    private var durationMs = 0L
    private var trimStartMs = 0L
    private var trimEndMs = 0L
    private lateinit var trimStartLabel: TextView
    private lateinit var trimEndLabel: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sourceUri = intent.data ?: run { finish(); return }
        selectedPreset = EffectPresets.byId(getSharedPreferences("eternalvhs", MODE_PRIVATE).getString("selected_preset", null))
        val lutFile = File(filesDir, "user.cube")
        if (lutFile.exists()) importedLut = runCatching { CubeLut.parse(lutFile) }.getOrNull()
        previewLut = importedLut?.let { SingleColorLut.createFromCube(it.toArgbCube()) }
        buildUi()
        startPlayer()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(8, 9, 11))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(8))
        }
        val title = TextView(this).apply {
            text = "ETERNALVHS · VIDEO LAB"
            textSize = 16f
            setTextColor(Color.WHITE)
        }
        status = TextView(this).apply {
            text = "READY"
            textSize = 10f
            setTextColor(0xFFE7B85C.toInt())
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        header.addView(title, LinearLayout.LayoutParams(0, dp(36), 1f))
        header.addView(status, LinearLayout.LayoutParams(0, dp(36), 1f))
        root.addView(header)

        playerView = PlayerView(this).apply {
            useController = true
            setBackgroundColor(Color.BLACK)
        }
        root.addView(playerView, LinearLayout.LayoutParams(-1, 0, 1f))
        addTrimControls(root)

        val label = TextView(this).apply {
            text = "VIDEO EFFECTS · PREVIEW + EXPORT"
            textSize = 10f
            letterSpacing = .1f
            setTextColor(0xFFB4B8BF.toInt())
            setPadding(dp(16), dp(12), dp(16), dp(5))
        }
        root.addView(label)
        val limitation = TextView(this).apply {
            text = "OFFLINE VIDEO MODE · same effect shader as the camera · not yet device tested"
            textSize = 9f
            setTextColor(0xFF9DA3AA.toInt())
            setPadding(dp(16), 0, dp(16), dp(6))
        }
        root.addView(limitation)
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        presetStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(3), dp(12), dp(12))
        }
        scroll.addView(presetStrip)
        root.addView(scroll)
        populatePresets()

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(4), dp(12), dp(18))
        }
        actions.addView(actionButton("CLOSE") { finish() }, weighted())
        actions.addView(actionButton("EXPORT MP4") { exportVideo() }, weighted())
        root.addView(actions)
        setContentView(root)
    }

    private fun startPlayer() {
        val exo = ExoPlayer.Builder(this).build()
        player = exo
        playerView.player = exo
        exo.setVideoEffects(videoEffects(previewLut))
        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY && durationMs == 0L) {
                    durationMs = exo.duration.coerceAtLeast(0L)
                    trimEndMs = durationMs
                    updateTrimLabels()
                }
            }
        })
        exo.setMediaItem(MediaItem.fromUri(sourceUri))
        exo.prepare()
        exo.playWhenReady = true
    }

    private fun populatePresets() {
        EffectPresets.all.forEach { preset ->
            val chip = TextView(this).apply {
                text = preset.title.uppercase(Locale.ROOT)
                textSize = 10f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setPadding(dp(12), dp(11), dp(12), dp(11))
                setBackgroundColor(if (preset.id == selectedPreset.id) 0xFF9B7134.toInt() else 0xFF25282D.toInt())
                setOnClickListener {
                    selectedPreset = preset
                    getSharedPreferences("eternalvhs", MODE_PRIVATE).edit().putString("selected_preset", preset.id).apply()
                    player?.setVideoEffects(videoEffects(previewLut))
                    updatePresetSelection()
                    status.text = "PREVIEW · ${preset.title.uppercase(Locale.ROOT)}"
                }
            }
            chip.tag = preset.id
            presetStrip.addView(chip, LinearLayout.LayoutParams(-2, dp(38)).apply { marginEnd = dp(7) })
        }
    }

    private fun updatePresetSelection() {
        for (i in 0 until presetStrip.childCount) {
            val child = presetStrip.getChildAt(i) as TextView
            child.setBackgroundColor(if (child.tag == selectedPreset.id) 0xFF9B7134.toInt() else 0xFF25282D.toInt())
        }
    }

    private fun addTrimControls(root: LinearLayout) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(6), dp(16), dp(4))
        }
        trimStartLabel = TextView(this).apply { setTextColor(0xFFE0E0E0.toInt()); textSize = 11f }
        trimEndLabel = TextView(this).apply { setTextColor(0xFFE0E0E0.toInt()); textSize = 11f }
        val startBar = SeekBar(this).apply {
            max = 1000
            progress = 0
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser && durationMs > 0L) {
                        trimStartMs = (durationMs * progress / 1000L).coerceAtMost((trimEndMs - 500L).coerceAtLeast(0L))
                        updateTrimLabels()
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) { if (durationMs > 0L) player?.seekTo(trimStartMs) }
            })
        }
        val endBar = SeekBar(this).apply {
            max = 1000
            progress = 1000
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser && durationMs > 0L) {
                        trimEndMs = (durationMs * progress / 1000L).coerceAtLeast(trimStartMs + 500L).coerceAtMost(durationMs)
                        updateTrimLabels()
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        panel.addView(trimStartLabel)
        panel.addView(startBar, LinearLayout.LayoutParams(-1, dp(34)))
        panel.addView(trimEndLabel)
        panel.addView(endBar, LinearLayout.LayoutParams(-1, dp(34)))
        root.addView(panel)
        updateTrimLabels()
    }

    private fun updateTrimLabels() {
        if (!::trimStartLabel.isInitialized || !::trimEndLabel.isInitialized) return
        trimStartLabel.text = "IN  ${formatTime(trimStartMs)}"
        trimEndLabel.text = "OUT  ${if (durationMs > 0L) formatTime(trimEndMs) else "Loading duration…"}"
    }

    private fun formatTime(ms: Long): String = String.format(Locale.US, "%02d:%02d.%1d", ms / 60_000, (ms / 1000) % 60, (ms % 1000) / 100)

    private fun videoEffects(lutEffect: Effect? = null) = VideoVhsEffects.build(
        selectedPreset.stack.withScanlines(
            getSharedPreferences("eternalvhs", MODE_PRIVATE).getBoolean("scanlines_enabled", true),
        ),
        getSharedPreferences("eternalvhs", MODE_PRIVATE).getBoolean("date_stamp_enabled", true),
        getSharedPreferences("eternalvhs", MODE_PRIVATE).getBoolean("watermark_enabled", true),
        lutEffect,
    )

    private fun exportVideo() {
        if (exporting) return
        exporting = true
        status.text = "EXPORTING…"
        val output = File(cacheDir, "EternalVHS_${timestamp()}.mp4")
        if (durationMs > 0L && trimEndMs <= trimStartMs) {
            exporting = false
            status.text = "INVALID TRIM RANGE"
            toast("Choose an end point after the start point.")
            return
        }
        val mediaItem = if (durationMs > 0L) {
            MediaItem.Builder().setUri(sourceUri).setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(trimStartMs)
                    .setEndPositionMs(trimEndMs)
                    .build()
            ).build()
        } else MediaItem.fromUri(sourceUri)
        val exportLut = importedLut?.let { SingleColorLut.createFromCube(it.toArgbCube()) }
        val edited = EditedMediaItem.Builder(mediaItem)
            .setEffects(Effects(emptyList(), videoEffects(exportLut)))
            .setFrameRate(30)
            .build()
        val transformer = Transformer.Builder(this)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: androidx.media3.transformer.Composition, exportResult: ExportResult) {
                    exporting = false
                    activeTransformer = null
                    try {
                        saveExport(output)
                        status.text = "EXPORT COMPLETE"
                        toast("Edited video saved to Movies/EternalVHS/Edited")
                    } catch (failure: Throwable) {
                        status.text = "SAVE FAILED"
                        toast("Could not save export: ${failure.localizedMessage}")
                    } finally {
                        exportLut?.release()
                        output.delete()
                    }
                }

                override fun onError(
                    composition: androidx.media3.transformer.Composition,
                    exportResult: ExportResult,
                    exportException: ExportException,
                ) {
                    exporting = false
                    activeTransformer = null
                    exportLut?.release()
                    output.delete()
                    status.text = "EXPORT FAILED"
                    toast("Video export failed: ${exportException.message}")
                }
            })
            .build()
        activeTransformer = transformer
        runCatching { transformer.start(edited, output.absolutePath) }
            .onFailure {
                exportLut?.release()
                exporting = false
                activeTransformer = null
                output.delete()
                status.text = "EXPORT FAILED"
                toast("Could not start export: ${it.localizedMessage}")
            }
    }

    private fun saveExport(file: File) {
        val name = "EternalVHS_Edit_${timestamp()}.mp4"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/EternalVHS/Edited")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Could not create video output")
        try {
            contentResolver.openOutputStream(uri)?.use { output -> file.inputStream().use { it.copyTo(output) } }
                ?: throw IllegalStateException("Could not open output video")
            if (Build.VERSION.SDK_INT >= 29) {
                contentResolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            }
        } catch (failure: Throwable) {
            contentResolver.delete(uri, null, null)
            throw failure
        }
    }

    private fun actionButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        textSize = 11f
        isAllCaps = false
        setTextColor(Color.WHITE)
        setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF24272C.toInt()))
        setOnClickListener { action() }
    }

    private fun weighted() = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(4); marginEnd = dp(4) }
    private fun timestamp() = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    override fun onStart() { super.onStart(); player?.playWhenReady = true }
    override fun onStop() { player?.pause(); super.onStop() }
    override fun onDestroy() {
        activeTransformer?.cancel()
        activeTransformer = null
        if (::playerView.isInitialized) playerView.player = null
        player?.release()
        player = null
        previewLut?.release()
        previewLut = null
        super.onDestroy()
    }
}

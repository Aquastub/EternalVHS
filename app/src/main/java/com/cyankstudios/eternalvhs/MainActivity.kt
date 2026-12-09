package com.cyankstudios.eternalvhs

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.Button
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import android.app.AlertDialog
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.cyankstudios.eternalvhs.effects.EffectPresets
import com.cyankstudios.eternalvhs.effects.BitmapEffectProcessor
import com.cyankstudios.eternalvhs.effects.CubeLut
import com.cyankstudios.eternalvhs.effects.EffectPreset
import com.cyankstudios.eternalvhs.effects.withScanlines
import com.cyankstudios.eternalvhs.render.EternalVhsCameraEffect
import com.cyankstudios.eternalvhs.render.GlVhsSurfaceProcessor
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import androidx.core.util.Consumer

class MainActivity : ComponentActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var status: TextView
    private lateinit var filterStrip: LinearLayout
    private lateinit var cameraExecutor: ExecutorService
    private lateinit var cameraEffect: EternalVhsCameraEffect
    private var cameraProvider: ProcessCameraProvider? = null
    private var activeCamera: Camera? = null
    private val preferences by lazy { getSharedPreferences("eternalvhs", MODE_PRIVATE) }
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var lensFacing = CameraSelector.LENS_FACING_BACK
    private var selectedPreset: EffectPreset = EffectPresets.all.first()
    private var recordButton: Button? = null
    private var scanlinesEnabled = true
    private var flashEnabled = false
    private var dateStampEnabled = true
    private var watermarkEnabled = true
    private var selectedQuality = "HD"
    private var importedLut: CubeLut? = null
    private var importedLutName: String? = null

    private val imagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) openStillImage(uri)
    }
    private val lutPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importCubeLut(uri)
    }
    private val videoPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) startActivity(android.content.Intent(this, VideoEditorActivity::class.java).setData(uri))
    }

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result[Manifest.permission.CAMERA] == true) startCamera()
        else toast("Camera permission is required to use EternalVHS.")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cameraExecutor = Executors.newSingleThreadExecutor()
        selectedPreset = EffectPresets.byId(preferences.getString("selected_preset", null))
        scanlinesEnabled = preferences.getBoolean("scanlines_enabled", true)
        flashEnabled = preferences.getBoolean("flash_enabled", false)
        dateStampEnabled = preferences.getBoolean("date_stamp_enabled", true)
        watermarkEnabled = preferences.getBoolean("watermark_enabled", true)
        selectedQuality = preferences.getString("capture_quality", "HD") ?: "HD"
        loadSavedLut()
        lensFacing = preferences.getInt("lens_facing", CameraSelector.LENS_FACING_BACK)
        val processor = GlVhsSurfaceProcessor(selectedPreset.stack) { failure ->
            runOnUiThread {
                status.text = "EFFECT PIPELINE ERROR"
                toast("Video effect error: ${failure.localizedMessage ?: "unknown error"}")
            }
        }
        cameraEffect = EternalVhsCameraEffect(
            ContextCompat.getMainExecutor(this),
            processor,
            Consumer { failure ->
                runOnUiThread {
                    status.text = "CAMERA EFFECT ERROR"
                    toast("Camera effect stopped: ${failure.localizedMessage ?: "unknown error"}")
                }
            },
        )
        buildInterface()
        if (hasCameraPermission()) startCamera() else permissionLauncher.launch(requiredPermissions())
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(8, 9, 11))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(8))
        }
        val brand = TextView(this).apply {
            text = "ETERNALVHS"
            textSize = 18f
            letterSpacing = .18f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD)
        }
        status = TextView(this).apply {
            text = "STARTING GPU PIPELINE"
            textSize = 10f
            letterSpacing = .08f
            setTextColor(0xFFE7B85C.toInt())
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        header.addView(brand, LinearLayout.LayoutParams(0, dp(36), 1f))
        header.addView(status, LinearLayout.LayoutParams(0, dp(36), 1f))
        root.addView(header)

        val previewFrame = android.widget.FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        previewView = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        previewFrame.addView(previewView, android.widget.FrameLayout.LayoutParams(-1, -1))
        installPreviewGestures()
        root.addView(previewFrame, LinearLayout.LayoutParams(-1, 0, 1f))

        val filterTitle = TextView(this).apply {
            text = "EFFECT STOCKS  ·  LIVE GPU PROCESSING"
            textSize = 10f
            letterSpacing = .12f
            setTextColor(0xFFB4B8BF.toInt())
            setPadding(dp(18), dp(12), dp(18), dp(5))
        }
        root.addView(filterTitle)
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        filterStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(14), dp(2), dp(14), dp(12))
        }
        scroll.addView(filterStrip)
        root.addView(scroll)
        populateFilters()

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(8), dp(12), dp(18))
        }
        val flip = controlButton("FLIP") { switchCamera() }
        val photo = controlButton("PHOTO") { takePhoto() }
        recordButton = controlButton("● REC") { toggleRecording() }
        val texture = controlButton("SCANLINES") {
            scanlinesEnabled = !scanlinesEnabled
            preferences.edit().putBoolean("scanlines_enabled", scanlinesEnabled).apply()
            applySelectedEffect()
            toast(if (scanlinesEnabled) "Scanlines enabled" else "Scanlines disabled")
        }
        controls.addView(flip, weightedButton())
        controls.addView(photo, weightedButton())
        controls.addView(recordButton!!, weightedButton())
        controls.addView(texture, weightedButton())
        root.addView(controls)

        val tools = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(0), dp(12), dp(12))
        }
        tools.addView(controlButton("IMPORT PIC") { imagePicker.launch("image/*") }, weightedButton())
        tools.addView(controlButton("VIDEO") { videoPicker.launch("video/*") }, weightedButton())
        tools.addView(controlButton(".CUBE LUT") { lutPicker.launch(arrayOf("text/plain", "application/octet-stream", "*/*")) }, weightedButton())
        tools.addView(controlButton("SETTINGS") { showSettings() }, weightedButton())
        root.addView(tools)
        setContentView(root)
    }

    private fun populateFilters() {
        EffectPresets.all.forEach { preset ->
            val button = TextView(this).apply {
                text = preset.title.uppercase(Locale.ROOT)
                textSize = 10f
                letterSpacing = .03f
                gravity = Gravity.CENTER
                setPadding(dp(13), dp(11), dp(13), dp(11))
                setTextColor(Color.WHITE)
                setBackgroundColor(0xFF25282D.toInt())
                setOnClickListener {
                    selectedPreset = preset
                    preferences.edit().putString("selected_preset", preset.id).apply()
                    applySelectedEffect()
                    status.text = "LIVE · ${preset.title.uppercase(Locale.ROOT)}"
                    updateFilterSelection()
                }
            }
            button.tag = preset.id
            val params = LinearLayout.LayoutParams(-2, dp(38)).apply { marginEnd = dp(7) }
            filterStrip.addView(button, params)
        }
        updateFilterSelection()
        applySelectedEffect()
    }

    private fun applySelectedEffect() {
        val stack = selectedPreset.stack.withScanlines(scanlinesEnabled)
        cameraEffect.setStack(stack)
        cameraEffect.processor.setLut(importedLut)
        cameraEffect.processor.setOverlayOptions(dateStampEnabled, watermarkEnabled)
    }

    private fun updateFilterSelection() {
        for (i in 0 until filterStrip.childCount) {
            val child = filterStrip.getChildAt(i) as TextView
            val active = child.tag == selectedPreset.id
            child.setBackgroundColor(if (active) 0xFF9B7134.toInt() else 0xFF25282D.toInt())
        }
    }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                cameraProvider = provider
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                imageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setFlashMode(if (flashEnabled) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF)
                    .build()
                val requestedQuality = when (selectedQuality) {
                    "SD" -> Quality.SD
                    "FHD" -> Quality.FHD
                    else -> Quality.HD
                }
                val recorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(requestedQuality, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)))
                    .build()
                videoCapture = VideoCapture.withOutput(recorder)
                val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
                previewView.post {
                    try {
                        val viewPort = previewView.viewPort
                        if (viewPort == null) {
                            status.text = "WAITING FOR VIEWFINDER"
                            previewView.postDelayed({ startCamera() }, 150)
                            return@post
                        }
                        val group = UseCaseGroup.Builder()
                            .setViewPort(viewPort)
                            .addUseCase(preview)
                            .addUseCase(imageCapture!!)
                            .addUseCase(videoCapture!!)
                            .addEffect(cameraEffect)
                            .build()
                        provider.unbindAll()
                        activeCamera = provider.bindToLifecycle(this, selector, group)
                        status.text = "LIVE GPU · ${if (lensFacing == CameraSelector.LENS_FACING_BACK) "REAR" else "FRONT"} CAMERA"
                    } catch (error: Exception) {
                        status.text = "CAMERA ERROR"
                        toast("Could not bind camera: ${error.localizedMessage}")
                    }
                }
            } catch (error: Exception) {
                status.text = "CAMERA ERROR"
                toast("Could not start camera: ${error.localizedMessage}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun takePhoto() {
        val capture = imageCapture ?: return toast("Camera is not ready yet.")
        val name = "EternalVHS_${timestamp()}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/EternalVHS")
        }
        val output = ImageCapture.OutputFileOptions.Builder(contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values).build()
        capture.takePicture(output, cameraExecutor, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(result: ImageCapture.OutputFileResults) = runOnUiThread { toast("Effect photo saved to Pictures/EternalVHS") }
            override fun onError(exception: ImageCaptureException) = runOnUiThread { toast("Photo failed: ${exception.message}") }
        })
    }

    private fun toggleRecording() {
        val current = recording
        if (current != null) {
            current.stop()
            recordButton?.text = "● REC"
            return
        }
        val capture = videoCapture ?: return toast("Camera is not ready yet.")
        val name = "EternalVHS_${timestamp()}.mp4"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/EternalVHS")
        }
        val output = MediaStoreOutputOptions.Builder(contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(values).build()
        var pending = capture.output.prepareRecording(this, output)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            pending = pending.withAudioEnabled()
        }
        recording = pending.start(ContextCompat.getMainExecutor(this)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    recordButton?.text = "■ STOP"
                    status.text = "RECORDING · GPU EFFECT ACTIVE"
                }
                is VideoRecordEvent.Status -> {
                    val seconds = event.recordingStats.recordedDurationNanos / 1_000_000_000L
                    status.text = String.format(Locale.US, "REC %02d:%02d", seconds / 60, seconds % 60)
                }
                is VideoRecordEvent.Finalize -> {
                    recording = null
                    recordButton?.text = "● REC"
                    status.text = if (event.hasError()) "RECORDING ERROR" else "SAVED · EFFECT VIDEO"
                    if (event.hasError()) toast("Recording failed: ${event.error}") else toast("Effect video saved to Movies/EternalVHS")
                }
            }
        }
    }

    private fun showSettings() {
        val options = arrayOf(
            "Video quality: $selectedQuality",
            "Flash: ${if (flashEnabled) "On" else "Off"}",
            "Date stamp (live + imports): ${if (dateStampEnabled) "On" else "Off"}",
            "Watermark (live + imports): ${if (watermarkEnabled) "On" else "Off"}",
            "Imported LUT: ${importedLutName ?: "None"} (remove)"
        )
        AlertDialog.Builder(this)
            .setTitle("EternalVHS settings")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> AlertDialog.Builder(this).setTitle("Video quality")
                        .setSingleChoiceItems(arrayOf("SD · 480p", "HD · 720p", "FHD · 1080p"), listOf("SD", "HD", "FHD").indexOf(selectedQuality)) { dialog, choice ->
                            selectedQuality = listOf("SD", "HD", "FHD")[choice]
                            preferences.edit().putString("capture_quality", selectedQuality).apply()
                            dialog.dismiss()
                            if (recording == null) startCamera()
                            toast(if (recording == null) "Video quality set to $selectedQuality" else "$selectedQuality applies after the camera restarts")
                        }.setNegativeButton("Cancel", null).show()
                    1 -> {
                        flashEnabled = !flashEnabled
                        preferences.edit().putBoolean("flash_enabled", flashEnabled).apply()
                        if (activeCamera?.cameraInfo?.hasFlashUnit() != true && flashEnabled) {
                            flashEnabled = false
                            preferences.edit().putBoolean("flash_enabled", false).apply()
                            toast("This camera does not provide a flash.")
                        } else {
                            imageCapture?.flashMode = if (flashEnabled) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
                            toast("Flash ${if (flashEnabled) "enabled" else "disabled"}")
                        }
                    }
                    2 -> {
                        dateStampEnabled = !dateStampEnabled
                        preferences.edit().putBoolean("date_stamp_enabled", dateStampEnabled).apply()
                        applySelectedEffect()
                    }
                    3 -> {
                        watermarkEnabled = !watermarkEnabled
                        preferences.edit().putBoolean("watermark_enabled", watermarkEnabled).apply()
                        applySelectedEffect()
                    }
                    4 -> {
                        File(filesDir, "user.cube").delete()
                        importedLut = null
                        importedLutName = null
                        cameraEffect.processor.setLut(null)
                        preferences.edit().remove("lut_name").apply()
                        toast("Imported LUT removed")
                    }
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openStillImage(uri: android.net.Uri) {
        cameraExecutor.execute {
            try {
                val source = decodeStillImage(uri)
                val stamp = if (dateStampEnabled) SimpleDateFormat("yyyy:MM:dd HH:mm", Locale.getDefault()).format(Date()) else null
                val rendered = BitmapEffectProcessor.render(
                    source = source,
                    stack = selectedPreset.stack.withScanlines(scanlinesEnabled),
                    lut = importedLut,
                    stamp = stamp,
                    watermark = watermarkEnabled,
                )
                if (rendered !== source) source.recycle()
                runOnUiThread { showStillEditor(rendered) }
            } catch (failure: Throwable) {
                runOnUiThread { toast("Image import failed: ${failure.localizedMessage}") }
            }
        }
    }

    private fun decodeStillImage(uri: android.net.Uri): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: throw IllegalStateException("Could not read image dimensions")
        var sample = 1
        while (bounds.outWidth / sample > 2048 || bounds.outHeight / sample > 2048) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IllegalStateException("Could not decode selected image")
    }

    private fun showStillEditor(bitmap: Bitmap) {
        val image = ImageView(this).apply {
            setImageBitmap(bitmap)
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.BLACK)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val scroller = ScrollView(this).apply { addView(image) }
        AlertDialog.Builder(this)
            .setTitle("Still · ${selectedPreset.title} (reduced effect set)")
            .setView(scroller)
            .setPositiveButton("Save edited photo") { _, _ -> saveEditedPhoto(bitmap) }
            .setNeutralButton("Discard", null)
            .setOnDismissListener { image.setImageDrawable(null); if (!bitmap.isRecycled) bitmap.recycle() }
            .show()
    }

    private fun saveEditedPhoto(bitmap: Bitmap) {
        val exportBitmap = bitmap.copy(Bitmap.Config.ARGB_8888, false)
        cameraExecutor.execute {
            try {
                val name = "EternalVHS_Edit_${timestamp()}.jpg"
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                    if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/EternalVHS/Edited")
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Could not create output photo")
                val success = contentResolver.openOutputStream(uri)?.use { exportBitmap.compress(Bitmap.CompressFormat.JPEG, 94, it) } ?: false
                if (!success) throw IllegalStateException("Could not write edited photo")
                runOnUiThread { toast("Edited photo saved to Pictures/EternalVHS/Edited") }
            } catch (failure: Throwable) {
                runOnUiThread { toast("Export failed: ${failure.localizedMessage}") }
            } finally {
                if (!exportBitmap.isRecycled) exportBitmap.recycle()
            }
        }
    }

    private fun importCubeLut(uri: android.net.Uri) {
        cameraExecutor.execute {
            try {
                val lutFile = File(filesDir, "user.cube")
                contentResolver.openInputStream(uri)?.use { input ->
                    lutFile.outputStream().use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("Could not open LUT file")
                val parsed = CubeLut.parse(lutFile)
                importedLut = parsed
                importedLutName = parsed.title
                cameraEffect.processor.setLut(parsed)
                preferences.edit().putString("lut_name", parsed.title).apply()
                runOnUiThread { toast("Imported .cube LUT: ${parsed.title}. Applying it to the live camera and imported media.") }
            } catch (failure: Throwable) {
                File(filesDir, "user.cube").delete()
                runOnUiThread { toast("LUT import failed: ${failure.localizedMessage}") }
            }
        }
    }

    private fun loadSavedLut() {
        val file = File(filesDir, "user.cube")
        if (file.exists()) {
            runCatching { CubeLut.parse(file) }.onSuccess {
                importedLut = it
                importedLutName = it.title
            }.onFailure { file.delete() }
        }
    }

    private fun switchCamera() {
        if (recording != null) return toast("Stop recording before switching cameras.")
        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
        preferences.edit().putInt("lens_facing", lensFacing).apply()
        startCamera()
    }

    private fun installPreviewGestures() {
        val scaleDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val info = activeCamera?.cameraInfo?.zoomState?.value ?: return false
                val next = (info.zoomRatio * detector.scaleFactor).coerceIn(info.minZoomRatio, info.maxZoomRatio)
                activeCamera?.cameraControl?.setZoomRatio(next)
                return true
            }
        })
        previewView.setOnTouchListener { _, event ->
            scaleDetector.onTouchEvent(event)
            if (event.action == MotionEvent.ACTION_UP && !scaleDetector.isInProgress) {
                val point = previewView.meteringPointFactory.createPoint(event.x, event.y)
                val action = FocusMeteringAction.Builder(point).setAutoCancelDuration(3, java.util.concurrent.TimeUnit.SECONDS).build()
                activeCamera?.cameraControl?.startFocusAndMetering(action)
            }
            true
        }
    }

    private fun controlButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        textSize = 10f
        isAllCaps = false
        setTextColor(Color.WHITE)
        setBackgroundTintList(android.content.res.ColorStateList.valueOf(if (label.contains("REC")) 0xFF9B3434.toInt() else 0xFF24272C.toInt()))
        setOnClickListener { action() }
    }

    private fun weightedButton() = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
        marginStart = dp(3); marginEnd = dp(3)
    }
    private fun requiredPermissions(): Array<String> = buildList {
        add(Manifest.permission.CAMERA)
        add(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT <= 28) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }.toTypedArray()
    private fun hasCameraPermission() = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    private fun timestamp() = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    override fun onDestroy() {
        recording?.stop()
        cameraProvider?.unbindAll()
        activeCamera = null
        cameraEffect.processor.close()
        cameraExecutor.shutdown()
        super.onDestroy()
    }
}

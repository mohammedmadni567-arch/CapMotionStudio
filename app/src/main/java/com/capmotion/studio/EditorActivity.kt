package com.capmotion.studio

import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Gravity
import android.view.MotionEvent
import android.view.TextureView
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.RgbFilter
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.*
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.*

@OptIn(UnstableApi::class)
class EditorActivity : AppCompatActivity() {

    private enum class VideoEffectPreset(
        val title: String,
        val category: String,
        val accentHex: String
    ) {
        NONE("None", "Basic", AppTheme.TEXT_SECONDARY),
        VIVID("Vivid Pop", "Color", "#20D9C5"),
        WARM("Warm Film", "Color", "#FF9F43"),
        COOL("Cool Teal", "Color", "#36A8FF"),
        RETRO("Retro 90s", "Retro", "#F368E0"),
        BW("B&W Noir", "Retro", "#E0E0E0"),
        FADE("Soft Fade", "Cinema", "#A29BFE"),
        CONTRAST("Punch HDR", "Cinema", "#FF6B6B"),
        GLITCH("Glitch Shift", "Motion", "#00F5D4"),
        SHAKE("Shake Pulse", "Motion", "#FEE440"),
        GLOW("Neon Glow", "Style", "#9B5DE5")
    }

    private enum class CanvasRatio(val label: String, val ratioW: Int, val ratioH: Int) {
        PORTRAIT("9:16", 9, 16),
        LANDSCAPE("16:9", 16, 9),
        SQUARE("1:1", 1, 1),
        FEED("4:5", 4, 5)
    }

    private lateinit var storage: ProjectStorage
    private var project: VideoProject? = null
    private var player: ExoPlayer? = null
    private var bgMusicPlayer: MediaPlayer? = null
    private var activeTransformer: Transformer? = null

    private lateinit var textureView: TextureView
    private lateinit var previewContainer: FrameLayout
    private lateinit var effectTintOverlay: View
    private lateinit var stickerOverlayBadge: TextView
    private lateinit var overlayTextView: TextView
    private lateinit var txtTime: TextView
    private lateinit var btnPlayIcon: ImageView
    private lateinit var btnRatioChip: TextView
    private lateinit var btnResChip: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var filmstripContainer: LinearLayout
    private lateinit var audioTrackChip: TextView
    private lateinit var overlayTrackChip: TextView
    private lateinit var effectsStripContainer: LinearLayout
    private lateinit var activeEffectBadge: TextView
    private lateinit var clipInfoLabel: TextView
    private lateinit var muteLabel: TextView
    private lateinit var speedLabel: TextView

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isUserSeeking = false
    private var currentClipIndex = 0
    private var currentSpeed = 1.0f
    private var isMuted = false
    private var musicUri: Uri? = null
    private var musicVolume = 0.7f
    private var overlayText = ""
    private var stickerLabel = ""
    private var selectedRatio = CanvasRatio.PORTRAIT
    private var selectedEffect = VideoEffectPreset.NONE

    private val addClipLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            addClipsToProject(uris)
        }
    }

    private val pickAudioLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            attachBackgroundAudio(uri)
        }
    }

    private val progressUpdater = object : Runnable {
        override fun run() {
            val p = player
            if (p != null && !isUserSeeking) {
                val pos = p.currentPosition.coerceAtLeast(0L)
                val dur = p.duration.coerceAtLeast(1L)
                txtTime.text = "${ProjectStorage.formatDuration(pos)} / ${ProjectStorage.formatDuration(dur)}"
                seekBar.max = dur.toInt()
                seekBar.progress = pos.toInt()
                applyLiveMotionTick(p.isPlaying, pos)
                syncMusicPlayback(p.isPlaying, pos)
            }
            mainHandler.postDelayed(this, 60)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        storage = ProjectStorage(this)
        window.statusBarColor = Color.parseColor(AppTheme.BG_MAIN)
        window.navigationBarColor = Color.parseColor(AppTheme.BG_TOOLBAR)

        val projectId = intent.getStringExtra("PROJECT_ID") ?: ""
        project = storage.getActiveProjects().find { it.id == projectId }

        if (project == null) {
            Toast.makeText(this, "Project not found", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        buildEditorUI()
        setupExoPlayer()
        loadTimelineFilmstrip()
        renderEffectsStrip()
        applyEffectToPreview(VideoEffectPreset.NONE)
        applyAspectRatioToPreview()
        mainHandler.post(progressUpdater)
    }

    override fun onPause() {
        super.onPause()
        player?.pause()
        bgMusicPlayer?.pause()
        project?.let { storage.saveProject(it) }
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacks(progressUpdater)
        activeTransformer?.cancel()
        uiScope.cancel()
        releaseMusicPlayer()
        player?.release()
        player = null
    }

    private fun dp(v: Int): Int = AppTheme.dp(this, v)

    private fun iconView(type: IconType, sizeDp: Int, tintHex: String = AppTheme.TEXT_PRIMARY): ImageView {
        return ImageView(this).apply {
            setImageDrawable(VectorIconDrawable(type, tintHex))
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        }
    }

    private fun buildEditorUI() {
        val proj = project ?: return
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(AppTheme.BG_MAIN))
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor(AppTheme.BG_MAIN))
            setPadding(dp(10), dp(10), dp(10), dp(8))
        }
        val backBtn = iconView(IconType.BACK, 22, AppTheme.TEXT_PRIMARY).apply {
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
            setPadding(dp(6), dp(6), dp(6), dp(6))
            setOnClickListener {
                storage.saveProject(proj)
                finish()
            }
        }
        topBar.addView(backBtn)

        topBar.addView(TextView(this).apply {
            text = proj.name
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor(AppTheme.TEXT_PRIMARY))
            setPadding(dp(6), 0, dp(6), 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })

        btnRatioChip = TextView(this).apply {
            text = "${selectedRatio.label} ▾"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor(AppTheme.ACCENT))
            background = AppTheme.roundedBg(this@EditorActivity, AppTheme.BG_CARD, 8, AppTheme.BORDER, 1)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(6) }
            setOnClickListener { showRatioPicker() }
        }
        topBar.addView(btnRatioChip)

        btnResChip = TextView(this).apply {
            text = "${proj.resolution} ▾"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor(AppTheme.TEXT_PRIMARY))
            background = AppTheme.roundedBg(this@EditorActivity, AppTheme.BG_CARD, 8, AppTheme.BORDER, 1)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(6) }
            setOnClickListener { showResolutionPicker() }
        }
        topBar.addView(btnResChip)

        topBar.addView(TextView(this).apply {
            text = "Export"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor(AppTheme.BG_MAIN))
            background = AppTheme.roundedBg(this@EditorActivity, AppTheme.ACCENT, 8)
            setPadding(dp(12), dp(7), dp(12), dp(7))
            setOnClickListener { startHardwareMp4Export() }
        })
        root.addView(topBar)

        val stageHolder = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.15f)
            setBackgroundColor(Color.parseColor(AppTheme.BG_MAIN))
        }

        previewContainer = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            )
            setBackgroundColor(Color.BLACK)
        }
        textureView = TextureView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            )
            setOnClickListener { togglePlayPause() }
        }
        previewContainer.addView(textureView)

        effectTintOverlay = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.TRANSPARENT)
            isClickable = false
            isFocusable = false
        }
        previewContainer.addView(effectTintOverlay)

        activeEffectBadge = TextView(this).apply {
            text = "Effect: None"
            textSize = 10.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor(AppTheme.ACCENT))
            background = AppTheme.roundedBg(this@EditorActivity, "#CC101114", 8, AppTheme.BORDER, 1)
            setPadding(dp(9), dp(4), dp(9), dp(4))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            ).apply {
                topMargin = dp(8)
                leftMargin = dp(8)
            }
        }
        previewContainer.addView(activeEffectBadge)

        stickerOverlayBadge = TextView(this).apply {
            visibility = View.GONE
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor(AppTheme.BG_MAIN))
            background = AppTheme.roundedBg(this@EditorActivity, AppTheme.ACCENT, 14)
            setPadding(dp(12), dp(5), dp(12), dp(5))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                topMargin = dp(8)
                rightMargin = dp(8)
            }
        }
        previewContainer.addView(stickerOverlayBadge)

        var dX = 0f
        var dY = 0f
        overlayTextView = TextView(this).apply {
            visibility = View.GONE
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setShadowLayer(6f, 2f, 2f, Color.BLACK)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
            setOnTouchListener { v, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        dX = v.x - event.rawX
                        dY = v.y - event.rawY
                    }
                    MotionEvent.ACTION_MOVE -> {
                        v.x = event.rawX + dX
                        v.y = event.rawY + dY
                    }
                }
                true
            }
        }
        previewContainer.addView(overlayTextView)

        stageHolder.addView(previewContainer)
        root.addView(stageHolder)

        val ctrlBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor(AppTheme.BG_MAIN))
            setPadding(dp(14), dp(4), dp(14), dp(4))
        }
        txtTime = TextView(this).apply {
            text = "00:00 / ${ProjectStorage.formatDuration(proj.durationMs)}"
            textSize = 11.5f
            setTextColor(Color.parseColor(AppTheme.TEXT_SECONDARY))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        ctrlBar.addView(txtTime)

        btnPlayIcon = iconView(IconType.PLAY, 24, AppTheme.TEXT_PRIMARY).apply {
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener { togglePlayPause() }
        }
        ctrlBar.addView(btnPlayIcon)

        clipInfoLabel = TextView(this).apply {
            text = "Clip ${if (proj.clips.isEmpty()) 0 else 1}/${proj.clips.size}"
            textSize = 11.5f
            gravity = Gravity.END
            setTextColor(Color.parseColor(AppTheme.ACCENT))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        ctrlBar.addView(clipInfoLabel)
        root.addView(ctrlBar)

        val timelinePanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.35f)
            setBackgroundColor(Color.parseColor(AppTheme.BG_SECONDARY))
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }

        seekBar = SeekBar(this).apply {
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        player?.seekTo(progress.toLong())
                        syncMusicPlayback(player?.isPlaying == true, progress.toLong())
                        val dur = player?.duration?.coerceAtLeast(1L) ?: 1L
                        txtTime.text = "${ProjectStorage.formatDuration(progress.toLong())} / ${ProjectStorage.formatDuration(dur)}"
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) { isUserSeeking = true }
                override fun onStopTrackingTouch(sb: SeekBar?) { isUserSeeking = false }
            })
        }
        timelinePanel.addView(seekBar)

        val trackRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(3), 0, dp(3))
        }
        val filmScroll = HorizontalScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f)
            isHorizontalScrollBarEnabled = false
            background = AppTheme.roundedBg(this@EditorActivity, AppTheme.BG_CARD, 8, AppTheme.ACCENT, 1)
        }
        filmstripContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(2), dp(2), dp(2))
        }
        filmScroll.addView(filmstripContainer)
        trackRow.addView(filmScroll)

        val addBtn = FrameLayout(this).apply {
            background = AppTheme.roundedBg(this@EditorActivity, AppTheme.TEXT_PRIMARY, 8)
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { leftMargin = dp(10) }
            setOnClickListener { addClipLauncher.launch(arrayOf("video/*", "image/*")) }
        }
        addBtn.addView(iconView(IconType.PLUS, 18, AppTheme.BG_MAIN).apply {
            layoutParams = FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER)
        })
        trackRow.addView(addBtn)
        timelinePanel.addView(trackRow)

        val subTracksRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(2), 0, dp(4))
        }
        audioTrackChip = TextView(this).apply {
            text = "♪ Add Music"
            textSize = 10.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor(AppTheme.ACCENT_SECONDARY))
            background = AppTheme.roundedBg(this@EditorActivity, AppTheme.BG_CARD, 6, AppTheme.BORDER, 1)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = dp(6)
            }
            setOnClickListener { showAudioOptionsDialog() }
        }
        overlayTrackChip = TextView(this).apply {
            text = "★ Overlay / Sticker"
            textSize = 10.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor(AppTheme.ACCENT))
            background = AppTheme.roundedBg(this@EditorActivity, AppTheme.BG_CARD, 6, AppTheme.BORDER, 1)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { showStickerPickerDialog() }
        }
        subTracksRow.addView(audioTrackChip)
        subTracksRow.addView(overlayTrackChip)
        timelinePanel.addView(subTracksRow)

        val effectsScroll = HorizontalScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            isHorizontalScrollBarEnabled = false
        }
        effectsStripContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        effectsScroll.addView(effectsStripContainer)
        timelinePanel.addView(effectsScroll)

        root.addView(timelinePanel)

        val divider = View(this).apply {
            setBackgroundColor(Color.parseColor(AppTheme.BORDER))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        }
        root.addView(divider)

        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor(AppTheme.BG_TOOLBAR))
            setPadding(dp(4), dp(10), dp(4), dp(12))
        }

        bottomBar.addView(buildToolAction("Split", IconType.VIDEO) { splitCurrentClip() })
        val speedAction = buildToolAction("1.0x", IconType.PLAY) { cycleSpeed() }
        speedLabel = speedAction.getChildAt(1) as TextView
        bottomBar.addView(speedAction)

        val muteAction = buildToolAction("Mute", IconType.BELL) { toggleMute() }
        muteLabel = muteAction.getChildAt(1) as TextView
        bottomBar.addView(muteAction)

        bottomBar.addView(buildToolAction("Audio", IconType.FOLDER) { showAudioOptionsDialog() })
        bottomBar.addView(buildToolAction("Text", IconType.AI_SPARK) { showTextDialog() })
        bottomBar.addView(buildToolAction("Delete", IconType.TRASH) { deleteCurrentClip() })

        root.addView(bottomBar)
        setContentView(root)
    }

    private fun applyAspectRatioToPreview() {
        val parent = previewContainer.parent as? FrameLayout ?: return
        parent.post {
            val maxW = parent.width
            val maxH = parent.height
            if (maxW <= 0 || maxH <= 0) return@post

            val targetRatio = selectedRatio.ratioW.toFloat() / selectedRatio.ratioH.toFloat()
            val maxRatio = maxW.toFloat() / maxH.toFloat()

            val finalW: Int
            val finalH: Int
            if (targetRatio > maxRatio) {
                finalW = maxW
                finalH = (maxW / targetRatio).toInt().coerceAtLeast(dp(80))
            } else {
                finalH = maxH
                finalW = (maxH * targetRatio).toInt().coerceAtLeast(dp(80))
            }
            previewContainer.layoutParams = FrameLayout.LayoutParams(finalW, finalH, Gravity.CENTER)
            previewContainer.requestLayout()
        }
    }

    private fun showRatioPicker() {
        val items = CanvasRatio.entries.map { it.label }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Canvas Aspect Ratio")
            .setItems(items) { _, idx ->
                selectedRatio = CanvasRatio.entries[idx]
                btnRatioChip.text = "${selectedRatio.label} ▾"
                project?.let {
                    it.aspectRatio = selectedRatio.label
                    storage.saveProject(it)
                }
                applyAspectRatioToPreview()
            }
            .show()
    }

    private fun showStickerPickerDialog() {
        val stickers = arrayOf("None", "★ CAPMOTION", "▶ REELS HD", "✦ PRO EDIT", "♥ TRENDING")
        AlertDialog.Builder(this)
            .setTitle("Overlay Badge / Sticker")
            .setItems(stickers) { _, idx ->
                stickerLabel = if (idx == 0) "" else stickers[idx]
                if (stickerLabel.isEmpty()) {
                    stickerOverlayBadge.visibility = View.GONE
                    overlayTrackChip.text = "★ Overlay / Sticker"
                } else {
                    stickerOverlayBadge.text = stickerLabel
                    stickerOverlayBadge.visibility = View.VISIBLE
                    overlayTrackChip.text = "★ $stickerLabel"
                }
            }
            .show()
    }

    private fun renderEffectsStrip() {
        effectsStripContainer.removeAllViews()
        VideoEffectPreset.entries.forEach { preset ->
            val isSelected = preset == selectedEffect
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = AppTheme.roundedBg(
                    this@EditorActivity,
                    if (isSelected) AppTheme.BG_CARD else AppTheme.BG_MAIN,
                    8,
                    if (isSelected) preset.accentHex else AppTheme.BORDER,
                    if (isSelected) 2 else 1
                )
                setPadding(dp(10), dp(6), dp(10), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = dp(8) }
                setOnClickListener {
                    selectedEffect = preset
                    renderEffectsStrip()
                    applyEffectToPreview(preset)
                }
            }
            card.addView(TextView(this).apply {
                text = preset.category.uppercase(Locale.US)
                textSize = 9f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor(preset.accentHex))
            })
            card.addView(TextView(this).apply {
                text = preset.title
                textSize = 11.5f
                typeface = if (isSelected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setTextColor(Color.parseColor(if (isSelected) AppTheme.TEXT_PRIMARY else AppTheme.TEXT_SECONDARY))
                setPadding(0, dp(2), 0, 0)
            })
            effectsStripContainer.addView(card)
        }
    }

    private fun buildColorMatrixForPreset(preset: VideoEffectPreset): ColorMatrix? {
        return when (preset) {
            VideoEffectPreset.NONE, VideoEffectPreset.GLITCH, VideoEffectPreset.SHAKE -> null
            VideoEffectPreset.VIVID -> ColorMatrix().apply {
                setSaturation(1.55f)
                postConcat(ColorMatrix(floatArrayOf(
                    1.08f, 0f, 0f, 0f, 6f,
                    0f, 1.08f, 0f, 0f, 6f,
                    0f, 0f, 1.10f, 0f, 8f,
                    0f, 0f, 0f, 1f, 0f
                )))
            }
            VideoEffectPreset.WARM -> ColorMatrix(floatArrayOf(
                1.18f, 0.04f, 0f, 0f, 10f,
                0.03f, 1.04f, 0f, 0f, 4f,
                0f, 0f, 0.85f, 0f, -6f,
                0f, 0f, 0f, 1f, 0f
            ))
            VideoEffectPreset.COOL -> ColorMatrix(floatArrayOf(
                0.86f, 0f, 0.04f, 0f, -4f,
                0f, 1.02f, 0.04f, 0f, 4f,
                0.04f, 0.04f, 1.22f, 0f, 12f,
                0f, 0f, 0f, 1f, 0f
            ))
            VideoEffectPreset.RETRO -> ColorMatrix(floatArrayOf(
                0.393f + 0.607f * 0.65f, 0.769f * 0.65f, 0.189f * 0.65f, 0f, 8f,
                0.349f * 0.65f, 0.686f + 0.314f * 0.65f, 0.168f * 0.65f, 0f, 4f,
                0.272f * 0.65f, 0.534f * 0.65f, 0.131f + 0.869f * 0.65f, 0f, -4f,
                0f, 0f, 0f, 1f, 0f
            ))
            VideoEffectPreset.BW -> ColorMatrix().apply {
                setSaturation(0f)
                postConcat(ColorMatrix(floatArrayOf(
                    1.15f, 0f, 0f, 0f, -10f,
                    0f, 1.15f, 0f, 0f, -10f,
                    0f, 0f, 1.15f, 0f, -10f,
                    0f, 0f, 0f, 1f, 0f
                )))
            }
            VideoEffectPreset.FADE -> ColorMatrix(floatArrayOf(
                0.88f, 0f, 0f, 0f, 24f,
                0f, 0.88f, 0f, 0f, 24f,
                0f, 0f, 0.90f, 0f, 26f,
                0f, 0f, 0f, 1f, 0f
            ))
            VideoEffectPreset.CONTRAST -> ColorMatrix(floatArrayOf(
                1.35f, 0f, 0f, 0f, -26f,
                0f, 1.35f, 0f, 0f, -26f,
                0f, 0f, 1.35f, 0f, -26f,
                0f, 0f, 0f, 1f, 0f
            ))
            VideoEffectPreset.GLOW -> ColorMatrix().apply {
                setSaturation(1.45f)
                postConcat(ColorMatrix(floatArrayOf(
                    1.12f, 0f, 0.08f, 0f, 10f,
                    0f, 1.04f, 0.06f, 0f, 6f,
                    0.08f, 0.04f, 1.20f, 0f, 14f,
                    0f, 0f, 0f, 1f, 0f
                )))
            }
        }
    }

    private fun applyEffectToPreview(preset: VideoEffectPreset) {
        val cm = buildColorMatrixForPreset(preset)
        val layerPaint = Paint().apply {
            if (cm != null) {
                colorFilter = ColorMatrixColorFilter(cm)
            }
        }
        textureView.setLayerType(View.LAYER_TYPE_HARDWARE, if (cm != null) layerPaint else null)
        textureView.translationX = 0f
        textureView.translationY = 0f
        textureView.scaleX = 1f
        textureView.scaleY = 1f

        effectTintOverlay.setBackgroundColor(
            when (preset) {
                VideoEffectPreset.WARM -> Color.parseColor("#18FF9F43")
                VideoEffectPreset.COOL -> Color.parseColor("#1836A8FF")
                VideoEffectPreset.RETRO -> Color.parseColor("#16F368E0")
                VideoEffectPreset.GLOW -> Color.parseColor("#1C9B5DE5")
                else -> Color.TRANSPARENT
            }
        )
        activeEffectBadge.text = "Effect: ${preset.title}"
        activeEffectBadge.setTextColor(Color.parseColor(preset.accentHex))
    }

    private fun applyLiveMotionTick(isPlaying: Boolean, positionMs: Long) {
        if (!isPlaying) return
        when (selectedEffect) {
            VideoEffectPreset.GLITCH -> {
                val pulse = ((positionMs / 120L) % 5L) == 0L
                if (pulse) {
                    textureView.translationX = (((positionMs % 17L) - 8L) * 1.4f)
                    effectTintOverlay.setBackgroundColor(Color.parseColor("#2400F5D4"))
                } else {
                    textureView.translationX = 0f
                    effectTintOverlay.setBackgroundColor(Color.TRANSPARENT)
                }
            }
            VideoEffectPreset.SHAKE -> {
                val amp = 4.5f
                textureView.translationX = (Math.sin(positionMs * 0.045) * amp).toFloat()
                textureView.translationY = (Math.cos(positionMs * 0.06) * amp).toFloat()
            }
            else -> Unit
        }
    }

    private fun showAudioOptionsDialog() {
        val opts = if (musicUri != null) {
            arrayOf("Replace Background Music", "Adjust Music Volume (${(musicVolume * 100).toInt()}%)", "Remove Music")
        } else {
            arrayOf("Pick Audio / Music File")
        }
        AlertDialog.Builder(this)
            .setTitle("Audio Track")
            .setItems(opts) { _, which ->
                if (musicUri != null) {
                    when (which) {
                        0 -> pickAudioLauncher.launch(arrayOf("audio/*"))
                        1 -> showMusicVolumeDialog()
                        2 -> clearBackgroundAudio()
                    }
                } else {
                    pickAudioLauncher.launch(arrayOf("audio/*"))
                }
            }
            .show()
    }

    private fun showMusicVolumeDialog() {
        val levels = arrayOf("25%", "50%", "70% (Default)", "100%")
        val values = floatArrayOf(0.25f, 0.5f, 0.7f, 1.0f)
        AlertDialog.Builder(this)
            .setTitle("Background Music Volume")
            .setItems(levels) { _, idx ->
                musicVolume = values[idx]
                bgMusicPlayer?.setVolume(musicVolume, musicVolume)
                updateAudioTrackChip()
            }
            .show()
    }

    private fun attachBackgroundAudio(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) { }
        releaseMusicPlayer()
        musicUri = uri
        try {
            bgMusicPlayer = MediaPlayer().apply {
                setDataSource(this@EditorActivity, uri)
                isLooping = true
                setVolume(musicVolume, musicVolume)
                prepare()
            }
            updateAudioTrackChip()
            Toast.makeText(this, "Music attached to audio track", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            musicUri = null
            Toast.makeText(this, "Could not load selected audio", Toast.LENGTH_SHORT).show()
        }
    }

    private fun clearBackgroundAudio() {
        releaseMusicPlayer()
        musicUri = null
        updateAudioTrackChip()
        Toast.makeText(this, "Background music removed", Toast.LENGTH_SHORT).show()
    }

    private fun releaseMusicPlayer() {
        try {
            bgMusicPlayer?.stop()
        } catch (_: Exception) { }
        bgMusicPlayer?.release()
        bgMusicPlayer = null
    }

    private fun updateAudioTrackChip() {
        audioTrackChip.text = if (musicUri != null) {
            "♪ Music ${(musicVolume * 100).toInt()}%"
        } else {
            "♪ Add Music"
        }
    }

    private fun syncMusicPlayback(isPlaying: Boolean, positionMs: Long) {
        val mp = bgMusicPlayer ?: return
        try {
            if (isPlaying) {
                if (!mp.isPlaying) {
                    mp.start()
                }
                if (mp.duration > 0) {
                    val targetPos = (positionMs % mp.duration).toInt()
                    if (Math.abs(mp.currentPosition - targetPos) > 450) {
                        mp.seekTo(targetPos)
                    }
                }
            } else if (mp.isPlaying) {
                mp.pause()
            }
        } catch (_: Exception) { }
    }

    private fun buildToolAction(label: String, icon: IconType, onClick: () -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onClick() }
            addView(iconView(icon, 20, AppTheme.TEXT_PRIMARY))
            addView(TextView(context).apply {
                text = label
                textSize = 10.5f
                setTextColor(Color.parseColor(AppTheme.TEXT_SECONDARY))
                setPadding(0, dp(4), 0, 0)
            })
        }
    }

    private fun setupExoPlayer() {
        val proj = project ?: return
        player?.release()

        val exo = ExoPlayer.Builder(this).build()
        player = exo
        exo.setVideoTextureView(textureView)

        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                btnPlayIcon.setImageDrawable(
                    VectorIconDrawable(if (isPlaying) IconType.PAUSE else IconType.PLAY, AppTheme.TEXT_PRIMARY)
                )
                if (!isPlaying) {
                    applyEffectToPreview(selectedEffect)
                    bgMusicPlayer?.pause()
                } else {
                    syncMusicPlayback(true, exo.currentPosition.coerceAtLeast(0L))
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentClipIndex = exo.currentMediaItemIndex
                clipInfoLabel.text = "Clip ${currentClipIndex + 1}/${proj.clips.size}"
            }
        })

        proj.clips.forEach { clip ->
            val item = MediaItem.Builder()
                .setUri(Uri.parse(clip.uriString))
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(clip.trimStartMs)
                        .setEndPositionMs(clip.trimEndMs)
                        .build()
                )
                .build()
            exo.addMediaItem(item)
        }

        exo.prepare()
    }

    private fun togglePlayPause() {
        val p = player ?: return
        if (p.isPlaying) {
            p.pause()
        } else {
            if (p.playbackState == Player.STATE_ENDED) {
                p.seekTo(0)
            }
            p.play()
        }
    }

    private fun toggleMute() {
        isMuted = !isMuted
        player?.volume = if (isMuted) 0f else 1f
        muteLabel.text = if (isMuted) "Muted" else "Mute"
        muteLabel.setTextColor(Color.parseColor(if (isMuted) AppTheme.ACCENT else AppTheme.TEXT_SECONDARY))
    }

    private fun cycleSpeed() {
        currentSpeed = when (currentSpeed) {
            1.0f -> 1.5f
            1.5f -> 2.0f
            2.0f -> 0.5f
            else -> 1.0f
        }
        player?.setPlaybackSpeed(currentSpeed)
        speedLabel.text = "${currentSpeed}x"
        speedLabel.setTextColor(Color.parseColor(if (currentSpeed != 1.0f) AppTheme.ACCENT else AppTheme.TEXT_SECONDARY))
    }

    private fun showTextDialog() {
        val input = EditText(this).apply {
            hint = "Enter overlay text..."
            setText(overlayText)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = AppTheme.roundedBg(this@EditorActivity, AppTheme.BG_CARD, 8, AppTheme.BORDER, 1)
        }
        val wrap = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor(AppTheme.BG_SECONDARY))
            setPadding(dp(16), dp(16), dp(16), dp(8))
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle("Text Overlay")
            .setView(wrap)
            .setPositiveButton("Apply") { _, _ ->
                overlayText = input.text.toString().trim()
                if (overlayText.isEmpty()) {
                    overlayTextView.visibility = View.GONE
                } else {
                    overlayTextView.text = overlayText
                    overlayTextView.visibility = View.VISIBLE
                }
            }
            .setNegativeButton("Clear") { _, _ ->
                overlayText = ""
                overlayTextView.visibility = View.GONE
            }
            .show()
    }

    private fun splitCurrentClip() {
        val proj = project ?: return
        val p = player ?: return
        if (proj.clips.isEmpty()) return

        val idx = p.currentMediaItemIndex.coerceIn(0, proj.clips.lastIndex)
        val clip = proj.clips[idx]
        val splitPoint = clip.trimStartMs + p.currentPosition

        if (splitPoint <= clip.trimStartMs + 300L || splitPoint >= clip.trimEndMs - 300L) {
            Toast.makeText(this, "Move playhead away from clip edges to split", Toast.LENGTH_SHORT).show()
            return
        }

        val firstHalf = clip.copy(trimEndMs = splitPoint)
        val secondHalf = clip.copy(id = UUID.randomUUID().toString(), trimStartMs = splitPoint)
        proj.clips[idx] = firstHalf
        proj.clips.add(idx + 1, secondHalf)
        storage.saveProject(proj)

        setupExoPlayer()
        loadTimelineFilmstrip()
        Toast.makeText(this, "Clip Split! Total clips: ${proj.clips.size}", Toast.LENGTH_SHORT).show()
    }

    private fun deleteCurrentClip() {
        val proj = project ?: return
        if (proj.clips.size <= 1) {
            Toast.makeText(this, "Cannot delete the last remaining clip", Toast.LENGTH_SHORT).show()
            return
        }
        val idx = (player?.currentMediaItemIndex ?: 0).coerceIn(0, proj.clips.lastIndex)
        proj.clips.removeAt(idx)
        storage.saveProject(proj)
        setupExoPlayer()
        loadTimelineFilmstrip()
        Toast.makeText(this, "Clip removed", Toast.LENGTH_SHORT).show()
    }

    private fun addClipsToProject(uris: List<Uri>) {
        val proj = project ?: return
        uiScope.launch {
            val newClips = withContext(Dispatchers.IO) {
                uris.map { uri ->
                    try {
                        contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    } catch (_: Exception) { }
                    val mime = contentResolver.getType(uri) ?: ""
                    val isVideo = mime.startsWith("video")
                    var durMs = 5000L
                    if (isVideo) {
                        try {
                            val r = MediaMetadataRetriever()
                            r.setDataSource(this@EditorActivity, uri)
                            durMs = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 5000L
                            r.release()
                        } catch (_: Exception) { }
                    }
                    MediaClip(uriString = uri.toString(), isVideo = isVideo, durationMs = durMs, trimStartMs = 0L, trimEndMs = durMs)
                }
            }
            proj.clips.addAll(newClips)
            storage.saveProject(proj)
            setupExoPlayer()
            loadTimelineFilmstrip()
            Toast.makeText(this@EditorActivity, "Added ${newClips.size} clip(s)", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showResolutionPicker() {
        val proj = project ?: return
        val options = arrayOf("720P • 30fps", "1080P • 60fps", "2K QHD • 60fps")
        AlertDialog.Builder(this)
            .setTitle("Export Resolution")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> { proj.resolution = "720P"; proj.fps = 30 }
                    1 -> { proj.resolution = "1080P"; proj.fps = 60 }
                    2 -> { proj.resolution = "2K"; proj.fps = 60 }
                }
                btnResChip.text = "${proj.resolution} ▾"
                storage.saveProject(proj)
            }
            .show()
    }

    private fun buildTextOverlayBitmap(): Bitmap? {
        val combinedText = listOfNotNull(
            stickerLabel.takeIf { it.isNotBlank() },
            overlayText.takeIf { it.isNotBlank() }
        ).joinToString("\n")
        if (combinedText.isBlank()) return null

        val bmp = Bitmap.createBitmap(900, 260, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 54f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 54f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val lines = combinedText.split("\n")
        val startY = 120f - ((lines.size - 1) * 32f)
        lines.forEachIndexed { idx, line ->
            val y = startY + (idx * 68f)
            canvas.drawText(line, 453f, y + 3f, shadowPaint)
            canvas.drawText(line, 450f, y, textPaint)
        }
        return bmp
    }

    private fun buildMedia3VideoEffects(): List<Effect> {
        val list = mutableListOf<Effect>()
        when (selectedEffect) {
            VideoEffectPreset.BW -> list.add(RgbFilter.createGrayscaleFilter())
            VideoEffectPreset.RETRO -> list.add(RgbFilter.createInvertedFilter())
            else -> Unit
        }
        buildTextOverlayBitmap()?.let { overlayBmp ->
            try {
                val overlay = BitmapOverlay.createStaticBitmapOverlay(overlayBmp)
                list.add(OverlayEffect(ImmutableList.of(overlay)))
            } catch (_: Exception) { }
        }
        return list
    }

    private fun startHardwareMp4Export() {
        val proj = project ?: return
        if (proj.clips.isEmpty()) {
            Toast.makeText(this, "Add a video clip first", Toast.LENGTH_SHORT).show()
            return
        }
        player?.pause()
        bgMusicPlayer?.pause()
        applyEffectToPreview(selectedEffect)

        val progressText = TextView(this).apply {
            text = "Exporting MP4... 0%"
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }
        val progressDialog = AlertDialog.Builder(this)
            .setTitle("CapMotion Export (${selectedRatio.label} • ${proj.resolution})")
            .setView(progressText)
            .setCancelable(false)
            .setNegativeButton("Cancel") { _, _ ->
                activeTransformer?.cancel()
            }
            .create()
        progressDialog.show()

        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val tempFile = File(cacheDir, "CapMotion_${proj.resolution}_$stamp.mp4")
        val videoEffects = buildMedia3VideoEffects()

        val editedItems = proj.clips.map { clip ->
            val mediaItem = MediaItem.Builder()
                .setUri(Uri.parse(clip.uriString))
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(clip.trimStartMs)
                        .setEndPositionMs(clip.trimEndMs)
                        .build()
                )
                .build()
            EditedMediaItem.Builder(mediaItem)
                .setRemoveAudio(isMuted)
                .setEffects(Effects(emptyList(), videoEffects))
                .build()
        }

        val sequences = mutableListOf(EditedMediaItemSequence(editedItems))
        musicUri?.let { audioUri ->
            val audioMediaItem = MediaItem.fromUri(audioUri)
            val audioEditedItem = EditedMediaItem.Builder(audioMediaItem).build()
            sequences.add(EditedMediaItemSequence(listOf(audioEditedItem)))
        }
        val composition = Composition.Builder(sequences).build()

        val progressHolder = ProgressHolder()
        val pollProgress = object : Runnable {
            override fun run() {
                val t = activeTransformer ?: return
                val state = t.getProgress(progressHolder)
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    progressText.text = "Exporting MP4... ${progressHolder.progress}%"
                }
                mainHandler.postDelayed(this, 250)
            }
        }

        val transformer = Transformer.Builder(this)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    mainHandler.removeCallbacks(pollProgress)
                    activeTransformer = null
                    saveMp4ToGallery(tempFile, "CapMotion_${proj.resolution}_$stamp.mp4")
                    progressDialog.dismiss()
                    Toast.makeText(
                        this@EditorActivity,
                        "Saved to Gallery: Movies/CapMotionStudio",
                        Toast.LENGTH_LONG
                    ).show()
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    mainHandler.removeCallbacks(pollProgress)
                    activeTransformer = null
                    progressDialog.dismiss()
                    Toast.makeText(
                        this@EditorActivity,
                        "Export failed: ${exportException.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            })
            .build()

        activeTransformer = transformer
        transformer.start(composition, tempFile.absolutePath)
        mainHandler.post(pollProgress)
    }

    private fun saveMp4ToGallery(sourceFile: File, displayName: String) {
        try {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/CapMotionStudio")
                }
            }
            val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return
            contentResolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out)
                }
            }
            sourceFile.delete()
        } catch (_: Exception) { }
    }

    private fun loadTimelineFilmstrip() {
        val proj = project ?: return
        filmstripContainer.removeAllViews()
        clipInfoLabel.text = "Clip ${if (proj.clips.isEmpty()) 0 else 1}/${proj.clips.size}"

        if (proj.clips.isEmpty()) {
            filmstripContainer.addView(TextView(this).apply {
                text = "Tap + to add video or photo"
                textSize = 12f
                setTextColor(Color.parseColor(AppTheme.TEXT_SECONDARY))
                setPadding(dp(12), 0, dp(12), 0)
            })
            return
        }

        uiScope.launch {
            val thumbs = withContext(Dispatchers.IO) {
                val list = mutableListOf<Bitmap>()
                proj.clips.forEach { clip ->
                    try {
                        val r = MediaMetadataRetriever()
                        r.setDataSource(this@EditorActivity, Uri.parse(clip.uriString))
                        val span = (clip.trimEndMs - clip.trimStartMs).coerceAtLeast(1000L)
                        val count = 6
                        for (i in 0 until count) {
                            val timeUs = (clip.trimStartMs + (span * i / count)) * 1000L
                            val bmp = r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                            if (bmp != null) {
                                list.add(Bitmap.createScaledBitmap(bmp, 120, 120, false))
                            }
                        }
                        r.release()
                    } catch (_: Exception) { }
                }
                list
            }

            filmstripContainer.removeAllViews()
            thumbs.forEach { bmp ->
                filmstripContainer.addView(ImageView(this@EditorActivity).apply {
                    setImageBitmap(bmp)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply { rightMargin = dp(2) }
                })
            }
        }
    }
}

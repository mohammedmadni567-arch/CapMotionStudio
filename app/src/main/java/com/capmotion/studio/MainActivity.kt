package com.capmotion.studio

import android.app.AlertDialog
import android.content.ContentValues
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.media.*
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.view.*
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.*

class MainActivity : AppCompatActivity() {

    private lateinit var rootContainer: FrameLayout

    // Editor state
    private var isPhotoMode = false
    private var selectedMediaUri: Uri? = null
    private var previewBitmap: Bitmap? = null
    private var isPlaying = false
    private var isMuted = false
    private var currentSec = 0f
    private var durationSec = 5f
    private var exportRes = "2K" // 720P, 1080P, 2K
    private var exportFps = 60

    // Alight Motion style Effect Parameters
    private var fxExposure = 0f      // -1..1
    private var fxContrast = 1f      // 0.5..2.0
    private var fxSaturation = 1f    // 0..2.0
    private var fxGlow = 0f          // 0..1
    private var fxShake = 0f         // 0..1
    private var fxMotionBlur = 0f    // 0..1
    private var fxTiles = 1f         // 1..3
    private var fxRgbSplit = 0f      // 0..1
    private var fxWave = 0f          // 0..1

    // Bezier Keyframe Graph control points
    private var curveX1 = 0.25f
    private var curveY1 = 0.85f
    private var curveX2 = 0.75f
    private var curveY2 = 0.15f

    // Editable Layers (Text / AI Thumbnail Layers)
    data class EditLayer(
        var name: String,
        var text: String,
        var xNorm: Float,
        var yNorm: Float,
        var sizeSp: Float,
        var colorHex: String,
        var visible: Boolean = true,
        var isAiDetected: Boolean = false
    )
    private val layers = mutableListOf<EditLayer>()
    private var activeLayerIdx = -1

    // Projects list
    data class ProjectItem(val title: String, val date: String, val size: String, val duration: String)
    private val projects = mutableListOf(
        ProjectItem("1204-01", "04/12/2026 18:40", "44MB", "00:37"),
        ProjectItem("1201-02", "01/12/2026 02:44", "18MB", "00:25"),
        ProjectItem("1128-01", "28/11/2026 21:15", "80MB", "05:30")
    )

    // Live Editor views
    private var stageView: EditorStageView? = null
    private var txtTimeLabel: TextView? = null
    private var btnPlayPause: TextView? = null
    private var btnResChip: TextView? = null
    private var timelineThumbStrip: LinearLayout? = null
    private var audioTrackLabel: TextView? = null
    private var textTrackLabel: TextView? = null

    private val handler = Handler(Looper.getMainLooper())
    private val playRunnable = object : Runnable {
        override fun run() {
            if (isPlaying) {
                currentSec += 0.033f
                if (currentSec > durationSec) currentSec = 0f
                txtTimeLabel?.text = "${formatTime(currentSec)} / ${formatTime(durationSec)}"
                stageView?.invalidate()
                handler.postDelayed(this, 33)
            }
        }
    }

    private val pickVideoLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            isPhotoMode = false
            selectedMediaUri = uri
            loadMediaPreview(uri, false)
            showEditorScreen()
        }
    }

    private val pickPhotoLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            isPhotoMode = true
            selectedMediaUri = uri
            loadMediaPreview(uri, true)
            showEditorScreen()
        }
    }

    private val pickAudioLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            audioTrackLabel?.text = "♪ Audio Added (${uri.lastPathSegment?.takeLast(14) ?: "Track"})"
            Toast.makeText(this, "Audio Track Added", Toast.LENGTH_SHORT).show()
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun roundedBg(colorHex: String, radiusDp: Int, strokeHex: String? = null, strokeDp: Int = 1): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(colorHex))
            cornerRadius = dp(radiusDp).toFloat()
            if (strokeHex != null) setStroke(dp(strokeDp), Color.parseColor(strokeHex))
        }
    }

    private fun gradientCard(startHex: String, endHex: String, radiusDp: Int): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor(startHex), Color.parseColor(endHex))
        ).apply {
            cornerRadius = dp(radiusDp).toFloat()
        }
    }

    private fun formatTime(sec: Float): String {
        val total = sec.toInt().coerceAtLeast(0)
        return String.format(Locale.US, "%02d:%02d", total / 60, total % 60)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rootContainer = FrameLayout(this)
        setContentView(rootContainer)
        showHomeScreen()
    }

    override fun onDestroy() {
        super.onDestroy()
        isPlaying = false
        handler.removeCallbacks(playRunnable)
    }

    // ==================== 1. EXACT CAPCUT LIGHT HOME SCREEN ====================

    private fun showHomeScreen() {
        isPlaying = false
        handler.removeCallbacks(playRunnable)
        window.statusBarColor = Color.WHITE
        rootContainer.removeAllViews()

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.WHITE)
        }
        val main = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(24))
        }
        scroll.addView(main)

        // Top Bar (Profile, Bell, Settings)
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(16))
        }
        topBar.addView(TextView(this).apply {
            text = "👤"
            textSize = 20f
            setTextColor(Color.parseColor("#111111"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { Toast.makeText(context, "CapMotion Studio Pro", Toast.LENGTH_SHORT).show() }
        })
        topBar.addView(TextView(this).apply {
            text = "🔔"
            textSize = 19f
            setPadding(dp(12), 0, dp(12), 0)
            setOnClickListener { Toast.makeText(context, "All GPU Shaders & 2K Engine Ready", Toast.LENGTH_SHORT).show() }
        })
        topBar.addView(TextView(this).apply {
            text = "⚙"
            textSize = 22f
            setTextColor(Color.parseColor("#111111"))
            setOnClickListener { showExportSettingsDialog() }
        })
        main.addView(topBar)

        // Hero Cards Row: "New video" + "Edit photo"
        val heroRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(20))
        }

        val newVideoCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = gradientCard("#B8EAFF", "#54C7FC", 16)
            layoutParams = LinearLayout.LayoutParams(0, dp(112), 1.45f).apply { rightMargin = dp(10) }
            setOnClickListener { pickVideoLauncher.launch("video/*") }
        }
        newVideoCard.addView(TextView(this).apply {
            text = "+"
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = roundedBg("#111317", 8)
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
        })
        newVideoCard.addView(TextView(this).apply {
            text = "New video"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#111317"))
            setPadding(0, dp(8), 0, 0)
        })

        val editPhotoCard = FrameLayout(this).apply {
            background = gradientCard("#C3EEFF", "#6BD3FD", 16)
            layoutParams = LinearLayout.LayoutParams(0, dp(112), 1f)
            setOnClickListener { pickPhotoLauncher.launch("image/*") }
        }
        editPhotoCard.addView(TextView(this).apply {
            text = "AI Layer 5.5"
            textSize = 9.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#1D2A38"))
            background = roundedBg("#EBF8FF", 10)
            setPadding(dp(8), dp(3), dp(8), dp(3))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply { setMargins(0, dp(8), dp(8), 0) }
        })
        val photoInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }
        photoInner.addView(TextView(this).apply {
            text = "🖼"
            textSize = 24f
            gravity = Gravity.CENTER
        })
        photoInner.addView(TextView(this).apply {
            text = "Edit photo"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#111317"))
            setPadding(0, dp(4), 0, 0)
        })
        editPhotoCard.addView(photoInner)

        heroRow.addView(newVideoCard)
        heroRow.addView(editPhotoCard)
        main.addView(heroRow)

        // 8 Tools Grid
        val toolsRow1 = listOf(
            Pair("🎬", "AutoCut"),
            Pair("✨", "Retouch"),
            Pair("🪄", "AI generator"),
            Pair("💬", "Auto captions")
        )
        val toolsRow2 = listOf(
            Pair("🎨", "Photo editor"),
            Pair("📈", "AM Graphs"),
            Pair("✂", "Remove\nbackground"),
            Pair("⊞", "All tools")
        )
        main.addView(buildToolRow(toolsRow1))
        main.addView(buildToolRow(toolsRow2))

        // Projects Header
        val projHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(18), 0, dp(12))
        }
        projHeader.addView(TextView(this).apply {
            text = "Projects"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#111111"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        projHeader.addView(TextView(this).apply {
            text = "≡"
            textSize = 20f
            setTextColor(Color.parseColor("#333333"))
        })
        main.addView(projHeader)

        // Projects List
        projects.forEach { p ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(8))
                setOnClickListener {
                    isPhotoMode = false
                    showEditorScreen()
                }
            }
            row.addView(TextView(this).apply {
                text = "▶"
                textSize = 18f
                setTextColor(Color.parseColor("#4FC3F7"))
                gravity = Gravity.CENTER
                background = roundedBg("#151921", 10)
                layoutParams = LinearLayout.LayoutParams(dp(58), dp(58)).apply { rightMargin = dp(12) }
            })
            val info = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            info.addView(TextView(this).apply {
                text = p.title
                textSize = 14.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor("#111111"))
            })
            info.addView(TextView(this).apply {
                text = p.date
                textSize = 12f
                setTextColor(Color.parseColor("#888888"))
                setPadding(0, dp(2), 0, dp(2))
            })
            info.addView(TextView(this).apply {
                text = "✂ ${p.size}  |  ${p.duration}"
                textSize = 11.5f
                setTextColor(Color.parseColor("#888888"))
            })
            row.addView(info)
            row.addView(TextView(this).apply {
                text = "⋮"
                textSize = 20f
                setTextColor(Color.parseColor("#888888"))
                setPadding(dp(8), 0, dp(4), 0)
            })
            main.addView(row)
        }

        rootContainer.addView(scroll)
    }

    private fun buildToolRow(items: List<Pair<String, String>>): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, dp(10))
            items.forEach { (icon, title) ->
                val col = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    setOnClickListener {
                        when {
                            title.contains("Photo") || title.contains("AI") || title.contains("Remove") -> {
                                pickPhotoLauncher.launch("image/*")
                            }
                            else -> pickVideoLauncher.launch("video/*")
                        }
                    }
                }
                col.addView(TextView(context).apply {
                    text = icon
                    textSize = 22f
                    gravity = Gravity.CENTER
                    setTextColor(Color.parseColor("#1A1D24"))
                })
                col.addView(TextView(context).apply {
                    text = title
                    textSize = 11f
                    gravity = Gravity.CENTER
                    setTextColor(Color.parseColor("#222222"))
                    setPadding(0, dp(5), 0, 0)
                })
                addView(col)
            }
        }
    }

    // ==================== 2. EXACT CAPCUT DARK EDITOR + ALIGHT MOTION + AI ====================

    private fun showEditorScreen() {
        window.statusBarColor = Color.parseColor("#0B0C0E")
        rootContainer.removeAllViews()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B0C0E"))
        }

        // Top Bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(8))
        }
        topBar.addView(TextView(this).apply {
            text = "✕"
            textSize = 20f
            setTextColor(Color.WHITE)
            setPadding(dp(4), dp(4), dp(14), dp(4))
            setOnClickListener { showHomeScreen() }
        })
        topBar.addView(TextView(this).apply {
            text = "🪄 AI Scan"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#00E5FF"))
            background = roundedBg("#18222E", 14, "#00B0FF", 1)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            setOnClickListener { runAiThumbnailLayerScan() }
        })
        topBar.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(1), 1f)
        })
        btnResChip = TextView(this).apply {
            text = "$exportRes ▾"
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            background = roundedBg("#1E2026", 8)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                rightMargin = dp(8)
            }
            setOnClickListener { showExportSettingsDialog() }
        }
        topBar.addView(btnResChip)

        topBar.addView(TextView(this).apply {
            text = "Export"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#06131A"))
            background = roundedBg("#00D8E8", 8)
            setPadding(dp(14), dp(7), dp(14), dp(7))
            setOnClickListener { startFastExport() }
        })
        root.addView(topBar)

        // Preview Stage
        val stageWrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.35f)
            setBackgroundColor(Color.parseColor("#08090B"))
            setPadding(dp(12), dp(4), dp(12), dp(4))
        }
        stageView = EditorStageView(this).apply {
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }
        stageWrap.addView(stageView)
        root.addView(stageWrap)

        // Playback Controls Row
        val ctrlRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(6))
        }
        ctrlRow.addView(TextView(this).apply {
            text = "⛶"
            textSize = 18f
            setTextColor(Color.parseColor("#CCCCCC"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { Toast.makeText(context, "Preview Fit", Toast.LENGTH_SHORT).show() }
        })
        btnPlayPause = TextView(this).apply {
            text = "▶"
            textSize = 22f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { togglePlay() }
        }
        ctrlRow.addView(btnPlayPause)
        val rightCtrl = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        rightCtrl.addView(TextView(this).apply {
            text = "↶"
            textSize = 20f
            setTextColor(Color.parseColor("#CCCCCC"))
            setPadding(dp(8), 0, dp(10), 0)
            setOnClickListener { resetEffects() }
        })
        rightCtrl.addView(TextView(this).apply {
            text = "↷"
            textSize = 20f
            setTextColor(Color.parseColor("#CCCCCC"))
            setOnClickListener { stageView?.invalidate() }
        })
        ctrlRow.addView(rightCtrl)
        root.addView(ctrlRow)

        // Timeline Panel
        val timelinePanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            setBackgroundColor(Color.parseColor("#111216"))
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }

        val rulerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(8))
        }
        txtTimeLabel = TextView(this).apply {
            text = "${formatTime(currentSec)} / ${formatTime(durationSec)}"
            textSize = 11f
            setTextColor(Color.parseColor("#AAAAAA"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        rulerRow.addView(txtTimeLabel)
        rulerRow.addView(TextView(this).apply {
            text = "00:00    00:01    00:02    00:03    00:04"
            textSize = 10f
            setTextColor(Color.parseColor("#666A73"))
        })
        timelinePanel.addView(rulerRow)

        // Video Track Row
        val videoTrackRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(8))
        }
        val muteBtn = TextView(this).apply {
            text = if (isMuted) "🔇\nMuted" else "🔊\nMute clip"
            textSize = 9.5f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#BBBBBB"))
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(46))
            setOnClickListener {
                isMuted = !isMuted
                (it as TextView).text = if (isMuted) "🔇\nMuted" else "🔊\nMute clip"
            }
        }
        val coverBtn = TextView(this).apply {
            text = "✎\nCover"
            textSize = 9.5f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = roundedBg("#2A2D35", 8)
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46)).apply {
                leftMargin = dp(4); rightMargin = dp(8)
            }
            setOnClickListener { runAiThumbnailLayerScan() }
        }
        timelineThumbStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = roundedBg("#20242C", 6, "#00D8E8", 1)
            layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        timelineThumbStrip?.addView(TextView(this).apply {
            text = if (isPhotoMode) "🖼 Thumbnail Layer Clip" else "🎬 Main Video Clip"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL
        })
        val addMediaBtn = TextView(this).apply {
            text = "+"
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
            background = roundedBg("#FFFFFF", 8)
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply { leftMargin = dp(8) }
            setOnClickListener { pickVideoLauncher.launch("video/*") }
        }
        videoTrackRow.addView(muteBtn)
        videoTrackRow.addView(coverBtn)
        videoTrackRow.addView(timelineThumbStrip)
        videoTrackRow.addView(addMediaBtn)
        timelinePanel.addView(videoTrackRow)

        // + Add audio track
        audioTrackLabel = TextView(this).apply {
            text = "+ Add audio"
            textSize = 11.5f
            setTextColor(Color.parseColor("#B0B5BF"))
            background = roundedBg("#1A1C22", 6)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(6)
            }
            setOnClickListener { pickAudioLauncher.launch("audio/*") }
        }
        timelinePanel.addView(audioTrackLabel)

        // + Add text / AI layer track
        textTrackLabel = TextView(this).apply {
            text = "+ Add text / AI Layer"
            textSize = 11.5f
            setTextColor(Color.parseColor("#B0B5BF"))
            background = roundedBg("#1A1C22", 6)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            setOnClickListener { showAddOrEditLayerDialog() }
        }
        timelinePanel.addView(textTrackLabel)
        root.addView(timelinePanel)

        // Bottom CapCut Toolbar
        val toolbarScroll = HorizontalScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B0C0E"))
            isHorizontalScrollBarEnabled = false
        }
        val toolBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(8), dp(8), dp(10))
        }
        val bottomTools = listOf(
            Pair("✂", "Edit") to { showAlightMotionEffectsSheet() },
            Pair("♪", "Audio") to { pickAudioLauncher.launch("audio/*") },
            Pair("T", "Text") to { showAddOrEditLayerDialog() },
            Pair("☆", "Effects") to { showAlightMotionEffectsSheet() },
            Pair("⧉", "Overlay") to { showLayersManagerDialog() },
            Pair("CC", "AI Scan") to { runAiThumbnailLayerScan() },
            Pair("◐", "Filters") to { showAlightMotionEffectsSheet() }
        )
        bottomTools.forEach { (pair, action) ->
            val btn = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(14), dp(4), dp(14), dp(4))
                setOnClickListener { action() }
            }
            btn.addView(TextView(this).apply {
                text = pair.first
                textSize = 17f
                setTextColor(if (pair.second == "Effects" || pair.second == "AI Scan") Color.parseColor("#00E5FF") else Color.WHITE)
                gravity = Gravity.CENTER
            })
            btn.addView(TextView(this).apply {
                text = pair.second
                textSize = 10.5f
                setTextColor(Color.parseColor("#CCCCCC"))
                setPadding(0, dp(3), 0, 0)
            })
            toolBar.addView(btn)
        }
        toolbarScroll.addView(toolBar)
        root.addView(toolbarScroll)

        rootContainer.addView(root)
    }

    // ==================== 3. ALIGHT MOTION EFFECTS + BEZIER GRAPH ====================

    private fun showAlightMotionEffectsSheet() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg("#14171F", 18, "#293245", 1)
            setPadding(dp(16), dp(16), dp(16), dp(14))
        }
        box.addView(TextView(this).apply {
            text = "☆ ALIGHT MOTION FX & KEYFRAME GRAPH"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#00E5FF"))
            setPadding(0, 0, 0, dp(10))
        })

        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(380))
            addView(body)
        }
        box.addView(scroll)

        addFxSlider(body, "Exposure / Brightness", -1f, 1f, fxExposure) { fxExposure = it; stageView?.invalidate() }
        addFxSlider(body, "Contrast", 0.5f, 2f, fxContrast) { fxContrast = it; stageView?.invalidate() }
        addFxSlider(body, "Saturation (Color Clarity)", 0f, 2f, fxSaturation) { fxSaturation = it; stageView?.invalidate() }
        addFxSlider(body, "Glow / Bloom", 0f, 1f, fxGlow) { fxGlow = it; stageView?.invalidate() }
        addFxSlider(body, "Oscillate / Shake", 0f, 1f, fxShake) { fxShake = it; stageView?.invalidate() }
        addFxSlider(body, "Motion Blur", 0f, 1f, fxMotionBlur) { fxMotionBlur = it; stageView?.invalidate() }
        addFxSlider(body, "RGB Split (Chromatic)", 0f, 1f, fxRgbSplit) { fxRgbSplit = it; stageView?.invalidate() }
        addFxSlider(body, "Tiles / Zoom Mirror", 1f, 3f, fxTiles) { fxTiles = it; stageView?.invalidate() }
        addFxSlider(body, "Wave Warp", 0f, 1f, fxWave) { fxWave = it; stageView?.invalidate() }

        body.addView(TextView(this).apply {
            text = "KEYFRAME EASING GRAPH (Drag dots)"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#80DEEA"))
            setPadding(0, dp(10), 0, dp(6))
        })
        body.addView(BezierGraphView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(130))
        })

        val dialog = AlertDialog.Builder(this).setView(box).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.show()
    }

    private fun addFxSlider(parent: LinearLayout, name: String, minV: Float, maxV: Float, curV: Float, onChg: (Float) -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg("#1B202C", 10)
            setPadding(dp(10), dp(8), dp(10), dp(6))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            }
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(TextView(this).apply {
            text = name
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val valTxt = TextView(this).apply {
            text = String.format(Locale.US, "%.2f", curV)
            textSize = 11f
            setTextColor(Color.parseColor("#00E5FF"))
        }
        top.addView(valTxt)
        row.addView(top)

        row.addView(SeekBar(this).apply {
            max = 100
            progress = (((curV - minV) / (maxV - minV)) * 100f).roundToInt().coerceIn(0, 100)
            progressTintList = ColorStateList.valueOf(Color.parseColor("#00D8E8"))
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = minV + (p / 100f) * (maxV - minV)
                    valTxt.text = String.format(Locale.US, "%.2f", v)
                    onChg(v)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })
        parent.addView(row)
    }

    // ==================== 4. AI THUMBNAIL LAYER STUDIO ====================

    private fun runAiThumbnailLayerScan() {
        if (previewBitmap == null) {
            Toast.makeText(this, "Pehle thumbnail ya video select karein", Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(this, "AI Scanning Thumbnail Layers...", Toast.LENGTH_SHORT).show()
        handler.postDelayed({
            if (layers.none { it.isAiDetected }) {
                layers.add(EditLayer("AI Title Text", "EDIT THIS TITLE", 0.5f, 0.22f, 30f, "#FFD54F", true, true))
                layers.add(EditLayer("AI Subtitle", "Tap Overlay to Edit / Replace", 0.5f, 0.80f, 18f, "#FFFFFF", true, true))
                activeLayerIdx = layers.lastIndex - 1
            }
            textTrackLabel?.text = "T ${layers.size} Editable AI Layers Ready (Tap to edit)"
            stageView?.invalidate()
            showLayersManagerDialog()
        }, 550)
    }

    private fun showLayersManagerDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg("#14171F", 18, "#293245", 1)
            setPadding(dp(16), dp(16), dp(16), dp(14))
        }
        box.addView(TextView(this).apply {
            text = "⧉ AI & TEXT LAYERS (Drag on Preview)"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#00E5FF"))
            setPadding(0, 0, 0, dp(10))
        })

        val dialog = AlertDialog.Builder(this).setView(box).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        if (layers.isEmpty()) {
            box.addView(TextView(this).apply {
                text = "Abhi koi layer nahi hai. 'AI Scan' ya '+ Add Layer' dabayein."
                setTextColor(Color.parseColor("#AAAAAA"))
                setPadding(0, dp(8), 0, dp(12))
            })
        } else {
            layers.forEachIndexed { idx, layer ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = roundedBg("#1E2430", 10)
                    setPadding(dp(10), dp(10), dp(10), dp(10))
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = dp(8)
                    }
                }
                row.addView(TextView(this).apply {
                    text = "${layer.name}: ${layer.text}"
                    textSize = 12f
                    setTextColor(Color.WHITE)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                row.addView(TextView(this).apply {
                    text = "Edit"
                    textSize = 11.5f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.parseColor("#00E5FF"))
                    setPadding(dp(8), dp(4), dp(8), dp(4))
                    setOnClickListener {
                        activeLayerIdx = idx
                        dialog.dismiss()
                        showAddOrEditLayerDialog(idx)
                    }
                })
                row.addView(TextView(this).apply {
                    text = "🗑"
                    textSize = 14f
                    setPadding(dp(6), dp(4), dp(4), dp(4))
                    setOnClickListener {
                        layers.removeAt(idx)
                        stageView?.invalidate()
                        dialog.dismiss()
                        showLayersManagerDialog()
                    }
                })
                box.addView(row)
            }
        }

        val addBtn = Button(this).apply {
            text = "+ ADD NEW TEXT LAYER"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.BLACK)
            background = roundedBg("#00D8E8", 10)
            setOnClickListener {
                dialog.dismiss()
                showAddOrEditLayerDialog(-1)
            }
        }
        box.addView(addBtn)
        dialog.show()
    }

    private fun showAddOrEditLayerDialog(editIndex: Int = -1) {
        val existing = if (editIndex in layers.indices) layers[editIndex] else null
        val input = EditText(this).apply {
            hint = "Text likhein..."
            setText(existing?.text ?: "")
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
        }
        val colors = arrayOf("#FFFFFF", "#FFD54F", "#00E5FF", "#FF5252", "#69F0AE")
        var pickedColor = existing?.colorHex ?: "#FFFFFF"

        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg("#161A22", 16)
            setPadding(dp(16), dp(16), dp(16), dp(12))
            addView(input)
        }
        val colorRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(10))
        }
        colors.forEach { hex ->
            colorRow.addView(View(this).apply {
                background = roundedBg(hex, 14, "#FFFFFF", 1)
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply { rightMargin = dp(10) }
                setOnClickListener {
                    pickedColor = hex
                    Toast.makeText(context, "Color Selected", Toast.LENGTH_SHORT).show()
                }
            })
        }
        wrap.addView(colorRow)

        AlertDialog.Builder(this)
            .setView(wrap)
            .setPositiveButton("Save") { _, _ ->
                val txt = input.text.toString().ifBlank { "New Text" }
                if (existing != null) {
                    existing.text = txt
                    existing.colorHex = pickedColor
                } else {
                    layers.add(EditLayer("Text ${layers.size + 1}", txt, 0.5f, 0.5f, 26f, pickedColor))
                    activeLayerIdx = layers.lastIndex
                }
                textTrackLabel?.text = "T ${layers.size} Text / AI Layers"
                stageView?.invalidate()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ==================== 5. FAST 1080P / 2K EXPORT ====================

    private fun showExportSettingsDialog() {
        val opts = arrayOf("720P • 30 FPS (Fast)", "1080P • 60 FPS (High)", "2K QHD • 60 FPS (Ultra Fast GPU)")
        AlertDialog.Builder(this)
            .setTitle("Export Quality")
            .setItems(opts) { _, which ->
                when (which) {
                    0 -> { exportRes = "720P"; exportFps = 30 }
                    1 -> { exportRes = "1080P"; exportFps = 60 }
                    2 -> { exportRes = "2K"; exportFps = 60 }
                }
                btnResChip?.text = "$exportRes ▾"
                Toast.makeText(this, "Export set to $exportRes @ ${exportFps}fps", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun startFastExport() {
        val bmp = stageView?.renderFinalBitmap(exportRes)
        if (bmp == null) {
            Toast.makeText(this, "Export ke liye media load karein", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "CapMotion_${exportRes}_$stamp.png"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/CapMotionStudio")
                }
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                contentResolver.openOutputStream(uri)?.use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                Toast.makeText(this, "Exported ($exportRes): Pictures/CapMotionStudio/$fileName", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Export Error: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadMediaPreview(uri: Uri, photo: Boolean) {
        try {
            if (photo) {
                contentResolver.openInputStream(uri)?.use { stream ->
                    previewBitmap = BitmapFactory.decodeStream(stream)
                }
                durationSec = 5f
            } else {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(this, uri)
                previewBitmap = retriever.getFrameAtTime(0)
                val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 5000L
                durationSec = (durMs / 1000f).coerceAtLeast(1f)
                retriever.release()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Media load issue: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun togglePlay() {
        isPlaying = !isPlaying
        btnPlayPause?.text = if (isPlaying) "⏸" else "▶"
        if (isPlaying) handler.post(playRunnable)
    }

    private fun resetEffects() {
        fxExposure = 0f; fxContrast = 1f; fxSaturation = 1f
        fxGlow = 0f; fxShake = 0f; fxMotionBlur = 0f
        fxTiles = 1f; fxRgbSplit = 0f; fxWave = 0f
        stageView?.invalidate()
        Toast.makeText(this, "Effects Reset", Toast.LENGTH_SHORT).show()
    }

    // ==================== CUSTOM STAGE & GRAPH VIEWS ====================

    inner class EditorStageView(context: Context) : View(context) {
        private val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
            style = Paint.Style.STROKE
            strokeWidth = 6f
            color = Color.BLACK
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (layers.isEmpty()) return super.onTouchEvent(event)
            val nx = (event.x / width.coerceAtLeast(1)).coerceIn(0.05f, 0.95f)
            val ny = (event.y / height.coerceAtLeast(1)).coerceIn(0.05f, 0.95f)
            if (event.action == MotionEvent.ACTION_DOWN) {
                var best = -1
                var bestDist = 0.25f
                layers.forEachIndexed { idx, l ->
                    val d = hypot(l.xNorm - nx, l.yNorm - ny)
                    if (d < bestDist) { bestDist = d; best = idx }
                }
                if (best != -1) activeLayerIdx = best
                return true
            } else if (event.action == MotionEvent.ACTION_MOVE && activeLayerIdx in layers.indices) {
                layers[activeLayerIdx].xNorm = nx
                layers[activeLayerIdx].yNorm = ny
                invalidate()
                return true
            }
            return super.onTouchEvent(event)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            drawScene(canvas, width, height)
        }

        fun renderFinalBitmap(res: String): Bitmap {
            val w = when (res) { "2K" -> 2560; "1080P" -> 1920; else -> 1280 }
            val h = when (res) { "2K" -> 1440; "1080P" -> 1080; else -> 720 }
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            drawScene(c, w, h)
            return out
        }

        private fun drawScene(canvas: Canvas, w: Int, h: Int) {
            canvas.drawColor(Color.parseColor("#0D0F14"))
            val bmp = previewBitmap ?: return

            // ColorMatrix for Exposure, Contrast, Saturation
            val cm = ColorMatrix()
            val satMatrix = ColorMatrix().apply { setSaturation(fxSaturation) }
            val b = fxExposure * 90f
            val c = fxContrast
            val t = (-0.5f * c + 0.5f) * 255f + b
            val ecMatrix = ColorMatrix(floatArrayOf(
                c, 0f, 0f, 0f, t,
                0f, c, 0f, 0f, t,
                0f, 0f, c, 0f, t,
                0f, 0f, 0f, 1f, 0f
            ))
            cm.postConcat(satMatrix)
            cm.postConcat(ecMatrix)
            imgPaint.colorFilter = ColorMatrixColorFilter(cm)

            // Shake + Wave + Tiles transform
            val shakeX = if (fxShake > 0f) sin(currentSec * 38f) * fxShake * 24f else 0f
            val shakeY = if (fxShake > 0f) cos(currentSec * 31f) * fxShake * 18f else 0f
            val scale = minOf(w.toFloat() / bmp.width, h.toFloat() / bmp.height) * fxTiles
            val dw = bmp.width * scale
            val dh = bmp.height * scale
            val left = (w - dw) / 2f + shakeX
            val top = (h - dh) / 2f + shakeY
            val dst = RectF(left, top, left + dw, top + dh)

            // RGB Split pass
            if (fxRgbSplit > 0.02f) {
                val shift = fxRgbSplit * 22f
                imgPaint.alpha = 140
                canvas.drawBitmap(bmp, null, RectF(left - shift, top, left + dw - shift, top + dh), imgPaint)
                canvas.drawBitmap(bmp, null, RectF(left + shift, top, left + dw + shift, top + dh), imgPaint)
                imgPaint.alpha = 255
            }

            // Motion Blur trail pass
            if (fxMotionBlur > 0.05f) {
                imgPaint.alpha = 80
                val mb = fxMotionBlur * 18f
                canvas.drawBitmap(bmp, null, RectF(left - mb, top, left + dw - mb, top + dh), imgPaint)
                imgPaint.alpha = 255
            }

            canvas.drawBitmap(bmp, null, dst, imgPaint)

            // Glow overlay
            if (fxGlow > 0.02f) {
                val gp = Paint().apply {
                    color = Color.argb((fxGlow * 95).toInt(), 180, 240, 255)
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                }
                canvas.drawRect(dst, gp)
            }

            // Draw Editable Text / AI Layers
            val textScale = w / 400f
            layers.forEach { layer ->
                if (!layer.visible) return@forEach
                val px = layer.xNorm * w
                val py = layer.yNorm * h
                val sz = layer.sizeSp * textScale
                strokePaint.textSize = sz
                txtPaint.textSize = sz
                txtPaint.color = Color.parseColor(layer.colorHex)
                canvas.drawText(layer.text, px, py, strokePaint)
                canvas.drawText(layer.text, px, py, txtPaint)
            }
        }
    }

    inner class BezierGraphView(context: Context) : View(context) {
        private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2A3242")
            strokeWidth = 2f
        }
        private val curvePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#00E5FF")
            strokeWidth = 6f
            style = Paint.Style.STROKE
        }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        private var dragging = 0

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val nx = (event.x / width.coerceAtLeast(1)).coerceIn(0.05f, 0.95f)
            val ny = (1f - event.y / height.coerceAtLeast(1)).coerceIn(0.05f, 0.95f)
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    parent.requestDisallowInterceptTouchEvent(true)
                    val d1 = hypot(nx - curveX1, ny - curveY1)
                    val d2 = hypot(nx - curveX2, ny - curveY2)
                    dragging = if (d1 < d2) 1 else 2
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (dragging == 1) { curveX1 = nx; curveY1 = ny }
                    else if (dragging == 2) { curveX2 = nx; curveY2 = ny }
                    invalidate()
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.drawColor(Color.parseColor("#0E1117"))
            val w = width.toFloat()
            val h = height.toFloat()
            for (i in 1..3) {
                canvas.drawLine(w * i / 4f, 0f, w * i / 4f, h, gridPaint)
                canvas.drawLine(0f, h * i / 4f, w, h * i / 4f, gridPaint)
            }
            val path = Path().apply {
                moveTo(0f, h)
                cubicTo(curveX1 * w, (1f - curveY1) * h, curveX2 * w, (1f - curveY2) * h, w, 0f)
            }
            canvas.drawPath(path, curvePaint)
            canvas.drawCircle(curveX1 * w, (1f - curveY1) * h, 14f, dotPaint)
            canvas.drawCircle(curveX2 * w, (1f - curveY2) * h, 14f, dotPaint)
        }
    }
}

package com.capmotion.studio

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.*

class MainActivity : AppCompatActivity() {

    private lateinit var storage: ProjectStorage
    private lateinit var rootLayout: LinearLayout
    private lateinit var contentContainer: FrameLayout
    private lateinit var bottomNavBar: LinearLayout

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var currentTab = 0 // 0=Home, 1=Templates, 2=Inbox, 3=Me

    private val pickMediaLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            createProjectFromUris(uris)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        storage = ProjectStorage(this)
        window.statusBarColor = Color.parseColor(AppTheme.BG_MAIN)
        window.navigationBarColor = Color.parseColor(AppTheme.BG_TOOLBAR)

        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(AppTheme.BG_MAIN))
        }

        contentContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }

        bottomNavBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor(AppTheme.BG_TOOLBAR))
            setPadding(0, dp(8), 0, dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val divider = View(this).apply {
            setBackgroundColor(Color.parseColor(AppTheme.BORDER))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        }

        rootLayout.addView(contentContainer)
        rootLayout.addView(divider)
        rootLayout.addView(bottomNavBar)
        setContentView(rootLayout)

        renderBottomNav()
        renderCurrentTab()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiScope.cancel()
    }

    private fun dp(v: Int): Int = AppTheme.dp(this, v)

    private fun iconView(type: IconType, sizeDp: Int, tintHex: String = AppTheme.TEXT_PRIMARY): ImageView {
        return ImageView(this).apply {
            setImageDrawable(VectorIconDrawable(type, tintHex))
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        }
    }

    // ==================== BOTTOM NAVIGATION ====================

    private fun renderBottomNav() {
        bottomNavBar.removeAllViews()
        val tabs = listOf(
            Pair("Home", IconType.HOME),
            Pair("Templates", IconType.TEMPLATES),
            Pair("Inbox", IconType.INBOX),
            Pair("Me", IconType.PROFILE)
        )
        tabs.forEachIndexed { index, (label, icon) ->
            val selected = index == currentTab
            val tint = if (selected) AppTheme.ACCENT else AppTheme.TEXT_SECONDARY
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setPadding(0, dp(2), 0, dp(2))
                setOnClickListener {
                    if (currentTab != index) {
                        currentTab = index
                        renderBottomNav()
                        renderCurrentTab()
                    }
                }
            }
            item.addView(iconView(icon, 22, tint))
            item.addView(TextView(this).apply {
                text = label
                textSize = 11f
                setTextColor(Color.parseColor(tint))
                typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setPadding(0, dp(4), 0, 0)
            })
            bottomNavBar.addView(item)
        }
    }

    private fun renderCurrentTab() {
        contentContainer.removeAllViews()
        when (currentTab) {
            0 -> contentContainer.addView(buildHomeTab())
            1 -> contentContainer.addView(buildPlaceholderTab("Templates", "Project templates will be connected in upcoming stages."))
            2 -> contentContainer.addView(buildPlaceholderTab("Inbox", "Export status and system notifications appear here."))
            3 -> contentContainer.addView(buildMeTab())
        }
    }

    // ==================== 1. HOME TAB ====================

    private fun buildHomeTab(): View {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor(AppTheme.BG_MAIN))
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(24))
        }
        scroll.addView(body)

        // Top Bar: Profile + Brand + Bell + Settings
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(16))
        }
        val profileBtn = FrameLayout(this).apply {
            background = AppTheme.roundedBg(this@MainActivity, AppTheme.BG_CARD, 18, AppTheme.BORDER, 1)
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
            setOnClickListener {
                currentTab = 3
                renderBottomNav()
                renderCurrentTab()
            }
        }
        profileBtn.addView(iconView(IconType.PROFILE, 20, AppTheme.TEXT_PRIMARY).apply {
            layoutParams = FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
        })
        topBar.addView(profileBtn)

        topBar.addView(TextView(this).apply {
            text = "CapMotion Studio"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor(AppTheme.TEXT_PRIMARY))
            setPadding(dp(12), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })

        val bellBtn = iconView(IconType.BELL, 22, AppTheme.TEXT_PRIMARY).apply {
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { rightMargin = dp(6) }
            setPadding(dp(7), dp(7), dp(7), dp(7))
            setOnClickListener {
                currentTab = 2
                renderBottomNav()
                renderCurrentTab()
            }
        }
        val settingsBtn = iconView(IconType.SETTINGS, 22, AppTheme.TEXT_PRIMARY).apply {
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
            setPadding(dp(7), dp(7), dp(7), dp(7))
            setOnClickListener { showSettingsSummaryDialog() }
        }
        topBar.addView(bellBtn)
        topBar.addView(settingsBtn)
        body.addView(topBar)

        // Prominent New Project Card
        val newProjCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = AppTheme.gradientBg(this@MainActivity, AppTheme.ACCENT, AppTheme.ACCENT_SECONDARY, 12)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(108)
            ).apply { bottomMargin = dp(16) }
            setOnClickListener {
                pickMediaLauncher.launch(arrayOf("video/*", "image/*"))
            }
        }
        val plusBadge = FrameLayout(this).apply {
            background = AppTheme.roundedBg(this@MainActivity, AppTheme.BG_MAIN, 10)
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
        }
        plusBadge.addView(iconView(IconType.PLUS, 18, AppTheme.ACCENT).apply {
            layoutParams = FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER)
        })
        newProjCard.addView(plusBadge)
        newProjCard.addView(TextView(this).apply {
            text = "New Project"
            textSize = 15.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor(AppTheme.BG_MAIN))
            setPadding(0, dp(8), 0, 0)
        })
        body.addView(newProjCard)

        // Quick Actions Row (Empty Project / Recover Trash)
        val quickRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(20))
        }
        quickRow.addView(buildQuickCard("Blank Project", IconType.VIDEO, AppTheme.ACCENT) {
            val p = storage.createProject()
            renderCurrentTab()
            openProjectWorkspace(p)
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(10)
        })
        quickRow.addView(buildQuickCard("Trash / Recover", IconType.RESTORE, AppTheme.ACCENT_SECONDARY) {
            showTrashRecoveryDialog()
        })
        body.addView(quickRow)

        // Projects Section Header
        val activeProjects = storage.getActiveProjects()
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        headerRow.addView(TextView(this).apply {
            text = "Projects (${activeProjects.size})"
            textSize = 16.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor(AppTheme.TEXT_PRIMARY))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        headerRow.addView(TextView(this).apply {
            text = "Part 1 • Autosave On"
            textSize = 11.5f
            setTextColor(Color.parseColor(AppTheme.ACCENT))
        })
        body.addView(headerRow)

        // Projects List or Empty State
        if (activeProjects.isEmpty()) {
            val emptyCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = AppTheme.roundedBg(this@MainActivity, AppTheme.BG_SECONDARY, 12, AppTheme.BORDER, 1)
                setPadding(dp(20), dp(32), dp(20), dp(32))
            }
            emptyCard.addView(iconView(IconType.FOLDER, 34, AppTheme.TEXT_SECONDARY))
            emptyCard.addView(TextView(this).apply {
                text = "No projects yet"
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor(AppTheme.TEXT_PRIMARY))
                setPadding(0, dp(10), 0, dp(4))
            })
            emptyCard.addView(TextView(this).apply {
                text = "Tap New Project above to import videos or photos and start editing."
                textSize = 12.5f
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor(AppTheme.TEXT_SECONDARY))
            })
            body.addView(emptyCard)
        } else {
            activeProjects.forEach { project ->
                body.addView(buildProjectRow(project))
            }
        }

        return scroll
    }

    private fun buildQuickCard(title: String, icon: IconType, tint: String, onClick: () -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = AppTheme.roundedBg(this@MainActivity, AppTheme.BG_CARD, 10, AppTheme.BORDER, 1)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onClick() }
            addView(iconView(icon, 20, tint))
            addView(TextView(context).apply {
                text = title
                textSize = 12.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor(AppTheme.TEXT_PRIMARY))
                setPadding(dp(10), 0, 0, 0)
            })
        }
    }

    private fun buildProjectRow(project: VideoProject): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = AppTheme.roundedBg(this@MainActivity, AppTheme.BG_SECONDARY, 10, AppTheme.BORDER, 1)
            setPadding(dp(10), dp(10), dp(8), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
            setOnClickListener { openProjectWorkspace(project) }
        }

        val thumbView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = AppTheme.roundedBg(this@MainActivity, AppTheme.BG_CARD, 8)
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(dp(64), dp(64)).apply { rightMargin = dp(12) }
            setImageDrawable(VectorIconDrawable(IconType.VIDEO, AppTheme.TEXT_SECONDARY))
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        if (project.thumbnailUri.isNotBlank()) {
            loadThumbnailAsync(project.thumbnailUri, thumbView)
        }
        card.addView(thumbView)

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        info.addView(TextView(this).apply {
            text = project.name
            textSize = 14.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor(AppTheme.TEXT_PRIMARY))
        })
        info.addView(TextView(this).apply {
            text = ProjectStorage.formatDate(project.updatedAt)
            textSize = 11.5f
            setTextColor(Color.parseColor(AppTheme.TEXT_SECONDARY))
            setPadding(0, dp(3), 0, dp(3))
        })
        info.addView(TextView(this).apply {
            text = "${project.clips.size} clips  •  ${ProjectStorage.formatDuration(project.durationMs)}  •  ${project.resolution}"
            textSize = 11.5f
            setTextColor(Color.parseColor(AppTheme.TEXT_SECONDARY))
        })
        card.addView(info)

        val moreBtn = iconView(IconType.MORE_VERT, 22, AppTheme.TEXT_SECONDARY).apply {
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
            setPadding(dp(7), dp(7), dp(7), dp(7))
            setOnClickListener { showProjectMenuDialog(project) }
        }
        card.addView(moreBtn)

        return card
    }

    // ==================== PROJECT ACTIONS (CREATE / RENAME / DUPLICATE / TRASH / RECOVER) ====================

    private fun createProjectFromUris(uris: List<Uri>) {
        uiScope.launch {
            val clips = withContext(Dispatchers.IO) {
                uris.map { uri ->
                    try {
                        contentResolver.takePersistableUriPermission(
                            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    } catch (_: Exception) { }
                    val mime = contentResolver.getType(uri) ?: ""
                    val isVideo = mime.startsWith("video")
                    var durMs = 5000L
                    if (isVideo) {
                        try {
                            val r = MediaMetadataRetriever()
                            r.setDataSource(this@MainActivity, uri)
                            durMs = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 5000L
                            r.release()
                        } catch (_: Exception) { }
                    }
                    MediaClip(
                        uriString = uri.toString(),
                        isVideo = isVideo,
                        durationMs = durMs,
                        trimStartMs = 0L,
                        trimEndMs = durMs
                    )
                }
            }
            val project = storage.createProject(initialClips = clips)
            renderCurrentTab()
            openProjectWorkspace(project)
        }
    }

    private fun showProjectMenuDialog(project: VideoProject) {
        val options = arrayOf("Open Project", "Rename", "Duplicate", "Move to Trash")
        AlertDialog.Builder(this)
            .setTitle(project.name)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> openProjectWorkspace(project)
                    1 -> showRenameDialog(project)
                    2 -> {
                        storage.duplicateProject(project.id)
                        renderCurrentTab()
                        Toast.makeText(this, "Project duplicated", Toast.LENGTH_SHORT).show()
                    }
                    3 -> {
                        storage.moveToTrash(project.id)
                        renderCurrentTab()
                        Toast.makeText(this, "Moved to Trash (Recoverable)", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .show()
    }

    private fun showRenameDialog(project: VideoProject) {
        val input = EditText(this).apply {
            setText(project.name)
            setTextColor(Color.WHITE)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = AppTheme.roundedBg(this@MainActivity, AppTheme.BG_CARD, 8, AppTheme.BORDER, 1)
        }
        val wrap = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor(AppTheme.BG_SECONDARY))
            setPadding(dp(16), dp(16), dp(16), dp(8))
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle("Rename Project")
            .setView(wrap)
            .setPositiveButton("Save") { _, _ ->
                storage.renameProject(project.id, input.text.toString())
                renderCurrentTab()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showTrashRecoveryDialog() {
        val trashed = storage.getTrashProjects()
        if (trashed.isEmpty()) {
            Toast.makeText(this, "Trash is empty", Toast.LENGTH_SHORT).show()
            return
        }
        val names = trashed.map { "${it.name} (${ProjectStorage.formatDuration(it.durationMs)})" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Trash — Tap to Recover or Delete")
            .setItems(names) { _, idx ->
                val target = trashed[idx]
                AlertDialog.Builder(this)
                    .setTitle(target.name)
                    .setPositiveButton("Recover") { _, _ ->
                        storage.recoverProject(target.id)
                        renderCurrentTab()
                        Toast.makeText(this, "Project recovered", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton("Delete Permanently") { _, _ ->
                        storage.deletePermanently(target.id)
                        Toast.makeText(this, "Deleted permanently", Toast.LENGTH_SHORT).show()
                    }
                    .show()
            }
            .show()
    }

    private fun openProjectWorkspace(project: VideoProject) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = AppTheme.roundedBg(this@MainActivity, AppTheme.BG_SECONDARY, 14, AppTheme.BORDER, 1)
            setPadding(dp(18), dp(18), dp(18), dp(16))
        }
        box.addView(TextView(this).apply {
            text = project.name
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor(AppTheme.TEXT_PRIMARY))
        })
        box.addView(TextView(this).apply {
            text = "Clips: ${project.clips.size}  •  Duration: ${ProjectStorage.formatDuration(project.durationMs)}  •  ${project.resolution} @ ${project.fps}fps"
            textSize = 12.5f
            setTextColor(Color.parseColor(AppTheme.ACCENT))
            setPadding(0, dp(6), 0, dp(12))
        })
        box.addView(TextView(this).apply {
            text = "Project saved safely to local database. Full Media3 Video Player & Multi-Track Timeline will connect here in Part 2 & Part 3."
            textSize = 12.5f
            setTextColor(Color.parseColor(AppTheme.TEXT_SECONDARY))
            setPadding(0, 0, 0, dp(16))
        })
        val dialog = AlertDialog.Builder(this).setView(box).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val closeBtn = Button(this).apply {
            text = "Close"
            setTextColor(Color.parseColor(AppTheme.BG_MAIN))
            typeface = Typeface.DEFAULT_BOLD
            background = AppTheme.roundedBg(this@MainActivity, AppTheme.ACCENT, 8)
            setOnClickListener { dialog.dismiss() }
        }
        box.addView(closeBtn)
        dialog.show()
    }

    // ==================== OTHER TABS & HELPERS ====================

    private fun buildPlaceholderTab(title: String, subtitle: String): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor(AppTheme.BG_MAIN))
            setPadding(dp(24), dp(24), dp(24), dp(24))
            addView(TextView(context).apply {
                text = title
                textSize = 20f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor(AppTheme.TEXT_PRIMARY))
            })
            addView(TextView(context).apply {
                text = subtitle
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor(AppTheme.TEXT_SECONDARY))
                setPadding(0, dp(8), 0, 0)
            })
        }
    }

    private fun buildMeTab(): View {
        val activeCount = storage.getActiveProjects().size
        val trashCount = storage.getTrashProjects().size
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(AppTheme.BG_MAIN))
            setPadding(dp(16), dp(20), dp(16), dp(20))
            addView(TextView(context).apply {
                text = "Studio Profile"
                textSize = 20f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor(AppTheme.TEXT_PRIMARY))
                setPadding(0, 0, 0, dp(14))
            })
            addView(TextView(context).apply {
                text = "Active Projects: $activeCount\nTrash Items: $trashCount\nEngine: Android Media3 + Hardware Codec"
                textSize = 13.5f
                setTextColor(Color.parseColor(AppTheme.TEXT_SECONDARY))
                background = AppTheme.roundedBg(context, AppTheme.BG_CARD, 12, AppTheme.BORDER, 1)
                setPadding(dp(16), dp(16), dp(16), dp(16))
            })
        }
    }

    private fun showSettingsSummaryDialog() {
        AlertDialog.Builder(this)
            .setTitle("CapMotion Studio Settings")
            .setMessage("Theme: Professional Dark (#101114)\nAutosave: Enabled\nBuild Stage: Part 1 (Home & Project Management)")
            .setPositiveButton("OK", null)
            .show()
    }

    private fun loadThumbnailAsync(uriString: String, target: ImageView) {
        uiScope.launch {
            val bmp: Bitmap? = withContext(Dispatchers.IO) {
                try {
                    val uri = Uri.parse(uriString)
                    val mime = contentResolver.getType(uri) ?: ""
                    if (mime.startsWith("video")) {
                        val r = MediaMetadataRetriever()
                        r.setDataSource(this@MainActivity, uri)
                        val frame = r.getFrameAtTime(0)
                        r.release()
                        frame
                    } else {
                        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                    }
                } catch (_: Exception) {
                    null
                }
            }
            if (bmp != null) {
                target.setPadding(0, 0, 0, 0)
                target.setImageBitmap(bmp)
            }
        }
    }
}

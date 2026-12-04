package com.capmotion.studio

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

data class MediaClip(
    val id: String = UUID.randomUUID().toString(),
    val uriString: String,
    val isVideo: Boolean = true,
    val durationMs: Long = 5000L,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 5000L,
    val speed: Float = 1.0f,
    val volume: Float = 1.0f,
    val isMuted: Boolean = false
)

data class VideoProject(
    val id: String = UUID.randomUUID().toString(),
    var name: String,
    val createdAt: Long = System.currentTimeMillis(),
    var updatedAt: Long = System.currentTimeMillis(),
    var durationMs: Long = 0L,
    var resolution: String = "1080P",
    var fps: Int = 60,
    var aspectRatio: String = "9:16",
    var thumbnailUri: String = "",
    var isDeleted: Boolean = false,
    val clips: MutableList<MediaClip> = mutableListOf()
)

class ProjectStorage(private val context: Context) {

    private val dbFile: File
        get() = File(context.filesDir, "capmotion_projects_v2.json")

    fun getActiveProjects(): List<VideoProject> {
        return readAllFromDisk()
            .filter { !it.isDeleted }
            .sortedByDescending { it.updatedAt }
    }

    fun getTrashProjects(): List<VideoProject> {
        return readAllFromDisk()
            .filter { it.isDeleted }
            .sortedByDescending { it.updatedAt }
    }

    fun createProject(customName: String? = null, initialClips: List<MediaClip> = emptyList()): VideoProject {
        val all = readAllFromDisk().toMutableList()
        val stamp = SimpleDateFormat("MMdd-HHmm", Locale.US).format(Date())
        val finalName = customName?.takeIf { it.isNotBlank() } ?: "Project $stamp"
        val totalDur = initialClips.sumOf { (it.trimEndMs - it.trimStartMs).coerceAtLeast(500L) }
        val thumb = initialClips.firstOrNull()?.uriString ?: ""

        val project = VideoProject(
            name = finalName,
            durationMs = totalDur,
            thumbnailUri = thumb,
            clips = initialClips.toMutableList()
        )
        all.add(0, project)
        writeAllToDisk(all)
        return project
    }

    fun saveProject(project: VideoProject) {
        val all = readAllFromDisk().toMutableList()
        project.updatedAt = System.currentTimeMillis()
        project.durationMs = project.clips.sumOf { (it.trimEndMs - it.trimStartMs).coerceAtLeast(500L) }
        if (project.thumbnailUri.isBlank() && project.clips.isNotEmpty()) {
            project.thumbnailUri = project.clips.first().uriString
        }
        val idx = all.indexOfFirst { it.id == project.id }
        if (idx >= 0) {
            all[idx] = project
        } else {
            all.add(0, project)
        }
        writeAllToDisk(all)
    }

    fun renameProject(projectId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        val all = readAllFromDisk().toMutableList()
        val item = all.find { it.id == projectId } ?: return
        item.name = clean
        item.updatedAt = System.currentTimeMillis()
        writeAllToDisk(all)
    }

    fun duplicateProject(projectId: String): VideoProject? {
        val all = readAllFromDisk().toMutableList()
        val original = all.find { it.id == projectId } ?: return null
        val copy = original.copy(
            id = UUID.randomUUID().toString(),
            name = "${original.name} (Copy)",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
            isDeleted = false,
            clips = original.clips.map { it.copy(id = UUID.randomUUID().toString()) }.toMutableList()
        )
        all.add(0, copy)
        writeAllToDisk(all)
        return copy
    }

    fun moveToTrash(projectId: String) {
        val all = readAllFromDisk().toMutableList()
        val item = all.find { it.id == projectId } ?: return
        item.isDeleted = true
        item.updatedAt = System.currentTimeMillis()
        writeAllToDisk(all)
    }

    fun recoverProject(projectId: String) {
        val all = readAllFromDisk().toMutableList()
        val item = all.find { it.id == projectId } ?: return
        item.isDeleted = false
        item.updatedAt = System.currentTimeMillis()
        writeAllToDisk(all)
    }

    fun deletePermanently(projectId: String) {
        val all = readAllFromDisk().toMutableList()
        all.removeAll { it.id == projectId }
        writeAllToDisk(all)
    }

    private fun readAllFromDisk(): List<VideoProject> {
        if (!dbFile.exists()) return emptyList()
        return try {
            val raw = dbFile.readText()
            if (raw.isBlank()) return emptyList()
            val arr = JSONArray(raw)
            val list = mutableListOf<VideoProject>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val clipsJson = obj.optJSONArray("clips") ?: JSONArray()
                val clips = mutableListOf<MediaClip>()
                for (c in 0 until clipsJson.length()) {
                    val co = clipsJson.getJSONObject(c)
                    clips.add(
                        MediaClip(
                            id = co.optString("id", UUID.randomUUID().toString()),
                            uriString = co.optString("uriString", ""),
                            isVideo = co.optBoolean("isVideo", true),
                            durationMs = co.optLong("durationMs", 5000L),
                            trimStartMs = co.optLong("trimStartMs", 0L),
                            trimEndMs = co.optLong("trimEndMs", 5000L),
                            speed = co.optDouble("speed", 1.0).toFloat(),
                            volume = co.optDouble("volume", 1.0).toFloat(),
                            isMuted = co.optBoolean("isMuted", false)
                        )
                    )
                }
                list.add(
                    VideoProject(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        name = obj.optString("name", "Untitled"),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                        durationMs = obj.optLong("durationMs", 0L),
                        resolution = obj.optString("resolution", "1080P"),
                        fps = obj.optInt("fps", 60),
                        aspectRatio = obj.optString("aspectRatio", "9:16"),
                        thumbnailUri = obj.optString("thumbnailUri", ""),
                        isDeleted = obj.optBoolean("isDeleted", false),
                        clips = clips
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeAllToDisk(projects: List<VideoProject>) {
        val arr = JSONArray()
        projects.forEach { p ->
            val obj = JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("createdAt", p.createdAt)
                put("updatedAt", p.updatedAt)
                put("durationMs", p.durationMs)
                put("resolution", p.resolution)
                put("fps", p.fps)
                put("aspectRatio", p.aspectRatio)
                put("thumbnailUri", p.thumbnailUri)
                put("isDeleted", p.isDeleted)
                val clipsArr = JSONArray()
                p.clips.forEach { c ->
                    clipsArr.put(JSONObject().apply {
                        put("id", c.id)
                        put("uriString", c.uriString)
                        put("isVideo", c.isVideo)
                        put("durationMs", c.durationMs)
                        put("trimStartMs", c.trimStartMs)
                        put("trimEndMs", c.trimEndMs)
                        put("speed", c.speed.toDouble())
                        put("volume", c.volume.toDouble())
                        put("isMuted", c.isMuted)
                    })
                }
                put("clips", clipsArr)
            }
            arr.put(obj)
        }
        dbFile.writeText(arr.toString())
    }

    companion object {
        fun formatDuration(ms: Long): String {
            val totalSec = (ms / 1000L).coerceAtLeast(0L)
            val mins = totalSec / 60
            val secs = totalSec % 60
            return String.format(Locale.US, "%02d:%02d", mins, secs)
        }

        fun formatDate(timestamp: Long): String {
            return SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date(timestamp))
        }
    }
}

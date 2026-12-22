package com.hesamiq.srtmaker.data.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class SavedFileRef(
  val uriString: String,
  val fileName: String,
  val byteSize: Long,
)

data class VideoMetadataInfo(
  val displayName: String,
  val sizeBytes: Long,
)

/**
 * Manages the visible SRT MAKER folder (via Android SAF) and private staging temp files.
 * Never modifies, moves, renames, or deletes original source videos.
 */
class WorkspaceStorageManager(private val context: Context) {
  companion object {
    const val DIR_PROJECTS = "Projects"
    const val DIR_TEMP = "Temp"
    const val DIR_APP_DATA = "AppData"
    const val DIR_TRANSLATIONS = "translations"
    const val FILE_ORIGINAL_SRT = "original.srt"
    const val FILE_PROJECT_JSON = "project.json"
  }

  fun takePersistablePermission(treeUri: Uri): String {
    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    try {
      context.contentResolver.takePersistableUriPermission(treeUri, flags)
    } catch (_: SecurityException) {
      // Some providers grant read-only or temporary permissions; verify writability separately.
    }
    val root = DocumentFile.fromTreeUri(context, treeUri)
    ensureSubdirectory(root, DIR_PROJECTS)
    ensureSubdirectory(root, DIR_TEMP)
    ensureSubdirectory(root, DIR_APP_DATA)
    return root?.name ?: "SRT MAKER"
  }

  fun isTreeUriAccessible(treeUriString: String?): Boolean {
    if (treeUriString.isNullOrBlank()) return false
    return try {
      val uri = Uri.parse(treeUriString)
      val hasPersisted =
        context.contentResolver.persistedUriPermissions.any {
          it.uri == uri && it.isReadPermission && it.isWritePermission
        }
      val doc = DocumentFile.fromTreeUri(context, uri)
      hasPersisted && doc != null && doc.exists() && doc.canWrite()
    } catch (_: Exception) {
      false
    }
  }

  fun readVideoMetadata(videoUri: Uri): VideoMetadataInfo {
    val mime = try { context.contentResolver.getType(videoUri) } catch (_: Exception) { null }
    var name = if (mime?.startsWith("audio/") == true) "audio.mp3" else "video.mp4"
    var size = -1L
    try {
      context.contentResolver
        .query(
          videoUri,
          arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
          null,
          null,
          null,
        )
        ?.use { cursor ->
          if (cursor.moveToFirst()) {
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx)
            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
          }
        }
    } catch (_: Exception) {
      // Fallback to URI last path segment
      videoUri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }?.let {
        name = it
      }
    }
    return VideoMetadataInfo(displayName = name, sizeBytes = size.coerceAtLeast(0L))
  }

  fun getProjectTempDir(projectId: String): File {
    val dir = File(context.filesDir, "temp_work/$projectId")
    if (!dir.exists()) dir.mkdirs()
    return dir
  }

  suspend fun clearProjectTempFiles(projectId: String) =
    withContext(Dispatchers.IO) {
      val dir = File(context.filesDir, "temp_work/$projectId")
      if (dir.exists()) {
        dir.deleteRecursively()
      }
    }

  suspend fun saveOriginalSrt(
    treeUriString: String?,
    projectFolderName: String,
    srtContent: String,
    fileName: String = FILE_ORIGINAL_SRT,
  ): SavedFileRef =
    withContext(Dispatchers.IO) {
      val bytes = srtContent.toByteArray(Charsets.UTF_8)
      val projectDoc = getOrCreateProjectDirSaf(treeUriString, projectFolderName)
      if (projectDoc != null) {
        val target = writeSafTextFile(projectDoc, fileName, bytes)
        SavedFileRef(target.uri.toString(), target.name ?: fileName, bytes.size.toLong())
      } else {
        val localDir = File(context.filesDir, "projects/$projectFolderName").apply { mkdirs() }
        val file = File(localDir, fileName)
        file.writeBytes(bytes)
        SavedFileRef(Uri.fromFile(file).toString(), file.name, bytes.size.toLong())
      }
    }

  suspend fun saveTranslationSrt(
    treeUriString: String?,
    projectFolderName: String,
    languageEnglishName: String,
    srtContent: String,
  ): SavedFileRef =
    withContext(Dispatchers.IO) {
      val safeName = "${sanitizeFileName(languageEnglishName)}.srt"
      val bytes = srtContent.toByteArray(Charsets.UTF_8)
      val projectDoc = getOrCreateProjectDirSaf(treeUriString, projectFolderName)
      if (projectDoc != null) {
        val translationsDir = ensureSubdirectory(projectDoc, DIR_TRANSLATIONS)
          ?: throw IOException("Could not create translations directory")
        val target = writeSafTextFile(translationsDir, safeName, bytes)
        SavedFileRef(target.uri.toString(), target.name ?: safeName, bytes.size.toLong())
      } else {
        val localDir =
          File(context.filesDir, "projects/$projectFolderName/$DIR_TRANSLATIONS").apply { mkdirs() }
        val file = File(localDir, safeName)
        file.writeBytes(bytes)
        SavedFileRef(Uri.fromFile(file).toString(), file.name, bytes.size.toLong())
      }
    }

  suspend fun saveProjectManifest(
    treeUriString: String?,
    projectFolderName: String,
    manifest: JSONObject,
  ) =
    withContext(Dispatchers.IO) {
      val bytes = manifest.toString(2).toByteArray(Charsets.UTF_8)
      val projectDoc = getOrCreateProjectDirSaf(treeUriString, projectFolderName)
      if (projectDoc != null) {
        writeSafTextFile(projectDoc, FILE_PROJECT_JSON, bytes)
      } else {
        val localDir = File(context.filesDir, "projects/$projectFolderName").apply { mkdirs() }
        File(localDir, FILE_PROJECT_JSON).writeBytes(bytes)
      }
    }

  suspend fun readTextFromUri(uriString: String): String =
    withContext(Dispatchers.IO) {
      val uri = Uri.parse(uriString)
      if (uri.scheme == "file") {
        File(uri.path ?: throw IOException("Invalid file URI")).readText(Charsets.UTF_8)
      } else {
        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
          it.readText()
        } ?: throw IOException("Unable to open SRT URI for validation")
      }
    }

  suspend fun deleteProjectArtifacts(
    treeUriString: String?,
    projectId: String,
    projectFolderName: String,
  ) =
    withContext(Dispatchers.IO) {
      clearProjectTempFiles(projectId)
      val localDir = File(context.filesDir, "projects/$projectFolderName")
      if (localDir.exists()) localDir.deleteRecursively()
      if (isTreeUriAccessible(treeUriString)) {
        try {
          val root = DocumentFile.fromTreeUri(context, Uri.parse(treeUriString))
          val projectsDir = root?.findFile(DIR_PROJECTS)
          projectsDir?.findFile(projectFolderName)?.delete()
        } catch (_: Exception) {
          // Non-fatal if user already removed external folder manually.
        }
      }
    }

  suspend fun prepareShareableFileUri(
    contentUriOrFileUri: String,
    suggestedFileName: String,
  ): Uri =
    withContext(Dispatchers.IO) {
      val safeName = sanitizeFileName(suggestedFileName.removeSuffix(".srt")) + ".srt"
      val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
      val destFile = File(exportsDir, safeName)
      val content = readTextFromUri(contentUriOrFileUri)
      destFile.writeText(content, Charsets.UTF_8)
      FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", destFile)
    }

  suspend fun exportSrtToUri(targetUri: Uri, srtContent: String) =
    withContext(Dispatchers.IO) {
      context.contentResolver.openOutputStream(targetUri, "wt")?.use { out ->
        out.write(srtContent.toByteArray(Charsets.UTF_8))
        out.flush()
      } ?: throw IOException("Unable to open destination URI for export")
    }

  private fun getOrCreateProjectDirSaf(
    treeUriString: String?,
    projectFolderName: String,
  ): DocumentFile? {
    if (!isTreeUriAccessible(treeUriString)) return null
    return try {
      val root = DocumentFile.fromTreeUri(context, Uri.parse(treeUriString)) ?: return null
      val projectsDir = ensureSubdirectory(root, DIR_PROJECTS) ?: return null
      ensureSubdirectory(projectsDir, projectFolderName)
    } catch (_: Exception) {
      null
    }
  }

  private fun ensureSubdirectory(parent: DocumentFile?, name: String): DocumentFile? {
    if (parent == null) return null
    return parent.findFile(name)?.takeIf { it.isDirectory } ?: parent.createDirectory(name)
  }

  private fun writeSafTextFile(
    directory: DocumentFile,
    fileName: String,
    bytes: ByteArray,
  ): DocumentFile {
    val existing = directory.findFile(fileName)
    val doc =
      existing
        ?: directory.createFile("application/x-subrip", fileName)
        ?: directory.createFile("text/plain", fileName)
        ?: throw IOException("Could not create file $fileName in workspace folder")
    context.contentResolver.openOutputStream(doc.uri, "wt")?.use { stream ->
      stream.write(bytes)
      stream.flush()
    } ?: throw IOException("Could not write to $fileName")
    return doc
  }

  fun sanitizeFileName(raw: String): String =
    raw.trim().replace(Regex("[^a-zA-Z0-9._\\-\\u0600-\\u06FF ]"), "_").ifBlank { "subtitle" }
      .replace(Regex("\\s+"), "_")
      .take(64)
}

package com.example.filetransfer

import android.content.Context
import android.os.Environment
import com.example.model.LocalFileEntry
import java.io.File
import java.security.MessageDigest

/**
 * Safe file manager scoped strictly to the URT transfer directory (Downloads/URT or app files fallback).
 */
class UrtFileManager(context: Context) {

    val rootDir: File = run {
        val downloads = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        File(downloads, "URT").apply { if (!exists()) mkdirs() }
    }

    private fun resolveSafe(relativeName: String): File? {
        val clean = relativeName.trim().replace("\\", "/")
        if (clean.isEmpty() || clean.contains("..")) return null
        val candidate = File(rootDir, clean).canonicalFile
        val canonicalRoot = rootDir.canonicalFile
        return if (candidate.path.startsWith(canonicalRoot.path)) candidate else null
    }

    fun listEntries(subPath: String = ""): List<LocalFileEntry> {
        val targetDir = if (subPath.isBlank()) rootDir else resolveSafe(subPath) ?: rootDir
        if (!targetDir.exists()) targetDir.mkdirs()
        return targetDir.listFiles()
            ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            ?.map {
                LocalFileEntry(
                    name = it.name,
                    path = it.relativeTo(rootDir).path,
                    isDirectory = it.isDirectory,
                    sizeBytes = if (it.isDirectory) 0L else it.length(),
                    lastModifiedEpochSec = it.lastModified() / 1000L
                )
            } ?: emptyList()
    }

    fun createFolder(folderName: String): Result<File> = runCatching {
        val safe = resolveSafe(folderName) ?: error("Invalid folder name")
        if (safe.exists()) error("Folder already exists")
        if (!safe.mkdirs()) error("Could not create folder")
        safe
    }

    fun renameEntry(oldRelPath: String, newName: String): Result<File> = runCatching {
        val src = resolveSafe(oldRelPath) ?: error("Invalid source path")
        if (!src.exists()) error("Item not found")
        if (newName.contains("/") || newName.contains("\\") || newName.contains("..")) {
            error("Invalid target name")
        }
        val dst = File(src.parentFile, newName.trim()).canonicalFile
        if (!dst.path.startsWith(rootDir.canonicalFile.path)) error("Path escapes root")
        if (!src.renameTo(dst)) error("Rename failed")
        dst
    }

    fun deleteEntry(relPath: String): Result<Unit> = runCatching {
        val target = resolveSafe(relPath) ?: error("Invalid path")
        if (!target.exists()) error("Item not found")
        val ok = if (target.isDirectory) target.deleteRecursively() else target.delete()
        if (!ok) error("Delete failed")
    }

    fun computeSha256(file: File): String? = runCatching {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }.take(16)
    }.getOrNull()
}

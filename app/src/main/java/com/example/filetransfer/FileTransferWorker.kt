package com.example.filetransfer

import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import com.example.R
import com.example.UrtApplication
import com.example.core.UrtLogger
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import java.util.concurrent.TimeUnit

class FileTransferWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val uriStr = inputData.getString(KEY_FILE_URI) ?: return Result.failure()
        val fileName = inputData.getString(KEY_FILE_NAME) ?: "file"
        val targetUrl = inputData.getString(KEY_TARGET_URL) ?: return Result.failure()
        val totalSize = inputData.getLong(KEY_FILE_SIZE, 0L)
        val uri = Uri.parse(uriStr)

        UrtLogger.net("TransferWorker", "Starting WorkManager upload for $fileName -> $targetUrl")
        postProgressNotification(fileName, 0)

        val client = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        val body = object : RequestBody() {
            override fun contentType() = "application/octet-stream".toMediaType()
            override fun contentLength() = if (totalSize > 0) totalSize else -1L
            override fun writeTo(sink: BufferedSink) {
                applicationContext.contentResolver.openInputStream(uri)?.use { input ->
                    val buffer = ByteArray(16 * 1024)
                    var sent = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        sink.write(buffer, 0, read)
                        sent += read
                        val pct = if (totalSize > 0) ((sent * 100) / totalSize).toInt().coerceIn(0, 100) else 50
                        setProgressAsync(Data.Builder().putInt(KEY_PROGRESS, pct).build())
                        postProgressNotification(fileName, pct)
                    }
                }
            }
        }

        val request = Request.Builder()
            .url(targetUrl)
            .header("X-URT-Filename", fileName)
            .post(body)
            .build()

        return runCatching {
            client.newCall(request).execute().use { resp ->
                if (resp.isSuccessful) {
                    postProgressNotification(fileName, 100)
                    UrtLogger.net("TransferWorker", "Upload completed: $fileName")
                    Result.success()
                } else {
                    UrtLogger.error("TransferWorker", "Upload HTTP ${resp.code} for $fileName")
                    Result.failure(Data.Builder().putString(KEY_ERROR, "HTTP ${resp.code}").build())
                }
            }
        }.getOrElse { err ->
            UrtLogger.error("TransferWorker", "Upload failed for $fileName: ${err.message}")
            Result.failure(Data.Builder().putString(KEY_ERROR, err.message ?: "Network error").build())
        }
    }

    private fun postProgressNotification(fileName: String, progress: Int) {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val notification = NotificationCompat.Builder(applicationContext, UrtApplication.CHANNEL_TRANSFERS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("URT File Transfer")
            .setContentText(if (progress >= 100) "Completed: $fileName" else "Sending $fileName ($progress%)")
            .setProgress(100, progress, progress == 0)
            .setOngoing(progress < 100)
            .build()
        runCatching { manager.notify(fileName.hashCode(), notification) }
    }

    companion object {
        const val KEY_FILE_URI = "file_uri"
        const val KEY_FILE_NAME = "file_name"
        const val KEY_FILE_SIZE = "file_size"
        const val KEY_TARGET_URL = "target_url"
        const val KEY_PROGRESS = "progress"
        const val KEY_ERROR = "error"
    }
}

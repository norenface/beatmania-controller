package com.offline.videoeditor.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.graphics.scale
import com.offline.videoeditor.model.Clip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 端末ローカルの動画読み込みと MediaStore への保存。ネットワークは一切使わない。 */
object MediaIO {

    suspend fun loadClip(context: Context, uri: Uri): Clip? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (duration <= 0L) return@withContext null
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
            if (!hasVideo || rawW <= 0 || rawH <= 0) return@withContext null
            val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            val swap = rotation % 180 != 0
            val w = if (swap) rawH else rawW
            val h = if (swap) rawW else rawH

            val thumb = runCatching {
                val frame = retriever.getFrameAtTime(
                    minOf(500_000L, duration * 1000 / 2),
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                )
                frame?.let { scaleDown(it, 480) }
            }.getOrNull()

            Clip(
                uri = uri,
                name = queryName(context, uri) ?: "video",
                durationMs = duration,
                width = w,
                height = h,
                hasAudio = hasAudio,
                thumbnail = thumb,
            )
        } catch (e: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun scaleDown(src: Bitmap, maxSide: Int): Bitmap {
        val longSide = maxOf(src.width, src.height)
        if (longSide <= maxSide) return src
        val s = maxSide.toFloat() / longSide
        val out = src.scale((src.width * s).toInt().coerceAtLeast(1), (src.height * s).toInt().coerceAtLeast(1))
        if (out !== src) src.recycle()
        return out
    }

    private fun queryName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    fun newExportFileName(): String =
        "VideoEdit_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"

    /**
     * 一時ファイルを端末の Movies フォルダへ保存する。
     * Android 10+ は MediaStore (Scoped Storage, 権限不要)、9 以下は公開ディレクトリへ直接コピー。
     * @return 保存先の表示用パス
     */
    suspend fun saveToMovies(context: Context, source: File, displayName: String): String = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES)
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val item = resolver.insert(collection, values) ?: error("MediaStore への登録に失敗しました")
            try {
                resolver.openOutputStream(item)?.use { out ->
                    FileInputStream(source).use { it.copyTo(out, 1 shl 16) }
                } ?: error("保存先を開けませんでした")
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(item, values, null, null)
            } catch (e: Exception) {
                resolver.delete(item, null, null)
                throw e
            }
            "${Environment.DIRECTORY_MOVIES}/$displayName"
        } else {
            @Suppress("DEPRECATION")
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
            if (!dir.exists()) dir.mkdirs()
            val dest = File(dir, displayName)
            source.copyTo(dest, overwrite = true)
            MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), arrayOf("video/mp4"), null)
            dest.absolutePath
        }
    }
}

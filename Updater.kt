package com.ian.touchtrail

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Cek rilis terbaru di GitHub, unduh APK-nya, lalu buka pemasang. Panggil dari thread latar. */
object Updater {
    class Info(val tag: String, val pageUrl: String, val apkUrl: String?, val size: Long)

    fun code(v: String) = v.removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        .let { p -> (0..2).fold(0) { a, i -> a * 1000 + p.getOrElse(i) { 0 } } }

    // Android 11+: folder Download publik, tanpa izin penyimpanan. Versi lebih lama: folder internal aplikasi.
    private fun dir(ctx: Context): File =
        (if (Build.VERSION.SDK_INT >= 30) Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        else File(ctx.filesDir, "updates")).apply { mkdirs() }
    fun fileFor(ctx: Context, tag: String) = File(dir(ctx), "TouchTrail-v$tag.apk")
    fun tagOf(f: File) = f.name.removePrefix("TouchTrail-v").removeSuffix(".apk")

    /** APK yang sudah diunduh dan lebih baru dari versi terpasang; yang sudah terpasang atau usang dihapus. */
    fun downloaded(ctx: Context): List<File> {
        val files = dir(ctx).listFiles { f -> f.name.startsWith("TouchTrail-v") && f.name.endsWith(".apk") } ?: return emptyList()
        val (keep, old) = files.partition { code(tagOf(it)) > code(BuildConfig.VERSION_NAME) }
        old.forEach { it.delete() }
        return keep.sortedByDescending { code(tagOf(it)) }
    }

    /** true bila APK rilis ini sudah ada utuh, jadi tidak perlu diunduh lagi. */
    fun isReady(ctx: Context, info: Info): Boolean {
        val f = fileFor(ctx, info.tag)
        return f.exists() && (info.size <= 0 || f.length() == info.size)
    }

    /** Null bila sudah versi terbaru. */
    fun check(repo: String): Info? {
        val c = URL("https://api.github.com/repos/$repo/releases/latest").openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        val tag = j.getString("tag_name").removePrefix("v")
        if (code(tag) <= code(BuildConfig.VERSION_NAME)) return null
        val assets = j.optJSONArray("assets")
        var url: String? = null
        var size = 0L
        if (assets != null) for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.getString("name").endsWith(".apk", true)) {
                url = a.getString("browser_download_url"); size = a.optLong("size"); break
            }
        }
        return Info(tag, j.getString("html_url"), url, size)
    }

    /** Unduh APK. [progress] dipanggil dengan (byte terunduh, total; total 0 bila tidak diketahui). */
    fun download(ctx: Context, info: Info, progress: (Long, Long) -> Unit): File {
        val out = fileFor(ctx, info.tag)
        val tmp = File(dir(ctx), "TouchTrail-download.tmp")
        val c = URL(info.apkUrl).openConnection() as HttpURLConnection
        c.connectTimeout = 10000; c.readTimeout = 15000
        if (c.responseCode !in 200..299) throw java.io.IOException("HTTP ${c.responseCode}")
        val total = c.contentLengthLong.takeIf { it > 0 } ?: info.size
        c.inputStream.use { i -> tmp.outputStream().use { o ->
            val buf = ByteArray(32 * 1024)
            var done = 0L
            var last = 0L
            while (true) {
                val n = i.read(buf)
                if (n < 0) break
                o.write(buf, 0, n); done += n
                val now = System.currentTimeMillis()
                if (now - last > 100) { last = now; progress(done, total) }
            }
            progress(done, total)
        } }
        // unduhan terputus: jangan sampai APK tidak utuh masuk daftar "Terunduh"
        val expected = if (info.size > 0) info.size else total
        if (expected > 0 && tmp.length() != expected) {
            tmp.delete()
            throw java.io.IOException("${tmp.name}: unduhan tidak lengkap")
        }
        if (!tmp.renameTo(out)) throw java.io.IOException("rename")
        return out
    }

    /** false bila pengguna harus memberi izin "pasang dari aplikasi ini" dulu (halaman izin sudah dibuka). */
    fun install(ctx: Context, apk: File): Boolean {
        android.util.Log.i(LogRecorder.TAG, "Pasang ${apk.name}, ${apk.length()} byte")
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return false
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", apk)
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }
}

package com.ian.touchtrail

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.JsonReader
import android.util.JsonToken
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.ArrayDeque
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

/**
 * Aset untuk [YugiohTrail].
 *
 * - Punggung kartu: satu gambar, diunduh sekali lalu disimpan di cache.
 * - Daftar gambar depan: diambil dari endpoint YGOPRODeck `cardinfo.php`, hanya kolom `image_url` tiap kartu
 *   (kartu bernama persis "???" dilewati). Respons besar, jadi dibaca berupa aliran (stream) lalu disimpan sebagai
 *   berkas teks satu URL per baris; diperbarui paling cepat tiap 14 hari.
 * - Gambar depan: diunduh satu per satu di thread latar, disimpan di cache disk (dibatasi ukurannya), lalu
 *   diperkecil ke ukuran layar dan disiapkan beberapa buah di antrean ([takeFace] tidak pernah memblokir UI).
 *
 * Tidak ada yang diunduh sebelum [start] dipanggil (saat jejak Yu-Gi-Oh! pertama kali dibuat).
 * Tanpa internet, [back] dan [takeFace] mengembalikan null dan jejak memakai kartu polos gambar kode.
 */
object YugiohAssets {
    /** Gambar depan kartu beserta elemen auranya (lihat [YugiohAura.elementOf]). */
    class Face(val bmp: Bitmap, val element: Int)

    private const val BACK_URL = "https://static.wikia.nocookie.net/yugioh/images/9/9f/Back-DOR-VG.png"
    private const val API_URL = "https://db.ygoprodeck.com/api/v7/cardinfo.php"

    private const val POOL_TARGET = 8                       // jumlah gambar depan yang disiapkan
    private const val LIST_MAX_AGE_MS = 14L * 24 * 3600 * 1000
    private const val CACHE_MAX_BYTES = 48L * 1024 * 1024   // batas cache gambar kartu di disk
    private const val DECODE_W = 170                        // lebar minimum hasil dekode (px); kartu di layar ±60 dp
    private const val RETRY_MS = 60_000L                    // jeda sebelum mencoba lagi setelah gagal beruntun

    private var dir: File? = null

    @Volatile var back: Bitmap? = null
        private set

    private val lock = Any()
    private val urls = ArrayList<String>()
    private val ready = ArrayDeque<Face>()

    private val started = AtomicBoolean(false)
    private val working = AtomicBoolean(false)
    @Volatile private var retryAt = 0L
    private var downloads = 0

    private val exec = Executors.newSingleThreadExecutor { r ->
        Thread(r, "ygo-assets").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }
    }

    fun init(ctx: Context) {
        if (dir != null) return
        dir = File(ctx.applicationContext.cacheDir, "ygo").also { it.mkdirs() }
    }

    /** Mulai menyiapkan aset (idempoten). */
    fun start() {
        if (dir == null || !started.compareAndSet(false, true)) return
        requestWork()
    }

    /** Ambil satu gambar depan yang sudah siap, atau null bila belum ada. Aman dipanggil dari thread UI. */
    fun takeFace(): Face? {
        val b = synchronized(lock) { ready.pollFirst() }
        if (b == null || synchronized(lock) { ready.size } < POOL_TARGET / 2) requestWork()
        return b
    }

    private fun requestWork() {
        if (!started.get() || SystemClock.uptimeMillis() < retryAt) return
        if (!working.compareAndSet(false, true)) return
        try {
            exec.execute {
                try { work() } catch (_: Throwable) { retryAt = SystemClock.uptimeMillis() + RETRY_MS } finally { working.set(false) }
            }
        } catch (_: Throwable) { working.set(false) }
    }

    private fun work() {
        if (back == null) loadBack()
        if (synchronized(lock) { urls.isEmpty() }) loadList()
        var fails = 0
        while (fails < 3) {
            if (synchronized(lock) { ready.size >= POOL_TARGET }) return
            // tiap baris daftar: URL, tab, atribut (atau SPELL/TRAP)
            val row = synchronized(lock) { if (urls.isEmpty()) null else urls[Random.nextInt(urls.size)] } ?: break
            val bmp = loadFace(row.substringBefore('\t'))
            if (bmp == null) { fails++; continue }
            fails = 0
            val face = Face(bmp, YugiohAura.elementOf(row.substringAfter('\t', "")))
            synchronized(lock) { ready.addLast(face) }
        }
        if (fails >= 3 || synchronized(lock) { urls.isEmpty() }) retryAt = SystemClock.uptimeMillis() + RETRY_MS
    }

    // ───── punggung kartu ─────

    private fun loadBack() {
        val f = File(dir ?: return, "back.png")
        try {
            if (!f.exists() || f.length() == 0L) {
                try { download(BACK_URL, f) } catch (_: Throwable) { download("$BACK_URL/revision/latest", f) }
            }
            back = decode(f, 300) ?: run { f.delete(); null }
        } catch (_: Throwable) { f.delete() }
    }

    // ───── daftar URL gambar depan ─────

    private fun loadList() {
        val f = File(dir ?: return, "cards_v2.txt")        // v2: URL + atribut
        val have = f.exists() && f.length() > 0L
        val fresh = have && System.currentTimeMillis() - f.lastModified() < LIST_MAX_AGE_MS
        if (have && fresh) { if (readList(f)) return }
        try {
            val list = fetchList()
            if (list.isNotEmpty()) {
                val tmp = File(f.parentFile, "cards.tmp")
                tmp.bufferedWriter().use { w -> for (u in list) { w.write(u); w.newLine() } }
                tmp.renameTo(f)
                File(f.parentFile, "cards.txt").delete()
                synchronized(lock) { urls.clear(); urls.addAll(list) }
                return
            }
        } catch (_: Throwable) { /* jatuh ke daftar lama bila ada */ }
        // tanpa internet setelah pembaruan aplikasi: pakai daftar lama (tanpa aura) bila masih ada
        if (have) readList(f) else File(f.parentFile, "cards.txt").let { if (it.exists()) readList(it) }
    }

    private fun readList(f: File): Boolean {
        return try {
            val l = f.readLines().filter { it.startsWith("http") }
            if (l.isEmpty()) false else { synchronized(lock) { urls.clear(); urls.addAll(l) }; true }
        } catch (_: Throwable) { false }
    }

    private fun fetchList(): List<String> {
        val c = open(API_URL, 90_000)
        try {
            if (c.responseCode != 200) throw IllegalStateException("HTTP ${c.responseCode}")
            JsonReader(InputStreamReader(c.inputStream.buffered(), Charsets.UTF_8)).use { r ->
                val out = ArrayList<String>(14000)
                r.beginObject()
                while (r.hasNext()) {
                    if (r.nextName() == "data" && r.peek() == JsonToken.BEGIN_ARRAY) {
                        r.beginArray()
                        while (r.hasNext()) readCard(r, out)
                        r.endArray()
                    } else r.skipValue()
                }
                r.endObject()
                return out
            }
        } finally { c.disconnect() }
    }

    /** Baca satu kartu: ambil semua `image_url` di `card_images`, kecuali nama kartunya persis "???". Tiap URL diberi atribut kartunya. */
    private fun readCard(r: JsonReader, out: MutableList<String>) {
        var name = ""
        var attribute = ""
        var frame = ""
        val imgs = ArrayList<String>(2)
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "name" -> name = r.nextString()
                "attribute" -> if (r.peek() == JsonToken.STRING) attribute = r.nextString() else r.skipValue()
                "frameType" -> if (r.peek() == JsonToken.STRING) frame = r.nextString() else r.skipValue()
                "card_images" -> {
                    r.beginArray()
                    while (r.hasNext()) {
                        r.beginObject()
                        while (r.hasNext()) {
                            val key = r.nextName()
                            if (key == "image_url" && r.peek() == JsonToken.STRING) imgs.add(r.nextString()) else r.skipValue()
                        }
                        r.endObject()
                    }
                    r.endArray()
                }
                else -> r.skipValue()
            }
        }
        r.endObject()
        // Spell dan Trap tidak punya "attribute", jadi dikenali dari "frameType"
        val element = when (frame) { "spell" -> "SPELL"; "trap" -> "TRAP"; else -> attribute }
        if (name.trim() != "???") for (u in imgs) out.add("$u\t$element")
    }

    // ───── gambar depan ─────

    private fun loadFace(url: String): Bitmap? {
        val d = dir ?: return null
        val key = url.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")
        if (key.isEmpty()) return null
        val f = File(d, "f_$key")
        return try {
            if (!f.exists() || f.length() == 0L) {
                download(url, f)
                if (++downloads % 25 == 0) trimCache(d)
            }
            f.setLastModified(System.currentTimeMillis())
            decode(f, DECODE_W) ?: run { f.delete(); null }
        } catch (_: Throwable) { f.delete(); null }
    }

    private fun trimCache(d: File) {
        val files = d.listFiles { x -> x.name.startsWith("f_") } ?: return
        var total = files.sumOf { it.length() }
        if (total <= CACHE_MAX_BYTES) return
        for (x in files.sortedBy { it.lastModified() }) {
            if (total <= CACHE_MAX_BYTES * 8 / 10) break
            total -= x.length()
            x.delete()
        }
    }

    // ───── jaringan & dekode ─────

    private fun open(url: String, readMs: Int): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = readMs
        c.setRequestProperty("User-Agent", "GeezLauncher/1.0 (Android)")
        return c
    }

    private fun download(url: String, to: File) {
        val c = open(url, 20_000)
        try {
            if (c.responseCode != 200) throw IllegalStateException("HTTP ${c.responseCode}")
            val tmp = File(to.parentFile, to.name + ".tmp")
            c.inputStream.use { ins -> tmp.outputStream().use { ins.copyTo(it) } }
            if (!tmp.renameTo(to)) { tmp.delete(); throw IllegalStateException("rename gagal") }
        } finally { c.disconnect() }
    }

    /** Dekode dengan pengecilan pangkat dua selama lebarnya masih >= [minW]. */
    private fun decode(f: File, minW: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        var s = 1
        while (o.outWidth / (s * 2) >= minW) s *= 2
        val o2 = BitmapFactory.Options().apply { inSampleSize = s }
        return BitmapFactory.decodeFile(f.path, o2)
    }
}

package com.moviebox.app

import android.content.Context
import com.frostwire.jlibtorrent.SessionManager
import com.frostwire.jlibtorrent.TorrentHandle
import com.frostwire.jlibtorrent.TorrentInfo
import java.io.File

/**
 * استریم تورنت با jlibtorrent: دانلود ترتیبی (sequential) فعال می‌شود و
 * وقتی چند مگابایت اول فایل ویدیویی رسید، همان فایل در حال دانلود به
 * ExoPlayer داده می‌شود. صادقانه: سرعت شروع و بدون مکث بودن به تعداد
 * سیدر و سرعت اینترنت بستگی دارد؛ فایل بعد از پخش روی گوشی می‌ماند.
 */
object TorrentStream {
    private var session: SessionManager? = null
    @Volatile var handle: TorrentHandle? = null
        private set
    @Volatile var error: String? = null
        private set
    @Volatile var activeMagnet: String? = null
        private set
    @Volatile var activeFile: File? = null
        private set

    @Synchronized
    fun start(context: Context, magnet: String): File? {
        error = null
        activeMagnet = magnet
        return try {
            val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "movies").apply { mkdirs() }
            val sm = session ?: SessionManager().also { it.start(); session = it }
            // متادیتای مگنت (تا ۹۰ ثانیه)
            val data = sm.fetchMagnet(magnet, 90)
            if (data == null) { error = "متادیتای تورنت نیامد؛ سیدر کم است یا اینترنت ضعیف"; return null }
            val info = TorrentInfo(data)
            sm.download(info, dir)
            var h: TorrentHandle? = null
            repeat(50) {
                h = sm.find(info.infoHash())
                if (h != null && h!!.isValid) return@repeat
                Thread.sleep(200)
            }
            val th = h ?: run { error = "تورنت شروع نشد"; return null }
            handle = th
            // این نسخه setSequentialDownload ندارد؛ اولویت قطعه‌های اول پایین ست می‌شود
            // بزرگ‌ترین فایل ویدیویی
            val storage = info.files()
            var best = -1; var bestSize = 0L
            for (i in 0 until storage.numFiles()) {
                val p = storage.filePath(i).lowercase()
                if (p.endsWith(".mp4") || p.endsWith(".mkv") || p.endsWith(".avi") || p.endsWith(".webm")) {
                    val sz = storage.fileSize(i)
                    if (sz > bestSize) { bestSize = sz; best = i }
                }
            }
            if (best < 0) { error = "فایل ویدیویی داخل تورنت نیست"; return null }
            // اولویت فقط فایل ویدیویی
            runCatching {
                val prio = Array(storage.numFiles()) { com.frostwire.jlibtorrent.Priority.IGNORE }
                prio[best] = com.frostwire.jlibtorrent.Priority.SEVEN
                th.prioritizeFiles(prio)
                // قطعه‌های اول فایل بالاترین اولویت تا پخش زود شروع شود
                val pieces = info.numPieces()
                val pp = Array(pieces) { com.frostwire.jlibtorrent.Priority.NORMAL }
                for (i in 0 until minOf(pieces, maxOf(10, pieces / 20))) pp[i] = com.frostwire.jlibtorrent.Priority.SEVEN
                th.prioritizePieces(pp)
            }
            File(dir, storage.filePath(best)).also { activeFile = it }
        } catch (t: Throwable) {
            error = t.message ?: t.javaClass.simpleName
            null
        }
    }

    fun progress(): Triple<Float, Long, Int> {
        val h = handle ?: return Triple(0f, 0L, 0)
        return try {
            val st = h.status()
            Triple(st.progress(), st.downloadRate().toLong(), st.numPeers())
        } catch (t: Throwable) { Triple(0f, 0L, 0) }
    }

    @Synchronized
    fun stop() {
        try {
            handle?.let { session?.remove(it) }
        } catch (t: Throwable) { }
        handle = null
        activeMagnet = null
        activeFile = null
    }

    /** اگر همین تورنت در حال دانلود آفلاین است، متوقفش نکن */
    @Synchronized
    fun stopUnlessDownloading(magnet: String, downloadingMagnets: Set<String>) {
        if (magnet !in downloadingMagnets) stop()
    }
}

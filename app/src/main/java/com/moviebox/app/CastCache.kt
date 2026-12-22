package com.moviebox.app

import android.content.Context
import android.util.Base64
import android.util.Log
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/**
 * کش داخلی بازیگران (تست بتای ۶): بازیگران حدود ۲۰۰ عنوان پرطرفدار با اسم
 * لاتین و عکس کوچک داخل خود اپ‌اند تا بدون فیلترشکن هم بخش بازیگران بیاید.
 * داده در assets/cast_cache.txt است (زیپِ base64: index.json + عکس‌ها)؛
 * اگر محمد گفت به درد نمی‌خورد، حذفش یعنی پاک کردن همین فایل و asset.
 */
object CastCache {
    private data class Entry(
        val kind: String, val id: Int, val year: Int,
        val names: List<String>, val cast: List<CastMember>,
    )

    @Volatile private var loaded = false
    /** تشخیص داخلی (فقط لاگ): چند عنوان لود شد و آخرین تطبیق چه شد. */
    @Volatile var lastStatus: String = "not-loaded"
        private set
    private var entries: List<Entry> = emptyList()
    private var photos: Map<Int, ByteArray> = emptyMap()

    @Synchronized
    private fun ensureLoaded(ctx: Context) {
        if (loaded) return
        runCatching {
            val b64 = ctx.assets.open("cast_cache.txt").bufferedReader().readText()
            val zipBytes = Base64.decode(b64, Base64.DEFAULT)
            var indexJson = ""
            val ph = mutableMapOf<Int, ByteArray>()
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                var e = zis.nextEntry
                while (e != null) {
                    val bytes = zis.readBytes()
                    when {
                        e.name == "index.json" -> indexJson = String(bytes, Charsets.UTF_8)
                        e.name.startsWith("p/") ->
                            e.name.removePrefix("p/").removeSuffix(".jpg")
                                .toIntOrNull()?.let { ph[it] = bytes }
                    }
                    e = zis.nextEntry
                }
            }
            photos = ph
            val arr = JSONObject(indexJson).optJSONArray("titles") ?: return@runCatching
            val out = mutableListOf<Entry>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val cast = mutableListOf<CastMember>()
                val ca = o.optJSONArray("c")
                if (ca != null) for (j in 0 until ca.length()) {
                    val pair = ca.optJSONArray(j) ?: continue
                    val name = pair.optString(0)
                    val pid = pair.optInt(1)
                    if (name.isNotBlank()) cast += CastMember(
                        name, if (pid > 0 && ph.containsKey(pid)) "bundled:$pid" else "")
                }
                if (cast.isEmpty()) continue
                out += Entry(
                    kind = o.optString("k"), id = o.optInt("id"), year = o.optInt("y"),
                    names = (listOf(o.optString("t"), o.optString("o"), o.optString("f")) +
                        (o.optJSONArray("a")?.let { a ->
                            (0 until a.length()).map { a.optString(it) }
                        } ?: emptyList()))
                        .map { norm(it) }.filter { it.isNotBlank() }.distinct(),
                    cast = cast,
                )
            }
            entries = out
            loaded = true
            lastStatus = "loaded:${out.size} titles/${ph.size} photos"
            Log.d("FrameCast", lastStatus)
        }.onFailure {
            // loaded نمی‌شود تا دفعه بعد دوباره تلاش کند؛ قبلاً یک خطای
            // گذرا کش را برای همیشه خالی می‌کرد و بخش بازیگران نمی‌آمد.
            lastStatus = "load-failed:${it.javaClass.simpleName}"
            Log.w("FrameCast", lastStatus, it)
        }
    }

    fun photoBytes(photo: String): ByteArray? =
        photo.removePrefix("bundled:").toIntOrNull()?.let { photos[it] }

    /** تطبیق اول با آیدی، بعد با اسم (لاتین/اصلی/فارسی) + سال؛ حالت بدون
     *  فیلترشکن عنوان را از کاتالوگ دوم می‌آورد و آیدی مشترک ندارد. */
    fun lookup(ctx: Context, movie: Movie): List<CastMember> {
        ensureLoaded(ctx)
        if (entries.isEmpty()) return emptyList()
        val kind = if (movie.isTv) "tv" else "movie"
        val tid = movie.id.removePrefix("tmdb").toIntOrNull()
        if (tid != null && movie.id.startsWith("tmdb")) {
            entries.firstOrNull { it.kind == kind && it.id == tid }
                ?.let { return it.cast }
        }
        val wanted = listOf(movie.title, movie.originalTitle)
            .map { norm(it) }.filter { it.isNotBlank() }.distinct()
        if (wanted.isEmpty()) return emptyList()
        val candidates = entries.filter { e ->
            e.kind == kind && e.names.any { it in wanted } &&
                (movie.year <= 0 || e.year <= 0 ||
                    kotlin.math.abs(e.year - movie.year) <= 1)
        }
        if (candidates.isEmpty()) {
            lastStatus = "miss:${movie.title}/${movie.year}"
            Log.d("FrameCast", lastStatus)
            return emptyList()
        }
        return candidates.minByOrNull {
            if (movie.year > 0 && it.year > 0) kotlin.math.abs(it.year - movie.year) else 0
        }?.cast ?: emptyList()
    }

    private fun norm(t: String): String {
        val ascii = t.map { c -> when (c) {
            in '۰'..'۹' -> '0' + (c - '۰')
            in '٠'..'٩' -> '0' + (c - '٠')
            else -> c
        } }.joinToString("")
            .replace(Regex("\\(.*\\)"), " ")
        var f = java.text.Normalizer.normalize(ascii.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        f = f.replace("ı", "i").replace("ß", "ss").replace("æ", "ae").replace("œ", "oe")
            .replace("ø", "o").replace("å", "a").replace("ð", "d").replace("þ", "th")
            .replace("ł", "l").replace("đ", "d")
            .replace("ي", "ی").replace("ك", "ک").replace("‌", " ")
        return f.replace(Regex("[^a-z0-9\\u0600-\\u06FF]+"), " ").trim()
            .replace(Regex("\\s+(19|20)\\d{2}$"), "")
    }
}

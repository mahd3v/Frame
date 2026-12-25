package com.moviebox.app

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * مسیر دامنه فریم برای پیشنهاد سلیقه‌ای، عناوین مرتبط، جست‌وجوی هوشمند و
 * جزئیات عنوان؛ مثل باکس‌آفیس از frameapp.cv می‌گذرد تا روی اینترنت ایران
 * بدون VPN جواب بدهد. فقط سلیقه/نیت لازم برای همان پاسخ فرستاده می‌شود و
 * کلید اختیاری هوش مصنوعی کاربر هرگز از گوشی بیرون نمی‌رود.
 */
object SmartGateway {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .callTimeout(75, TimeUnit.SECONDS)
        .build()

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun get(ctx: Context, query: String): JSONObject? = try {
        val req = Request.Builder()
            .url("https://frameapp.cv/api/smart?$query")
            .header("User-Agent", "Frame Beta Android")
            .header("Accept", "application/json")
            .header("x-frame-tmdb-key", Prefs.tmdbKey(ctx))
            .build()
        http.newCall(req).execute().use { response ->
            if (!response.isSuccessful) null
            else response.body?.string()?.let { body ->
                JSONObject(body).takeIf { it.optBoolean("ok") }
            }
        }
    } catch (e: Exception) {
        null
    }

    private fun finite(value: Double): Double = if (value.isFinite()) value else 0.0

    private fun parseMovie(o: JSONObject): Movie? {
        val id = o.optString("id")
        val title = o.optString("title")
        if (!id.startsWith("tmdb") || title.isBlank()) return null
        val genreIds = o.optJSONArray("genreIds")?.let { a ->
            (0 until a.length()).map { a.optInt(it) }.filter { it > 0 }
        } ?: emptyList()
        val genres = o.optJSONArray("genres")?.let { a ->
            (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }
        } ?: emptyList()
        val cast = o.optJSONArray("cast")?.let { a ->
            (0 until a.length()).mapNotNull { i ->
                val c = a.optJSONObject(i) ?: return@mapNotNull null
                val name = c.optString("name")
                if (name.isBlank()) null else CastMember(name, c.optString("photo"))
            }
        } ?: emptyList()
        return Movie(
            id = id, title = title, year = o.optInt("year"),
            rating = finite(o.optDouble("rating")), poster = o.optString("poster"),
            backdrop = o.optString("backdrop"), overview = o.optString("overview"),
            genres = genres, imdb = o.optString("imdb"), runtime = o.optInt("runtime"),
            cast = cast, isTv = o.optBoolean("isTv"), trailer = o.optString("trailer"),
            popularity = finite(o.optDouble("popularity")),
            originalTitle = o.optString("originalTitle"), genreIds = genreIds,
            originalLanguage = o.optString("originalLanguage"),
            englishTitle = o.optString("englishTitle"),
        )
    }

    private fun parsePicks(root: JSONObject?, seedReasons: Map<String, String>):
            List<SmartPick<Movie>> {
        val arr = root?.optJSONArray("picks") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val pick = arr.optJSONObject(i) ?: return@mapNotNull null
            val movie = pick.optJSONObject("movie")?.let(::parseMovie)
                ?: return@mapNotNull null
            val seedKey = pick.optString("seedKey")
            val reason = pick.optString("reason").ifBlank {
                seedReasons[seedKey].orEmpty()
            }.ifBlank { "بر اساس سلیقه‌ات" }
            SmartPick(movie, reason, pick.optInt("votes", 1).coerceAtLeast(1))
        }
    }

    /** پیشنهاد سلیقه‌ای از دامنه فریم؛ دلیل بذرها روی گوشی با اسم علاقه‌مندی ساخته می‌شود. */
    fun tastePicks(ctx: Context, taste: TasteProfile,
                   seeds: List<Pair<Movie, String>>,
                   exclude: Set<String>): List<SmartPick<Movie>> {
        val seedParam = seeds.mapNotNull { (movie, _) ->
            val numeric = movie.id.removePrefix("tmdb")
            if (numeric.isNotBlank() && numeric.all { it.isDigit() })
                "${if (movie.isTv) "tv" else "movie"}:$numeric" else null
        }.joinToString(",")
        val query = listOf(
            "mode=taste",
            "genres=${enc(taste.genres.joinToString(","))}",
            "types=${enc(taste.types.joinToString(","))}",
            "languages=${enc(taste.languages.joinToString(","))}",
            "moods=${enc(taste.moods.joinToString(","))}",
            "freshness=${enc(taste.freshness)}",
            "seeds=${enc(seedParam)}",
            "exclude=${enc(exclude.joinToString(","))}",
        ).joinToString("&")
        val seedReasons = seeds.associate { (movie, reason) ->
            "${movie.isTv}:${movie.id.removePrefix("tmdb")}" to reason
        }
        return parsePicks(get(ctx, query), seedReasons)
    }

    /** عناوین مرتبط با منطق خودمان از دامنه فریم. */
    fun related(ctx: Context, movie: Movie): List<Movie> {
        val numeric = movie.id.removePrefix("tmdb")
        if (numeric.isBlank() || !numeric.all { it.isDigit() }) return emptyList()
        val query = listOf(
            "mode=related", "id=$numeric",
            "isTv=${if (movie.isTv) 1 else 0}",
            "title=${enc(movie.title)}",
            "originalTitle=${enc(movie.originalTitle)}",
            "genreIds=${movie.genreIds.joinToString(",")}",
            "lang=${enc(movie.originalLanguage)}",
        ).joinToString("&")
        val arr = get(ctx, query)?.optJSONArray("items") ?: return emptyList()
        return (0 until arr.length()).mapNotNull {
            arr.optJSONObject(it)?.let(::parseMovie)
        }
    }

    /** جست‌وجوی هوشمند: نیت روی گوشی فهمیده شده و فقط همان نیت به دامنه می‌رود. */
    fun smartSearch(ctx: Context, intent: SmartIntent): List<SmartResult> {
        val query = listOf(
            "mode=search", "type=${intent.type.name}",
            "genres=${enc(intent.genres.joinToString(","))}",
            "similarTo=${enc(intent.similarTo)}",
            "keywords=${enc(intent.keywords)}",
            "yearFrom=${intent.yearFrom}", "yearTo=${intent.yearTo}",
            "minRating=${intent.minRating}", "lang=${enc(intent.language)}",
        ).joinToString("&")
        return parsePicks(get(ctx, query), emptyMap()).mapIndexed { index, pick ->
            SmartResult(pick.item, pick.reason, smartMatchPercent(index, pick.item.rating))
        }
    }

    data class DetailResult(val movie: Movie, val seasons: List<Int>,
                            val episodes: List<Episode>)

    /** جزئیات کامل عنوان و قسمت‌های فصل خواسته‌شده از دامنه فریم. */
    fun detail(ctx: Context, movie: Movie, season: Int = 0): DetailResult? {
        val numeric = movie.id.removePrefix("tmdb")
        if (numeric.isBlank() || !numeric.all { it.isDigit() }) return null
        val query = "mode=detail&id=$numeric&isTv=${if (movie.isTv) 1 else 0}" +
            "&season=${season.coerceAtLeast(0)}"
        val root = get(ctx, query) ?: return null
        val full = root.optJSONObject("movie")?.let(::parseMovie) ?: return null
        // پوستر/بک‌دراپ کارت فعلی اگر کامل‌تر بود گم نشود؛ بقیه از جزئیات تازه است.
        val merged = full.copy(
            poster = full.poster.ifBlank { movie.poster },
            backdrop = full.backdrop.ifBlank { movie.backdrop },
            title = full.title.ifBlank { movie.title },
            originalTitle = full.originalTitle.ifBlank { movie.originalTitle },
            englishTitle = full.englishTitle.ifBlank { movie.englishTitle },
        )
        val seasons = root.optJSONArray("seasons")?.let { a ->
            (0 until a.length()).map { a.optInt(it) }.filter { it > 0 }
        } ?: emptyList()
        val episodes = root.optJSONArray("episodes")?.let { a ->
            (0 until a.length()).mapNotNull { i ->
                val e = a.optJSONObject(i) ?: return@mapNotNull null
                val number = e.optInt("number")
                if (number <= 0) null else Episode(
                    season = e.optInt("season", season), number = number,
                    name = e.optString("name"), overview = e.optString("overview"),
                    still = e.optString("still"),
                    rating = finite(e.optDouble("rating")))
            }
        } ?: emptyList()
        return DetailResult(merged, seasons, episodes)
    }
}

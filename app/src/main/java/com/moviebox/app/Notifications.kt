package com.moviebox.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

data class FrameNotification(
    val id: Long, val title: String, val body: String, val ts: Long,
    val movie: Movie?, val read: Boolean,
)

/**
 * اعلان علاقه‌مندی‌ها: هر ۶ ساعت (WorkManager) علاقه‌مندی‌ها چک می‌شوند؛
 * قسمت جدید سریال (TMDB last_episode_to_air) یا کیفیت بهتر منبع (بخش ایران/تورنت)
 * هم نوتیفیکیشن گوشی می‌آورد هم در مرکز اعلان داخل اپ (زنگ خانه) می‌نشیند.
 * اولین چک برای هر اثر فقط خط مبنا را ثبت می‌کند تا اعلان الکی نیاید.
 */
object FavNotify {
    private const val CHANNEL = "frame_favorites"
    private const val UPDATE_CHANNEL = "frame_updates"
    private const val WORK = "frame_fav_check"
    // دو اعلان در یک میلی‌ثانیه نباید آی‌دی یکسان بگیرند و روی هم بیفتند
    private val lastNotifId = AtomicLong(0)

    fun enabled(c: Context) = Prefs.get(c, "notif_fav") != "0"

    fun setEnabled(c: Context, on: Boolean) {
        Prefs.set(c, "notif_fav", if (on) "1" else "0")
        // Worker برای اعلان نسخه جدید همیشه می‌ماند؛ خاموش بودن این سوییچ
        // فقط چک علاقه‌مندی‌ها را متوقف می‌کند.
        schedule(c)
    }

    fun schedule(c: Context) {
        // زمان‌بندی اعلان هنگام ورود هرگز نباید کرش کند (مثلاً دیتابیس قدیمی WorkManager)
        runCatching {
            val req = PeriodicWorkRequestBuilder<FavCheckWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(c).enqueueUniquePeriodicWork(
                WORK, ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }

    fun hasPermission(c: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    // ---------- مرکز اعلان داخل اپ ----------
    private fun prefs(c: Context) = c.getSharedPreferences("moviebox", 0)

    fun items(c: Context): List<FrameNotification> {
        val a = runCatching { JSONArray(prefs(c).getString("notif_items", "[]")) }
            .getOrDefault(JSONArray())
        return (0 until a.length()).mapNotNull { i ->
            a.optJSONObject(i)?.let { j ->
                FrameNotification(j.optLong("id"), j.optString("title"), j.optString("body"),
                    j.optLong("ts"),
                    j.optJSONObject("movie")?.let { m ->
                        Movie(m.optString("id"), m.optString("title"), m.optInt("year"),
                            m.optDouble("rating").takeIf { it.isFinite() } ?: 0.0,
                            m.optString("poster"), m.optString("backdrop"),
                            m.optString("overview"),
                            m.optJSONArray("genres")?.let { a ->
                                (0 until a.length()).map { a.optString(it) } } ?: emptyList(),
                            m.optString("imdb"), m.optInt("runtime"),
                            isTv = m.optBoolean("isTv"), trailer = m.optString("trailer"),
                            popularity = m.optDouble("popularity").takeIf { it.isFinite() } ?: 0.0,
                            originalTitle = m.optString("originalTitle"),
                            genreIds = m.optJSONArray("genreIds")?.let { a ->
                                (0 until a.length()).map { a.optInt(it) } } ?: emptyList(),
                            originalLanguage = m.optString("originalLanguage"))
                    }, j.optBoolean("read"))
            }
        }
    }

    fun unread(c: Context) = items(c).count { !it.read }

    private fun saveItems(c: Context, list: List<FrameNotification>) {
        val arr = JSONArray()
        list.take(50).forEach { n ->
            arr.put(JSONObject().apply {
                put("id", n.id); put("title", n.title); put("body", n.body)
                put("ts", n.ts); put("read", n.read)
                n.movie?.let { m ->
                    put("movie", JSONObject().apply {
                        put("id", m.id); put("title", m.title); put("year", m.year)
                        put("rating", if (m.rating.isFinite()) m.rating else 0.0)
                        put("poster", m.poster)
                        put("backdrop", m.backdrop); put("overview", m.overview)
                        put("genres", JSONArray(m.genres)); put("imdb", m.imdb)
                        put("runtime", m.runtime); put("isTv", m.isTv)
                        put("trailer", m.trailer)
                        put("popularity", if (m.popularity.isFinite()) m.popularity else 0.0)
                        put("originalTitle", m.originalTitle)
                        put("genreIds", JSONArray(m.genreIds))
                        put("originalLanguage", m.originalLanguage)
                    })
                }
            })
        }
        prefs(c).edit().putString("notif_items", arr.toString()).apply()
    }

    // خواندن-تغییر-نوشتن مرکز اعلان از Worker و رابط کاربری هم‌زمان نباید همدیگر را پاک کند
    @Synchronized
    fun markAllRead(c: Context) = saveItems(c, items(c).map { it.copy(read = true) })
    @Synchronized
    fun clear(c: Context) = saveItems(c, emptyList())

    @Synchronized
    private fun push(c: Context, title: String, body: String, movie: Movie?,
                     channel: String = CHANNEL, channelName: String = "علاقه‌مندی‌های فریم") {
        val now = System.currentTimeMillis()
        val id = lastNotifId.updateAndGet { prev -> maxOf(now, prev + 1) }
        val n = FrameNotification(id, title, body, now, movie, false)
        // داده اعلان قدیمی (مثلاً popularity غایب = NaN) نباید نوشتن را با JSONException بترکاند
        runCatching { saveItems(c, listOf(n) + items(c)) }
        if (!hasPermission(c)) return
        runCatching {
            val nm = c.getSystemService(Context.NOTIFICATION_SERVICE)
                as? NotificationManager ?: return
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(channel) == null) {
                nm.createNotificationChannel(NotificationChannel(
                    channel, channelName, NotificationManager.IMPORTANCE_DEFAULT))
            }
            val intent = Intent(c, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val pi = PendingIntent.getActivity(c, n.id.toInt(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notif = NotificationCompat.Builder(c, channel)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title).setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true).setContentIntent(pi).build()
            NotificationManagerCompat.from(c).notify(n.id.toInt(), notif)
        }
    }

    /** منطق تشخیص اعلان آپدیت (قابل تست): فقط نسخه جدیدتر و فقط یک بار برای هر نسخه. */
    fun shouldNotifyUpdate(notifiedVersion: String?, releaseVersion: String,
                           currentVersion: String): Boolean {
        val release = Api.normalizeVersion(releaseVersion)
        return Api.compareVersions(release, currentVersion) > 0 &&
            notifiedVersion?.let { Api.normalizeVersion(it) } != release
    }

    /**
     * هر مسیر تشخیص آپدیت (پاپ‌آپ ورود/بررسی دستی یا Worker) از اینجا رد می‌شود
     * تا هم ورودی مرکز اعلان ساخته شود هم نوتیفیکیشن سیستم؛ برای هر نسخه یک بار.
     * خروجی true یعنی همین الان اعلان ساخته شد.
     */
    @Synchronized
    fun notifyUpdate(c: Context, releaseVersion: String): Boolean = runCatching {
        val release = Api.normalizeVersion(releaseVersion)
        if (!shouldNotifyUpdate(Prefs.get(c, "notif_release"), release,
                BuildConfig.VERSION_NAME)) return@runCatching false
        push(c, "نسخه جدید فریم $release",
            "نسخه $release منتشر شد؛ از «فریم من» به‌روزرسانی کن.",
            null, UPDATE_CHANNEL, "به‌روزرسانی‌های فریم")
        Prefs.set(c, "notif_release", release)
        true
    }.getOrDefault(false)

    // ---------- چک دوره‌ای ----------
    private fun qualityRank(sources: List<Source>): Int = sources.maxOfOrNull {
        when {
            it.quality.contains("2160") -> 5
            it.quality.contains("1440") -> 4
            it.quality.contains("1080") -> 3
            it.quality.contains("720") -> 2
            it.quality.contains("480") -> 1
            else -> 0
        }
    } ?: 0

    /** منطق تشخیص (قابل تست): قسمت جدید یعنی فصل/قسمت جلوتر از خط مبنا */
    fun isNewEpisode(prevSeason: Int, prevEpisode: Int, season: Int, episode: Int) =
        season > prevSeason || (season == prevSeason && episode > prevEpisode)

    /** کیفیت بهتر یعنی رتبه بالاتر از خط مبنای ثبت‌شده (نه اولین چک) */
    fun isBetterQuality(prevRank: Int, newRank: Int) = prevRank in 0 until newRank

    private fun qualityLabel(rank: Int) =
        listOf("", "480p", "720p", "1080p", "1440p", "4K").getOrElse(rank) { "" }

    /** روی ترد پس‌زمینه صدا زده می‌شود (Worker). */
    fun check(c: Context) {
        // نسخه جدید برای همه (حتی مهمان و حتی با سوییچ علاقه‌مندی خاموش):
        // ریلیز گیت‌هاب با نسخه فعلی مقایسه می‌شود؛ برای هر نسخه فقط یک بار اعلان می‌آید.
        runCatching {
            Api.latestRelease("mahd3v/Frame")?.let { notifyUpdate(c, it.version) }
        }
        // اعلان علاقه‌مندی فقط با سوییچ روشن و برای کاربر ثبت‌نام‌شده
        if (!enabled(c) || !Account.isLoggedIn(c)) return
        val key = Prefs.tmdbKey(c)
        val state = runCatching { JSONObject(prefs(c).getString("notif_state", "{}")) }
            .getOrDefault(JSONObject())
        val favorites = Library.favorites(c)
        // خط مبنای اثرهایی که دیگر علاقه‌مندی نیستند نگه داشته نمی‌شود
        val favKeys = favorites.map { (if (it.isTv) "tv" else "movie") + it.id }.toSet()
        state.keys().asSequence().filter { it !in favKeys }.toList()
            .forEach { state.remove(it) }
        for (fav in favorites.take(20)) {
            val k = (if (fav.isTv) "tv" else "movie") + fav.id
            val prev = state.optJSONObject(k)
            var season = prev?.optInt("season", 0) ?: 0
            var episode = prev?.optInt("episode", 0) ?: 0
            // رتبه قدیمی ۴ یعنی 2160 بود؛ در مقیاس جدید ۵ است تا اعلان الکی نیاید
            var rank = when {
                prev == null -> -1
                prev.has("rank2") -> prev.optInt("rank2", -1)
                prev.optInt("rank", -1) == 4 -> 5
                else -> prev.optInt("rank", -1)
            }
            val first = prev == null
            var observed = false
            try {
                // جزئیات برای imdb و آخرین قسمت پخش‌شده
                val detail = if (fav.isTv) Api.tmdbTvDetail(key, fav).first
                             else Api.tmdbDetail(key, fav)
                if (fav.isTv) {
                    val last = Api.tmdbLastEpisode(key, fav)
                    if (last != null) {
                        val (s, e) = last
                        if (!first && isNewEpisode(season, episode, s, e)) {
                            push(c, "قسمت جدید ${fav.title}",
                                "فصل $s قسمت $e منتشر شد؛ از علاقه‌مندی‌هایت است.", detail)
                        }
                        season = s; episode = e; observed = true
                    }
                }
                // کیفیت بهتر: منبع‌های همان اثر (سریال: آخرین قسمت).
                // سریالی که فصلش معلوم نیست با منبع فیلم چک نمی‌شود؛ رتبه‌اش غلط می‌شد.
                if (detail.imdb.isNotBlank() && (!fav.isTv || season > 0)) {
                    val sources = if (fav.isTv)
                        Api.builtInStreams(detail.imdb, true, season, episode.coerceAtLeast(1))
                    else Api.builtInStreams(detail.imdb, false)
                    val newRank = qualityRank(sources)
                    if (!first && isBetterQuality(rank, newRank)) {
                        push(c, "کیفیت بهتر ${fav.title}",
                            "حالا با کیفیت ${qualityLabel(newRank)} هم هست" +
                                if (rank > 0) " (قبلاً ${qualityLabel(rank)} بود)." else ".",
                            detail)
                    }
                    if (newRank > 0) { rank = newRank; observed = true }
                }
            } catch (t: Throwable) {
                // خطای یک اثر نباید چک بقیه را متوقف کند؛ finally خط مبنا را ثبت می‌کند
                if (t is InterruptedException) Thread.currentThread().interrupt()
            } finally {
                // بعد از هر اثر ذخیره می‌شود: اگر اعلان رفت ولی چک کیفیت خطا داد یا
                // پروسه کشته شد، همان قسمت/کیفیت دوباره اعلان نمی‌شود. اولین چکی که
                // هیچ مشاهده‌ای نداشت خط مبنا نمی‌سازد تا اعلان الکی نیاید.
                if (!first || observed) {
                    state.put(k, JSONObject().apply {
                        put("season", season); put("episode", episode); put("rank2", rank)
                    })
                    prefs(c).edit().putString("notif_state", state.toString()).apply()
                }
            }
        }
        prefs(c).edit().putString("notif_state", state.toString()).apply()
    }
}

class FavCheckWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result =
        // خطای پیش‌بینی‌نشده با عقب‌نشینی WorkManager دوباره تلاش می‌شود، نه ۶ ساعت بعد
        runCatching { FavNotify.check(applicationContext) }
            .fold(onSuccess = { Result.success() }, onFailure = { Result.retry() })
}

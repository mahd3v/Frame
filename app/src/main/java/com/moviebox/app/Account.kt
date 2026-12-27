package com.moviebox.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/**
 * پنل کاربری فریم روی Supabase: ثبت‌نام/ورود با نام کاربری (ایمیل مصنوعی
 * username@frame.app)، پروفایل و همگام‌سازی علاقه‌مندی‌ها/ادامه تماشا در
 * جدول profiles با RLS. دیتابیس داخل اپ و ریپو نیست؛ اپ فقط آدرس پروژه،
 * کلید publishable پیش‌فرض داخل اپ است (با RLS امن است) و فقط توکن ورود نگه داشته می‌شود.
 * جدول و سیاست‌ها با فایل frame-supabase.sql در SQL Editor ساخته می‌شوند.
 */
object Account {
    const val DEFAULT_URL = "https://scnqbiytlodrsazuyuih.supabase.co"
    private const val DEFAULT_PUBLISHABLE_KEY = "sb_publishable_5z79A8cu1kj4vDxoa9rXVw_Sx5kpIlu"

    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS).build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val usernameRe = Regex("^[a-z0-9_]{3,20}$")

    fun url(c: Context) = Prefs.get(c, "supabase_url").trim().trimEnd('/').ifBlank { DEFAULT_URL }
    fun setUrl(c: Context, v: String) = Prefs.set(c, "supabase_url", v.trim().trimEnd('/'))
    fun anonKey(c: Context) = Prefs.get(c, "supabase_anon_key").trim().ifBlank { DEFAULT_PUBLISHABLE_KEY }
    fun setAnonKey(c: Context, v: String) = Prefs.set(c, "supabase_anon_key", v.trim())
    fun isConfigured(c: Context) = anonKey(c).isNotBlank()

    fun token(c: Context) = Prefs.get(c, "account_token")
    private fun refreshToken(c: Context) = Prefs.get(c, "account_refresh")
    fun uid(c: Context) = Prefs.get(c, "account_uid")
    fun isLoggedIn(c: Context) = token(c).isNotBlank() && uid(c).isNotBlank()
    fun username(c: Context) = Prefs.get(c, "account_username")
    fun name(c: Context) = Prefs.get(c, "account_name")
    fun avatar(c: Context) = Prefs.get(c, "account_avatar")
    fun email(c: Context): String {
        val saved = Prefs.get(c, "account_email").trim().lowercase()
        if (saved.isNotBlank() && !saved.endsWith("@frame.app")) return saved
        val recovery = Prefs.get(c, "recovery_email").trim().lowercase()
        return if (recovery.endsWith("@frame.app")) "" else recovery
    }

    private fun str(o: JSONObject?, k: String): String =
        if (o == null || o.isNull(k)) "" else o.optString(k)

    private fun saveSession(c: Context, obj: JSONObject) {
        // پاسخ ناقص نباید توکن/آی‌دی سالم قبلی را با مقدار خالی پاک کند
        str(obj, "access_token").ifBlank { null }
            ?.let { Prefs.set(c, "account_token", it) }
        str(obj, "refresh_token").ifBlank { null }?.let { Prefs.set(c, "account_refresh", it) }
        val user = obj.optJSONObject("user")
        if (user != null) {
            str(user, "id").ifBlank { null }?.let { Prefs.set(c, "account_uid", it) }
            str(user, "email").ifBlank { null }?.let { Prefs.set(c, "account_email", it.lowercase()) }
            val meta = user.optJSONObject("user_metadata")
            str(meta, "username").ifBlank { null }?.let { Prefs.set(c, "account_username", it) }
            str(meta, "display_name").ifBlank { null }?.let { Prefs.set(c, "account_name", it) }
        }
    }
    private fun saveProfile(c: Context, row: JSONObject) {
        Prefs.set(c, "account_username", str(row, "username"))
        Prefs.set(c, "account_name", str(row, "display_name"))
        Prefs.set(c, "account_avatar", str(row, "avatar"))
    }
    private fun clearSession(c: Context) {
        listOf("account_token", "account_refresh", "account_uid",
            "account_username", "account_name", "account_avatar", "account_email")
            .forEach { Prefs.set(c, it, "") }
    }

    // ---------- نظرات کاربران (جدول comments؛ SQL در frame-comments.sql) ----------
    data class Comment(val username: String, val body: String, val spoiler: Boolean,
                       val createdAt: String)

    @Volatile var lastCommentsError: String? = null
    private val commentsLock = Any()
    private val ratingLock = Any()
    private val refreshLock = Any()

    /** نظرات یک عنوان؛ null فقط یعنی جدول واقعاً نیست. خطای دیگر در lastCommentsError می‌آید. */
    fun fetchComments(c: Context, tmdbId: Int, mediaType: String): List<Comment>? =
        // خطای سراسری lastCommentsError با دو گرفتن هم‌زمان قاطی نمی‌شود
        synchronized(commentsLock) { fetchCommentsLocked(c, tmdbId, mediaType) }

    private fun fetchCommentsLocked(c: Context, tmdbId: Int, mediaType: String): List<Comment>? {
        lastCommentsError = null
        val r = request(c, "GET",
            "/rest/v1/comments?tmdb_id=eq.$tmdbId&media_type=eq.$mediaType" +
                "&select=username,body,spoiler,created_at&order=created_at.desc&limit=100", auth = true)
        if (!r.ok) {
            val raw = r.text.lowercase()
            if (r.code == 404 || "pgrst205" in raw || "could not find the table" in raw) return null
            lastCommentsError = if ("permission denied" in raw)
                "دسترسی جدول نظرات کامل نشده؛ فایل frame-comments-fix.sql را در Supabase اجرا کن"
            else errorOf(r)
            return emptyList()
        }
        val arr = r.arr ?: return null
        return (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let {
                Comment(str(it, "username"), str(it, "body"),
                    it.optBoolean("spoiler"), str(it, "created_at"))
            }
        }
    }

    /**
     * ثبت نظر برای همه؛ مهمان با نام دلخواه (پیش‌فرض «کاربر فریم») می‌فرستد.
     * اگر سرور نظرات هنوز نظر مهمان را قبول نکند، پیام فارسی واضح برمی‌گردد
     * و برنامه قفل نمی‌شود. null یعنی موفق.
     */
    fun postComment(c: Context, tmdbId: Int, mediaType: String,
                    body: String, spoiler: Boolean, guestName: String = ""): String? {
        if (body.isBlank()) return "نظر خالی ثبت نمی‌شود"
        if (body.trim().length > 2000) return "نظر خیلی طولانی است؛ کوتاه‌ترش کن"
        val logged = isLoggedIn(c)
        val payload = JSONObject()
            .put("tmdb_id", tmdbId).put("media_type", mediaType)
            .put("username", if (logged) username(c).ifBlank { name(c) }
                 else guestName.trim().take(40).ifBlank { "کاربر فریم" })
            .put("body", body.trim()).put("spoiler", spoiler)
        if (logged) payload.put("user_id", uid(c))
        else payload.put("user_id", JSONObject.NULL)
        val r = request(c, "POST", "/rest/v1/comments", payload, auth = logged)
        if (r.ok) return null
        if (!logged) return "نظر مهمان هنوز روی سرور فعال نشده؛ نظرت ثبت نشد، " +
            "ولی بقیه برنامه بدون ورود کار می‌کند."
        return errorOf(r)
    }

    // ---------- امتیاز کاربران (جدول ratings؛ SQL در frame-ratings.sql) ----------
    data class RatingState(val count: Int, val mine: Boolean, val error: String? = null)

    private val deviceLock = Any()

    /** شناسه ثابت همین دستگاه برای «هر دستگاه یک رأی»؛ ورود لازم نیست. */
    fun deviceId(c: Context): String = synchronized(deviceLock) {
        var id = Prefs.get(c, "device_id")
        if (id.isBlank()) {
            id = java.util.UUID.randomUUID().toString()
            Prefs.set(c, "device_id", id)
        }
        id
    }

    private fun ratingKey(movie: Movie) =
        (if (movie.isTv) "tv:" else "movie:") + movie.id

    private fun ratingError(r: Resp): String {
        val raw = r.text.lowercase()
        return if (r.code == 404 || "pgrst205" in raw || "could not find the table" in raw ||
            "permission denied" in raw)
            "بخش امتیاز هنوز روی سرور فعال نشده؛ فایل frame-ratings.sql را در Supabase اجرا کن"
        else errorOf(r)
    }

    /** تعداد رأی‌های یک عنوان و اینکه این دستگاه رأی داده یا نه. */
    fun fetchRating(c: Context, movie: Movie): RatingState =
        synchronized(ratingLock) { fetchRatingLocked(c, movie) }

    private fun fetchRatingLocked(c: Context, movie: Movie): RatingState {
        val key = java.net.URLEncoder.encode(ratingKey(movie), "UTF-8")
        val r = request(c, "GET",
            "/rest/v1/ratings?title_key=eq.$key&select=device_id&limit=10000", auth = true)
        if (!r.ok) return RatingState(0, false, ratingError(r))
        val arr = r.arr ?: return RatingState(0, false, ratingError(r))
        val me = deviceId(c)
        var mine = false
        for (i in 0 until arr.length())
            if (str(arr.optJSONObject(i), "device_id") == me) mine = true
        if (!mine && arr.length() >= 10000) {
            // رأی این دستگاه ممکن است بیرون از سقف فهرست باشد؛ جدا پرسیده می‌شود
            val ed = java.net.URLEncoder.encode(me, "UTF-8")
            val mineResp = request(c, "GET",
                "/rest/v1/ratings?title_key=eq.$key&device_id=eq.$ed&select=device_id&limit=1",
                auth = true)
            if (mineResp.ok) mine = (mineResp.arr?.length() ?: 0) > 0
        }
        return RatingState(arr.length(), mine)
    }

    /** رأی دادن؛ رأی دوباره یعنی برداشتن رأی. خروجی وضعیت تازه است. */
    fun toggleRating(c: Context, movie: Movie, currentlyMine: Boolean): RatingState =
        synchronized(ratingLock) { toggleRatingLocked(c, movie, currentlyMine) }

    private fun toggleRatingLocked(c: Context, movie: Movie, currentlyMine: Boolean): RatingState {
        val key = ratingKey(movie); val me = deviceId(c)
        val r = if (currentlyMine) {
            val ek = java.net.URLEncoder.encode(key, "UTF-8")
            val ed = java.net.URLEncoder.encode(me, "UTF-8")
            request(c, "DELETE", "/rest/v1/ratings?title_key=eq.$ek&device_id=eq.$ed", auth = true)
        } else {
            request(c, "POST", "/rest/v1/ratings",
                JSONObject().put("title_key", key).put("device_id", me), auth = true)
        }
        // حذفِ بدون ردیف برگشتی یعنی سیاست حذف روی سرور نیست و رأی برداشته نشده
        if (currentlyMine && r.ok && (r.arr?.length() ?: 0) == 0) {
            val cur = fetchRating(c, movie)
            return cur.copy(error =
                "برداشتن رأی روی سرور فعال نشده؛ فایل frame-ratings.sql را در Supabase اجرا کن")
        }
        // رأی تکراری (کلید یکتا) یعنی رأی از قبل هست؛ وضعیت را از سرور بخوان
        if (!r.ok && r.code != 409) {
            val cur = fetchRating(c, movie)
            return cur.copy(error = ratingError(r))
        }
        return fetchRating(c, movie)
    }

    /** ارسال لینک بازیابی رمز به ایمیل واقعی حساب. */
    fun recoverPassword(c: Context, email: String): String? {
        val e = email.trim().lowercase()
        if (!e.contains("@") || e.endsWith("@frame.app"))
            return "ایمیل واقعی حسابت را وارد کن"
        val r = request(c, "POST",
            "/auth/v1/recover?redirect_to=frame%3A%2F%2Freset-password",
            JSONObject().put("email", e))
        return if (r.ok) null else errorOf(r)
    }

    /** افزودن/تغییر ایمیل بازیابی برای کاربر واردشده. */
    fun setRecoveryEmail(c: Context, email: String): String? {
        val e = email.trim().lowercase()
        if (!e.contains("@") || e.endsWith("@frame.app")) return "ایمیل واقعی وارد کن"
        val r = request(c, "PUT",
            "/auth/v1/user?redirect_to=frame%3A%2F%2Femail-confirmed",
            JSONObject().put("email", e), auth = true)
        // تغییر ایمیل حساب یعنی ورود با username@frame.app دیگر کار نمی‌کند؛
        // ایمیل روی همین گوشی می‌ماند تا ورود بعدی با همان ایمیل هم ممکن باشد
        if (r.ok) Prefs.set(c, "recovery_email", e)
        return if (r.ok) null else errorOf(r)
    }

    /** تأیید ایمیل از دیپ‌لینک frame://email-confirmed: خود تأیید روی سرور
     *  هنگام کلیک روی لینک ایمیل انجام شده؛ اینجا نشست تازه ذخیره و ایمیل
     *  واقعی حساب به‌عنوان ایمیل بازیابی ثبت می‌شود. پیام نمایشی برمی‌گردد. */
    fun confirmEmailDeepLink(c: Context): String? {
        val errMsg = Prefs.get(c, "pending_email_error")
        if (errMsg.isNotBlank()) {
            Prefs.set(c, "pending_email_error", "")
            return "تأیید ایمیل انجام نشد: $errMsg"
        }
        if (Prefs.get(c, "pending_email_confirmed") != "1") return null
        val access = Prefs.get(c, "pending_email_access")
        val refresh = Prefs.get(c, "pending_email_refresh")
        listOf("pending_email_confirmed", "pending_email_access", "pending_email_refresh")
            .forEach { Prefs.set(c, it, "") }
        if (access.isNotBlank()) Prefs.set(c, "account_token", access)
        if (refresh.isNotBlank()) Prefs.set(c, "account_refresh", refresh)
        // ایمیل واقعی فعلی حساب را از سرور بگیر و ایمیل بازیابی را همان بگذار
        val r = request(c, "GET", "/auth/v1/user", auth = true)
        val email = str(r.obj, "email").lowercase()
        if (email.isNotBlank() && !email.endsWith("@frame.app"))
            Prefs.set(c, "recovery_email", email)
        val uidNew = str(r.obj, "id")
        if (uidNew.isNotBlank()) Prefs.set(c, "account_uid", uidNew)
        return "ایمیلت تأیید شد؛ از این به بعد لینک بازیابی رمز به همین ایمیل می‌آید"
    }

    /** گذاشتن رمز جدید با توکن لینک بازیابی. */
    fun resetPassword(c: Context, recoveryToken: String, newPassword: String): String? {
        if (newPassword.length < 6) return "رمز عبور حداقل ۶ حرف باشد"
        val key = anonKey(c)
        return try {
            val req = Request.Builder().url(url(c) + "/auth/v1/user")
                .header("apikey", key).header("Authorization", "Bearer $recoveryToken")
                .put(JSONObject().put("password", newPassword).toString().toRequestBody(jsonType))
                .build()
            http.newCall(req).execute().use { r ->
                if (r.isSuccessful) null else errorOf(Resp(r.code, r.body?.string().orEmpty()))
            }
        } catch (e: Exception) { "به Supabase وصل نشد؛ اینترنت را چک کن" }
    }

    fun logout(c: Context) {
        val app = c.applicationContext
        val tok = token(c); val key = anonKey(c); val base = url(c)
        clearSession(c)
        if (tok.isNotBlank() && key.isNotBlank()) Thread {
            runCatching {
                http.newCall(Request.Builder().url("$base/auth/v1/logout")
                    .header("apikey", key).header("Authorization", "Bearer $tok")
                    .post("{}".toRequestBody(jsonType)).build()).execute().close()
            }
        }.start()
    }

    private data class Resp(val code: Int, val text: String) {
        val ok get() = code in 200..299
        val obj: JSONObject? get() = runCatching { JSONObject(text) }.getOrNull()
        val arr: JSONArray? get() = runCatching { JSONArray(text) }.getOrNull()
    }

    /** درخواست به Supabase Auth/REST؛ روی 401 یک بار توکن را تازه می‌کند. */
    private fun request(c: Context, method: String, path: String, body: JSONObject? = null,
                        auth: Boolean = false, retryRefresh: Boolean = true): Resp {
        val key = anonKey(c)
        if (key.isBlank()) return Resp(0, "")
        return try {
            val b = Request.Builder().url(url(c) + path)
                .header("apikey", key)
                .header("User-Agent", "Frame/5.2 Android")
                .header("Accept", "application/json")
            when {
                auth && token(c).isNotBlank() -> b.header("Authorization", "Bearer ${token(c)}")
                key.startsWith("eyJ") -> b.header("Authorization", "Bearer $key") // anon قدیمی (JWT)
                // کلید publishable جدید JWT نیست؛ فقط هدر apikey می‌رود
            }
            if (path.startsWith("/rest/v1/") && method != "GET")
                b.header("Prefer", "return=representation")
            when (method) {
                "POST" -> b.post((body ?: JSONObject()).toString().toRequestBody(jsonType))
                "PATCH" -> b.patch((body ?: JSONObject()).toString().toRequestBody(jsonType))
                "PUT" -> b.put((body ?: JSONObject()).toString().toRequestBody(jsonType))
                "DELETE" -> b.delete()
            }
            http.newCall(b.build()).execute().use { r ->
                val resp = Resp(r.code, r.body?.string().orEmpty())
                if (resp.code == 401 && auth && retryRefresh && refreshSession(c) == null)
                    request(c, method, path, body, auth, retryRefresh = false)
                else resp
            }
        } catch (e: Exception) { Resp(-1, "") }
    }

    private fun errorOf(r: Resp): String {
        if (r.code == 0) return "اتصال حساب کاربری آماده نیست؛ اپ را به‌روزرسانی کن"
        if (r.code == -1) return "به Supabase وصل نشد؛ اینترنت را چک کن"
        val o = r.obj
        val raw = listOf("msg", "message", "error_description", "error", "hint")
            .firstNotNullOfOrNull { str(o, it).ifBlank { null } } ?: ""
        val low = raw.lowercase()
        return when {
            "invalid login credentials" in low -> "نام کاربری یا رمز عبور اشتباه است"
            "already registered" in low || "already exists" in low ->
                "این ایمیل قبلاً ثبت شده؛ وارد شو یا ایمیل دیگری بده"
            "database error" in low ->
                "این نام کاربری یا ایمیل قبلاً گرفته شده؛ دیگری انتخاب کن"
            "email not confirmed" in low ->
                "تأیید ایمیل در Supabase روشن است؛ در داشبورد Authentication > Providers > Email گزینه Confirm email را خاموش کن"
            "duplicate" in low || "unique" in low || "profiles_username" in low ->
                "این نام کاربری قبلاً گرفته شده؛ نام دیگری انتخاب کن"
            "password" in low && ("least" in low || "weak" in low || "short" in low) ->
                "رمز عبور کوتاه است؛ حداقل ۶ حرف بگذار"
            "rate limit" in low || r.code == 429 -> "تلاش‌ها زیاد شد؛ کمی صبر کن و دوباره امتحان کن"
            "permission denied" in low ->
                "دسترسی جدول نظرات کامل نشده؛ فایل frame-comments-fix.sql را در Supabase اجرا کن"
            r.code == 401 || r.code == 403 ->
                "دسترسی حساب کاربری رد شد؛ دوباره تلاش کن"
            "profiles" in low && ("relation" in low || "schema cache" in low || "does not exist" in low) ->
                "جدول profiles ساخته نشده؛ فایل frame-supabase.sql را در SQL Editor اجرا کن"
            r.code == 404 -> "پاسخ Supabase پیدا نشد (404)؛ SQL راه‌اندازی را اجرا کرده‌ای؟"
            raw.isNotBlank() -> raw
            else -> "Supabase جواب نداد (${r.code})"
        }
    }

    private fun refreshSession(c: Context): String? =
        // هم‌زمان دو رفرش با یک توکن چرخشی، دومی را باطل و کاربر را بیرون می‌انداخت
        synchronized(refreshLock) { refreshSessionLocked(c) }

    private fun refreshSessionLocked(c: Context): String? {
        val rt = refreshToken(c)
        if (rt.isBlank()) return "نشست تمام شده؛ دوباره وارد شو"
        val r = request(c, "POST", "/auth/v1/token?grant_type=refresh_token",
            JSONObject().put("refresh_token", rt))
        if (!r.ok || r.obj == null) {
            // فقط رد شدن واقعی توکن نشست را پاک می‌کند؛ قطعی اینترنت/خطای سرور نه
            if (r.code == 400 || r.code == 401) clearSession(c)
            return errorOf(r)
        }
        if (str(r.obj, "access_token").isBlank()) return "نشست تازه نیامد؛ دوباره تلاش کن"
        saveSession(c, r.obj!!)
        return null
    }

    private fun normalizeUsername(u: String) = u.trim().lowercase().removePrefix("@")
    private fun validate(username: String, password: String): String? = when {
        !usernameRe.matches(username) ->
            "نام کاربری باید ۳ تا ۲۰ حرف انگلیسی کوچک، عدد یا _ باشد"
        password.length < 6 -> "رمز عبور حداقل ۶ حرف باشد"
        else -> null
    }

    /** پروفایل را می‌خواند؛ اگر نبود (تریگر SQL نبوده) خودش می‌سازد. */
    private fun ensureProfile(c: Context, usernameRaw: String, displayName: String): String? {
        val id = uid(c)
        if (id.isBlank()) return "نشست کامل نشد؛ دوباره وارد شو"
        // نام کاربری خالی/نامعتبر نباید درج پروفایل را برای همیشه خراب کند
        val username = normalizeUsername(usernameRaw).takeIf { usernameRe.matches(it) }
            ?: ("user_" + id.replace("-", "").take(12))
        val get = request(c, "GET",
            "/rest/v1/profiles?id=eq.$id&select=id,username,display_name,avatar", auth = true)
        if (!get.ok) return errorOf(get)
        val row = get.arr?.optJSONObject(0)
        if (row != null) { saveProfile(c, row); return null }
        val ins = request(c, "POST", "/rest/v1/profiles", JSONObject()
            .put("id", id).put("username", username)
            .put("display_name", displayName.ifBlank { username }), auth = true)
        if (!ins.ok) return errorOf(ins)
        ins.arr?.optJSONObject(0)?.let { saveProfile(c, it) }
        return null
    }

    fun register(c: Context, usernameRaw: String, emailRaw: String,
                 password: String, name: String): String? {
        val username = normalizeUsername(usernameRaw)
        validate(username, password)?.let { return it }
        val email = emailRaw.trim().lowercase()
        if (!email.contains("@") || !email.substringAfter("@").contains(".") ||
            email.endsWith("@frame.app")) return "ایمیل واقعی را درست وارد کن"
        if (!isConfigured(c)) return errorOf(Resp(0, ""))
        // چک یکتا بودن نام کاربری قبل از ساخت حساب (اگر تابع SQL باشد)
        val avail = request(c, "POST", "/rest/v1/rpc/username_available",
            JSONObject().put("p_username", username))
        if (avail.ok && avail.text.trim() == "false")
            return "این نام کاربری قبلاً گرفته شده؛ نام دیگری انتخاب کن"
        val r = request(c, "POST", "/auth/v1/signup?redirect_to=frame%3A%2F%2Femail-confirmed", JSONObject()
            .put("email", email).put("password", password)
            .put("data", JSONObject().put("username", username)
                .put("display_name", name.trim().ifBlank { username })))
        if (!r.ok || r.obj == null) return errorOf(r)
        val obj = r.obj!!
        if (str(obj, "access_token").isBlank()) {
            val identities = obj.optJSONObject("user")?.optJSONArray("identities")
            return if (identities != null && identities.length() == 0)
                "این ایمیل قبلاً ثبت شده؛ وارد شو یا ایمیل دیگری بده"
            else "حساب ساخته شد؛ ایمیلت را برای تأیید چک کن و بعد وارد شو"
        }
        saveSession(c, obj)
        Prefs.set(c, "recovery_email", email)
        ensureProfile(c, username, name.trim())?.let { clearSession(c); return it }
        return null
    }

    private fun loginWithEmail(c: Context, email: String, password: String,
                               profileUsername: String): String? {
        val r = request(c, "POST", "/auth/v1/token?grant_type=password", JSONObject()
            .put("email", email).put("password", password))
        if (!r.ok || r.obj == null) return errorOf(r)
        if (str(r.obj, "access_token").isBlank()) return "نشست نیامد؛ دوباره تلاش کن"
        saveSession(c, r.obj!!)
        // ایمیل بازیابی حساب قبلی روی این حساب نماند؛ ورود با ایمیل واقعی آن را ثبت می‌کند
        Prefs.set(c, "recovery_email",
            if (email.endsWith("@frame.app")) "" else email)
        ensureProfile(c, profileUsername, profileUsername)?.let { return it }
        return null
    }

    fun login(c: Context, usernameRaw: String, password: String): String? {
        if (!isConfigured(c)) return errorOf(Resp(0, ""))
        val input = usernameRaw.trim().lowercase()
        // بعد از ثبت ایمیل بازیابی، ایمیل حساب عوض شده و ورود با خود ایمیل هم باید کار کند
        if (input.contains("@")) {
            if (!input.contains(".")) return "نام کاربری یا ایمیل را درست وارد کن"
            val prefix = input.substringBefore("@")
                .filter { it in 'a'..'z' || it in '0'..'9' || it == '_' }.take(20)
            return loginWithEmail(c, input, password, prefix)
        }
        val username = normalizeUsername(usernameRaw)
        if (!usernameRe.matches(username)) return "نام کاربری را درست وارد کن"
        // حساب‌های تازه با ایمیل واقعی ساخته می‌شوند؛ ایمیل از روی نام کاربری و رمز پیدا می‌شود
        val rpc = request(c, "POST", "/rest/v1/rpc/login_email_for_username",
            JSONObject().put("p_username", username).put("p_password", password))
        val found = if (rpc.ok) rpc.text.trim().trim('"') else ""
        if (found.contains("@")) return loginWithEmail(c, found, password, username)
        val err = loginWithEmail(c, "$username@frame.app", password, username)
        if (err == "نام کاربری یا رمز عبور اشتباه است") {
            val recovery = Prefs.get(c, "recovery_email").trim().lowercase()
            if (recovery.isNotBlank() && recovery != "$username@frame.app")
                return loginWithEmail(c, recovery, password, username)
        }
        return err
    }

    fun refreshProfile(c: Context): String? {
        if (!isLoggedIn(c)) return null
        val r = request(c, "GET",
            "/rest/v1/profiles?id=eq.${uid(c)}&select=id,username,display_name,avatar", auth = true)
        if (!r.ok) return errorOf(r)
        val row = r.arr?.optJSONObject(0)
            ?: return ensureProfile(c, username(c), name(c))
        saveProfile(c, row)
        return null
    }

    /** اطلاعات حساب را از سرور تازه می‌کند؛ ایمیل و نام کاربری فقط خواندنی‌اند. */
    fun refreshAccountInfo(c: Context): String? {
        if (!isLoggedIn(c)) return "اول وارد حسابت شو"
        val r = request(c, "GET", "/auth/v1/user", auth = true)
        if (!r.ok) return errorOf(r)
        val user = r.obj ?: return "اطلاعات حساب از سرور نیامد"
        str(user, "email").ifBlank { null }?.let {
            Prefs.set(c, "account_email", it.lowercase())
            if (!it.endsWith("@frame.app")) Prefs.set(c, "recovery_email", it.lowercase())
        }
        val meta = user.optJSONObject("user_metadata")
        str(meta, "username").ifBlank { null }?.let { Prefs.set(c, "account_username", it) }
        return refreshProfile(c)
    }

    private fun patchProfile(c: Context, body: JSONObject, retried: Boolean = false): String? {
        if (!isLoggedIn(c)) return "اول وارد حسابت شو"
        val r = request(c, "PATCH", "/rest/v1/profiles?id=eq.${uid(c)}", body, auth = true)
        if (!r.ok) return errorOf(r)
        val row = r.arr?.optJSONObject(0)
        if (row == null) {
            // ردیف پروفایل نیست؛ قبلاً موفقیت دروغین برمی‌گشت و اسم/عکس ذخیره نمی‌شد
            if (retried) return "پروفایل روی سرور پیدا نشد؛ یک بار خارج و وارد شو"
            ensureProfile(c, username(c), name(c))?.let { return it }
            return patchProfile(c, body, retried = true)
        }
        saveProfile(c, row)
        return null
    }
    fun updateName(c: Context, name: String): String? =
        if (name.isBlank()) "اسم نمایشی خالی نمی‌شود"
        else patchProfile(c, JSONObject().put("display_name", name.trim().take(60)))
    fun uploadAvatar(c: Context, dataUrl: String): String? =
        if (dataUrl.isBlank()) "عکس خوانده نشد"
        else patchProfile(c, JSONObject().put("avatar", dataUrl))

    /** فرم اطلاعات حساب: اسم نمایشی و عکس قابل ویرایش‌اند؛ ایمیل و نام کاربری نه. */
    fun updateAccountInfo(c: Context, name: String, avatarDataUrl: String?,
                          removeAvatar: Boolean): String? {
        if (name.isBlank()) return "اسم نمایشی خالی نمی‌شود"
        val body = JSONObject().put("display_name", name.trim().take(60))
        when {
            removeAvatar -> body.put("avatar", "")
            !avatarDataUrl.isNullOrBlank() -> body.put("avatar", avatarDataUrl)
        }
        return patchProfile(c, body)
    }

    // ---------- همگام‌سازی ----------
    private val syncLock = Any()
    private var syncing = false
    private var pendingSync = false
    private var lastSyncAt = 0L
    /** بعد از هر تغییر علاقه‌مندی/ادامه تماشا صدا زده می‌شود؛ بی‌صدا و در پس‌زمینه.
     *  ادامه تماشا هر چند ثانیه ذخیره می‌شود، پس سینک حداکثر هر ۳۰ ثانیه می‌رود؛
     *  تغییری که وسط سینک یا داخل پنجره ۳۰ ثانیه بیاید، در نوبت بعدی فرستاده می‌شود
     *  و مثل قبل تا تغییر بعدی روی گوشی نمی‌ماند. */
    fun syncSoon(c: Context) {
        if (!isLoggedIn(c) || !isConfigured(c)) return
        val app = c.applicationContext
        synchronized(syncLock) {
            if (syncing) { pendingSync = true; return }
            syncing = true
        }
        Thread {
            try {
                while (true) {
                    val waitMs = synchronized(syncLock) {
                        val wait = 30_000L - (System.currentTimeMillis() - lastSyncAt)
                        if (wait <= 0) {
                            lastSyncAt = System.currentTimeMillis()
                            pendingSync = false
                        }
                        wait
                    }
                    if (waitMs > 0) { Thread.sleep(waitMs); continue }
                    push(app)
                    val again = synchronized(syncLock) {
                        if (pendingSync) { pendingSync = false; true }
                        else { syncing = false; false }
                    }
                    if (!again) break
                }
            } catch (t: Throwable) {
                if (t is InterruptedException) Thread.currentThread().interrupt()
            } finally {
                synchronized(syncLock) { syncing = false }
            }
        }.start()
    }
    fun push(c: Context): String? = push(c, retried = false)

    private fun push(c: Context, retried: Boolean): String? {
        if (!isLoggedIn(c)) return null
        val r = request(c, "PATCH", "/rest/v1/profiles?id=eq.${uid(c)}", JSONObject()
            .put("favorites", Library.watchlistJson(c))
            .put("continue_watching", Library.continueJson(c)), auth = true)
        if (!r.ok) return errorOf(r)
        if ((r.arr?.length() ?: 0) == 0) { // پروفایل نبوده؛ بساز و یک بار دوباره بفرست
            if (retried) return "پروفایل روی سرور پیدا نشد؛ یک بار خارج و وارد شو"
            ensureProfile(c, username(c), name(c))?.let { return it }
            return push(c, retried = true)
        }
        return null
    }
    /** از Supabase می‌گیرد و با محلی ادغام می‌کند، بعد نتیجه ادغام را پس می‌فرستد. */
    fun pullAndMerge(c: Context): String? {
        if (!isLoggedIn(c)) return null
        val r = request(c, "GET",
            "/rest/v1/profiles?id=eq.${uid(c)}&select=favorites,continue_watching", auth = true)
        if (!r.ok) return errorOf(r)
        val row = r.arr?.optJSONObject(0)
        if (row != null) Library.mergeFromServer(c,
            row.optJSONArray("favorites") ?: JSONArray(),
            row.optJSONArray("continue_watching") ?: JSONArray())
        return push(c)
    }


    /** تأیید اتصال تلویزیون با کدی که روی صفحه تلویزیون نشان داده می‌شود. */
    fun approveTvPairing(c: Context, codeRaw: String): String? {
        if (!isLoggedIn(c)) return "اول وارد حسابت شو"
        val code = codeRaw.trim().uppercase().replace("-", "").replace(" ", "")
        if (code.length != 8) return "کد تلویزیون ۸ حرف است؛ دوباره چک کن"
        val r = request(c, "POST", "/rest/v1/rpc/tv_pair_approve",
            JSONObject().put("p_code", code), auth = true)
        if (!r.ok) return errorOf(r)
        return if (r.text.trim() == "true") null
               else "این کد پیدا نشد یا منقضی شده؛ روی تلویزیون کد تازه بگیر"
    }

    /** عکس انتخابی را کوچک و به data URL تبدیل می‌کند تا در پروفایل ذخیره شود. */
    fun avatarDataUrl(c: Context, uri: Uri): String? { return try {
        // اول ابعاد خوانده و عکس بزرگ نمونه‌برداری می‌شود؛ دیکد کامل عکس دوربین OOM می‌داد
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        c.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1024) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = c.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: return null
        // چرخش EXIF عکس دوربین اعمال می‌شود تا آواتار خوابیده ذخیره نشود
        val rotation = runCatching {
            c.contentResolver.openInputStream(uri)?.use { input ->
                when (android.media.ExifInterface(input).getAttributeInt(
                    android.media.ExifInterface.TAG_ORIENTATION,
                    android.media.ExifInterface.ORIENTATION_NORMAL)) {
                    android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        }.getOrDefault(0f)
        if (rotation != 0f) {
            val matrix = android.graphics.Matrix().apply { postRotate(rotation) }
            val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
            if (rotated !== bmp) bmp.recycle()
            bmp = rotated
        }
        val size = 256
        val side = minOf(bmp.width, bmp.height)
        if (side <= 0) { bmp.recycle(); return null }
        val square = Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
        val scaled = Bitmap.createScaledBitmap(square, size, size, true)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 80, out)
        if (scaled !== square) scaled.recycle()
        if (square !== bmp) square.recycle()
        bmp.recycle()
        "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    } catch (e: Exception) { null } }

    fun avatarBitmap(c: Context): Bitmap? {
        val a = avatar(c)
        if (!a.startsWith("data:image")) return null
        return runCatching {
            val bytes = Base64.decode(a.substringAfter("base64,"), Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }
}

@Composable
private fun AccountField(value: String, onChange: (String) -> Unit, label: String,
                         password: Boolean = false, ltr: Boolean = false,
                         enabled: Boolean = true) {
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), singleLine = true,
        enabled = enabled,
        // نام کاربری/ایمیل/کد تلویزیون لاتین‌اند؛ در چیدمان راست‌به‌چپ ترتیبشان به هم می‌ریخت
        textStyle = androidx.compose.ui.text.TextStyle(
            textDirection = if (ltr) androidx.compose.ui.text.style.TextDirection.Ltr
                else androidx.compose.ui.text.style.TextDirection.Content),
        label = { Text(label, fontFamily = Vazir) },
        visualTransformation = if (password) PasswordVisualTransformation()
            else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (password) KeyboardType.Password else KeyboardType.Text),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
            focusedLabelColor = Red, unfocusedLabelColor = Silver,
            focusedBorderColor = Red, unfocusedBorderColor = Color(0xFF3A3C44),
            focusedContainerColor = Card, unfocusedContainerColor = Card,
            disabledTextColor = Silver, disabledLabelColor = Color(0xFF777780),
            disabledBorderColor = Color(0xFF2B2D35), disabledContainerColor = Card))
}


private val SettingsCard = Color(0xFF101014)
private val SettingsBorder = Color(0xFF232329)
private val IconTileBg = Color(0xFF2A0D10)

@Composable
private fun SettingsIconTile(icon: ImageVector) {
    Box(Modifier.size(52.dp).clip(RoundedCornerShape(13.dp)).background(IconTileBg)
        .border(1.dp, Color(0xFF4A151B), RoundedCornerShape(13.dp)),
        contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color(0xFFFF3B47), modifier = Modifier.size(27.dp))
    }
}

@Composable
private fun SettingsRow(icon: ImageVector, title: String, subtitle: String,
                        value: String? = null, valueRed: Boolean = false,
                        trailing: @Composable (() -> Unit)? = null,
                        onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(SettingsCard)
        .border(1.dp, SettingsBorder, RoundedCornerShape(16.dp))
        .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
        .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically) {
        SettingsIconTile(icon)
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 16.sp)
            if (subtitle.isNotBlank()) Text(subtitle, color = Color(0xFF9A9AA3),
                fontFamily = Vazir, fontSize = 12.sp)
        }
        if (trailing != null) trailing()
        else {
            if (!value.isNullOrBlank()) Text(value,
                color = if (valueRed) Color(0xFFFF3B47) else Color(0xFFC9C9CF),
                fontFamily = Vazir, fontSize = 14.sp,
                fontWeight = if (valueRed) FontWeight.Bold else FontWeight.Normal)
            Spacer(Modifier.width(5.dp))
            Icon(Icons.Filled.ChevronLeft, null, tint = Color(0xFF8E8E96),
                modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun SettingsSection(title: String) {
    Text(title, color = Color(0xFF8E8E96), fontFamily = Vazir,
        fontWeight = FontWeight.Bold, fontSize = 13.sp,
        modifier = Modifier.padding(top = 20.dp, bottom = 9.dp))
}

@Composable
private fun ChoiceDialog(title: String, options: List<Pair<String, String>>,
                         selected: String, onDismiss: () -> Unit,
                         onPick: (String) -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, containerColor = Color(0xFF141418),
        shape = RoundedCornerShape(20.dp),
        title = { Text(title, color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { (v, label) ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
                        .background(if (v == selected) Color(0xFF2A0D10) else SettingsCard)
                        .border(1.dp, if (v == selected) Red else SettingsBorder, RoundedCornerShape(13.dp))
                        .clickable { onPick(v); onDismiss() }
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(label, color = Color.White, fontFamily = Vazir,
                            fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        if (v == selected) Icon(Icons.Filled.CheckCircle, null,
                            tint = Red, modifier = Modifier.size(22.dp))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) {
            Text("بستن", color = Silver, fontFamily = Vazir) } })
}

@Composable
fun MyFrameScreen(updateMsg: String?, checkUpdate: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var loggedIn by remember { mutableStateOf(Account.isLoggedIn(ctx)) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var registerMode by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var regEmail by remember { mutableStateOf("") }
    var showForgot by remember { mutableStateOf(false) }
    var forgotEmail by remember { mutableStateOf("") }
    var resetToken by remember { mutableStateOf(Prefs.get(ctx, "pending_reset_token")) }
    // برگشت از لینک تأیید ایمیل: نتیجه داخل اپ نشان داده می‌شود
    LaunchedEffect(Unit) {
        val m = withContext(Dispatchers.IO) { Account.confirmEmailDeepLink(ctx) }
        if (m != null) { msg = m; loggedIn = Account.isLoggedIn(ctx) }
    }
    var newPassword by remember { mutableStateOf("") }
    var profileName by remember { mutableStateOf(Account.name(ctx)) }
    var avatarBmp by remember { mutableStateOf(Account.avatarBitmap(ctx)) }
    var showAccountInfo by remember { mutableStateOf(false) }
    var accountEmail by remember { mutableStateOf(Account.email(ctx)) }
    var editAvatarBmp by remember { mutableStateOf(Account.avatarBitmap(ctx)) }
    var pendingAvatarData by remember { mutableStateOf<String?>(null) }
    var removeAvatar by remember { mutableStateOf(false) }

    fun runAuth() {
        if (busy) return
        busy = true; msg = null
        scope.launch {
            val err = withContext(Dispatchers.IO) {
                if (registerMode) Account.register(ctx, username, regEmail, password, displayName)
                else Account.login(ctx, username, password)
            }
            if (err != null) { msg = err; busy = false; return@launch }
            withContext(Dispatchers.IO) { Account.pullAndMerge(ctx) }
            loggedIn = true
            profileName = Account.name(ctx)
            avatarBmp = Account.avatarBitmap(ctx)
            msg = "خوش آمدی ${Account.name(ctx)}"
            busy = false
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true; msg = null
        scope.launch {
            val err = withContext(Dispatchers.IO) {
                val data = Account.avatarDataUrl(ctx, uri)
                if (data == null) "عکس خوانده نشد" else Account.uploadAvatar(ctx, data)
            }
            msg = err ?: "عکس پروفایل ذخیره شد"
            avatarBmp = Account.avatarBitmap(ctx)
            busy = false
        }
    }

    val accountPhotoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true; msg = null
        scope.launch {
            val data = withContext(Dispatchers.IO) { Account.avatarDataUrl(ctx, uri) }
            if (data == null) msg = "عکس خوانده نشد"
            else {
                pendingAvatarData = data
                removeAvatar = false
                editAvatarBmp = runCatching {
                    val bytes = android.util.Base64.decode(
                        data.substringAfter("base64,"), android.util.Base64.DEFAULT)
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }.getOrNull()
            }
            busy = false
        }
    }

    fun openAccountInfo() {
        profileName = Account.name(ctx)
        accountEmail = Account.email(ctx)
        editAvatarBmp = Account.avatarBitmap(ctx)
        pendingAvatarData = null
        removeAvatar = false
        showAccountInfo = true
        scope.launch {
            val err = withContext(Dispatchers.IO) { Account.refreshAccountInfo(ctx) }
            if (err == null) {
                profileName = Account.name(ctx)
                accountEmail = Account.email(ctx)
                if (pendingAvatarData == null && !removeAvatar)
                    editAvatarBmp = Account.avatarBitmap(ctx)
                avatarBmp = Account.avatarBitmap(ctx)
            }
        }
    }

    var defQuality by remember { mutableStateOf(Prefs.defaultQuality(ctx)) }
    var defSub by remember { mutableStateOf(Prefs.defaultSubtitle(ctx)) }
    var wifiOnly by remember { mutableStateOf(Prefs.wifiOnlyDownload(ctx)) }
    var torrentOn by remember { mutableStateOf(Prefs.torrentEnabled(ctx)) }
    var notifFav by remember { mutableStateOf(FavNotify.enabled(ctx)) }
    var aiVpnOn by remember { mutableStateOf(Prefs.aiVpnPending(ctx)) }
    val notifPerm = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()) { }
    var cacheMb by remember { mutableStateOf(FrameCache.cacheSize(ctx) / 1048576) }
    var confirmClearCache by remember { mutableStateOf(false) }
    var confirmDeleteDownloads by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSubDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showTvPair by remember { mutableStateOf(false) }
    var showAiKey by remember { mutableStateOf(false) }
    var showTaste by remember { mutableStateOf(false) }
    var aiKeyInput by remember { mutableStateOf(Prefs.aiKey(ctx)) }
    var tvCode by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 14.dp)) {
        // هدر مثل ماکاپ: «تنظیمات» راست، لوگوی فریم چپ
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.ChevronRight, null, tint = Color.White, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(4.dp))
            Text("تنظیمات", color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 25.sp)
            Spacer(Modifier.weight(1f))
            Text("فریم", color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 19.sp)
            Spacer(Modifier.width(7.dp))
            Text("F", color = Red, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 27.sp)
        }
        Spacer(Modifier.height(18.dp))

        if (!loggedIn) {
            // کارت پروفایل مهمان مثل ماکاپ
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(SettingsCard)
                .border(1.dp, SettingsBorder, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(58.dp).clip(CircleShape)
                    .background(Brush.radialGradient(listOf(Color(0xFFFF2B35), Color(0xFF7A0D13)))),
                    contentAlignment = Alignment.Center) {
                    Text("F", color = Color.White, fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 30.sp)
                }
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text("مهمان فریم", color = Color.White, fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("ورود فقط برای همگام‌سازی بین دستگاه‌هاست", color = Color(0xFF9A9AA3),
                        fontFamily = Vazir, fontSize = 12.sp)
                }
                Icon(Icons.Filled.ChevronLeft, null, tint = Color(0xFF8E8E96),
                    modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { registerMode = false }, Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(13.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (!registerMode) Red else SettingsCard)) {
                    Text("ورود", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold)
                }
                Button(onClick = { registerMode = true }, Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(13.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (registerMode) Red else SettingsCard)) {
                    Text("ثبت‌نام", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(12.dp))
            if (registerMode) {
                AccountField(displayName, { displayName = it }, "اسم نمایشی")
                Spacer(Modifier.height(10.dp))
            }
            AccountField(username, { username = it },
                if (registerMode) "نام کاربری (انگلیسی)" else "نام کاربری یا ایمیل", ltr = true)
            if (registerMode) {
                Spacer(Modifier.height(10.dp))
                AccountField(regEmail, { regEmail = it }, "ایمیل", ltr = true)
            }
            Spacer(Modifier.height(10.dp))
            AccountField(password, { password = it }, "رمز عبور", password = true)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { runAuth() }, Modifier.fillMaxWidth().height(54.dp),
                enabled = !busy, shape = RoundedCornerShape(13.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Red)) {
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White)
                else Text(if (registerMode) "ساختن حساب" else "ورود به حساب",
                    color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            if (!registerMode) TextButton(onClick = { showForgot = true }) {
                Text("رمز را فراموش کردم", color = Color(0xFFFF3B47), fontFamily = Vazir)
            }
        } else {
            // کارت پروفایل مثل ماکاپ
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(SettingsCard)
                .border(1.dp, SettingsBorder, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(58.dp).clip(CircleShape)
                    .background(Brush.radialGradient(listOf(Color(0xFFFF2B35), Color(0xFF7A0D13))))
                    .clickable { if (!busy) photoPicker.launch("image/*") },
                    contentAlignment = Alignment.Center) {
                    val b = avatarBmp
                    if (b != null) Image(b.asImageBitmap(), "عکس پروفایل",
                        Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Text("F", color = Color.White, fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 30.sp)
                    Box(Modifier.align(Alignment.BottomEnd).size(21.dp).clip(CircleShape)
                        .background(Red).border(2.dp, SettingsCard, CircleShape),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.PhotoCamera, null, tint = Color.White, modifier = Modifier.size(12.dp))
                    }
                }
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text(Account.name(ctx).ifBlank { Account.username(ctx) }, color = Color.White,
                        fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("@${Account.username(ctx)}", color = Color(0xFF9A9AA3),
                        fontFamily = Vazir, fontSize = 13.sp)
                }
                Box(Modifier.clip(RoundedCornerShape(8.dp)).background(IconTileBg)
                    .border(1.dp, Color(0xFF6E1A22), RoundedCornerShape(8.dp))
                    .clickable { openAccountInfo() }
                    .padding(horizontal = 9.dp, vertical = 4.dp)) {
                    Text("حساب من", color = Color(0xFFFF3B47), fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
                Spacer(Modifier.width(7.dp))
                Icon(Icons.Filled.ChevronLeft, null, tint = Color(0xFF8E8E96),
                    modifier = Modifier.size(22.dp).clickable { openAccountInfo() })
            }
            Spacer(Modifier.height(10.dp))
            SettingsRow(Icons.Filled.Sync, "همگام‌سازی حساب",
                if (busy) "در حال انجام…" else "علاقه‌مندی و ادامه تماشا روی سرور ذخیره می‌شود",
                onClick = {
                    if (!busy) { busy = true; msg = null
                        scope.launch {
                            msg = withContext(Dispatchers.IO) { Account.pullAndMerge(ctx) }
                                ?: "همگام‌سازی انجام شد"
                            busy = false
                        } }
                })
            Spacer(Modifier.height(10.dp))
            SettingsRow(Icons.Filled.Tv, "اتصال تلویزیون",
                "کد روی صفحه فریم تلویزیون را وارد کن تا با حسابت وارد شود",
                onClick = { showTvPair = true })
        }

        msg?.let {
            Text(it, color = if (it.contains("شد") || it.contains("خوش")) Color(0xFF8FE388) else Color(0xFFFF8A8A),
                fontFamily = Vazir, modifier = Modifier.padding(top = 12.dp))
        }

        SettingsSection("پخش و دانلود")
        val qualityLabel = when (defQuality) {
            "480" -> "480p"; "720" -> "720p"; "1080" -> "1080p"; "2160" -> "4K"
            else -> "خودکار"
        }
        SettingsRow(Icons.Filled.Movie, "کیفیت پیش‌فرض پخش",
            if (defQuality == "1080") "1080p (Full HD)" else "کیفیت انتخابی برای پخش آنلاین",
            value = qualityLabel, valueRed = true,
            onClick = { showQualityDialog = true })
        Spacer(Modifier.height(10.dp))
        SettingsRow(Icons.Filled.Subtitles, "زیرنویس پیش‌فرض",
            when (defSub) { "en" -> "انگلیسی"; "off" -> "خاموش"; else -> "فارسی" },
            value = when (defSub) { "en" -> "انگلیسی"; "off" -> "خاموش"; else -> "فارسی" },
            onClick = { showSubDialog = true })
        Spacer(Modifier.height(10.dp))
        SettingsRow(Icons.Filled.Wifi, "دانلود فقط با وای‌فای",
            "در حالت فعال، دانلود فقط با وای‌فای انجام می‌شود",
            trailing = {
                Switch(checked = wifiOnly, onCheckedChange = {
                    wifiOnly = it; Prefs.set(ctx, "wifi_only", if (it) "1" else "0")
                }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White,
                    checkedTrackColor = Red, uncheckedThumbColor = Color.White,
                    uncheckedTrackColor = Color(0xFF3A3A42), uncheckedBorderColor = Color.Transparent))
            })

        Spacer(Modifier.height(10.dp))
        SettingsRow(Icons.Filled.CloudDownload, "منابع تورنت",
            "در حالت عادی فقط منابع ایرانی مستقیم نمایش داده می‌شوند",
            trailing = {
                Switch(checked = torrentOn, onCheckedChange = {
                    torrentOn = it; Prefs.set(ctx, "torrent_enabled", if (it) "1" else "0")
                }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White,
                    checkedTrackColor = Red, uncheckedThumbColor = Color.White,
                    uncheckedTrackColor = Color(0xFF3A3A42), uncheckedBorderColor = Color.Transparent))
            })
        Spacer(Modifier.height(10.dp))
        SettingsRow(Icons.Filled.Notifications, "اعلان علاقه‌مندی‌ها",
            "قسمت جدید یا کیفیت بهتر علاقه‌مندی‌هایت را خبر می‌دهد",
            trailing = {
                Switch(checked = notifFav, onCheckedChange = {
                    notifFav = it; FavNotify.setEnabled(ctx, it)
                    if (it && !FavNotify.hasPermission(ctx) &&
                        android.os.Build.VERSION.SDK_INT >= 33)
                        notifPerm.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White,
                    checkedTrackColor = Red, uncheckedThumbColor = Color.White,
                    uncheckedTrackColor = Color(0xFF3A3A42), uncheckedBorderColor = Color.Transparent))
            })

        SettingsSection("هوش مصنوعی")
        SettingsRow(Icons.Filled.AutoAwesome, "فعال‌سازی بخش‌های هوش مصنوعی",
            "جست‌وجوی هوشمند و پیشنهادهای هوش مصنوعی؛ این بخش مستلزم استفاده از VPN می‌باشد و بعد از یک بار باز و بسته شدن برنامه اعمال می‌شود",
            trailing = {
                Switch(checked = aiVpnOn, onCheckedChange = {
                    aiVpnOn = it
                    Prefs.setAiVpnPending(ctx, it)
                    Prefs.setAiEnabled(ctx, it)
                    msg = if (it) "برنامه را یک بار ببند و دوباره باز کن تا بخش‌های هوش مصنوعی فعال شوند"
                          else "برنامه را یک بار ببند و دوباره باز کن تا بخش‌های هوش مصنوعی برداشته شوند"
                }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White,
                    checkedTrackColor = Red, uncheckedThumbColor = Color.White,
                    uncheckedTrackColor = Color(0xFF3A3A42), uncheckedBorderColor = Color.Transparent))
            })
        if (Prefs.aiFeaturesActive(ctx)) {
        Spacer(Modifier.height(10.dp))
        SettingsRow(Icons.Filled.Favorite, "سلیقه و هوش مصنوعی",
            if (Prefs.aiEnabled(ctx))
                "روشن است؛ پیشنهادهای خانه بر اساس سلیقه‌ات چیده می‌شود"
            else "خاموش است؛ روشنش کن تا پیشنهاد شخصی بگیری",
            value = if (Prefs.aiEnabled(ctx)) "روشن" else "خاموش",
            valueRed = Prefs.aiEnabled(ctx),
            onClick = { showTaste = true })
        Spacer(Modifier.height(10.dp))
        SettingsRow(Icons.Filled.AutoAwesome, "کلید هوش مصنوعی (اختیاری)",
            if (Prefs.aiKey(ctx).isBlank())
                "بدون کلید هم جستجوی هوشمند و پیشنهادها کار می‌کنند؛ کلید Groq فهم درخواست و خلاصه را بهتر می‌کند"
            else "کلید ذخیره شده است؛ برای تغییر یا حذف بزن",
            value = if (Prefs.aiKey(ctx).isBlank()) "ندارد" else "فعال",
            valueRed = Prefs.aiKey(ctx).isNotBlank(),
            onClick = { aiKeyInput = Prefs.aiKey(ctx); showAiKey = true })
        }

        SettingsSection("حافظه")
        SettingsRow(Icons.Filled.Download, "پاک کردن کش",
            "پوسترها و داده‌های موقت دوباره گرفته می‌شوند",
            value = "$cacheMb مگابایت",
            onClick = { confirmClearCache = true })
        Spacer(Modifier.height(10.dp))
        SettingsRow(Icons.Filled.Delete, "حذف فایل‌های دانلودشده",
            "همه فیلم‌ها و قسمت‌های دانلودشده حذف می‌شوند",
            value = "${Library.downloads(ctx).size} فایل",
            onClick = { confirmDeleteDownloads = true })

        SettingsSection("درباره و به‌روزرسانی")
        SettingsRow(Icons.Filled.Info, "درباره فریم", "نسخه ${BuildConfig.VERSION_NAME}",
            onClick = { showAboutDialog = true })
        Spacer(Modifier.height(10.dp))
        SettingsRow(Icons.Filled.Refresh, "بررسی به‌روزرسانی",
            "آخرین نسخه پایدار فریم",
            trailing = {
                Box(Modifier.size(9.dp).clip(CircleShape).background(Red))
                Spacer(Modifier.width(7.dp))
                Icon(Icons.Filled.ChevronLeft, null, tint = Color(0xFF8E8E96),
                    modifier = Modifier.size(22.dp))
            },
            onClick = checkUpdate)

        if (loggedIn) {
            Spacer(Modifier.height(10.dp))
            SettingsRow(Icons.Filled.Logout, "خروج از حساب", "از حساب کاربری خارج می‌شوی",
                onClick = {
                    Account.logout(ctx); loggedIn = false; avatarBmp = null
                    msg = "از حساب خارج شدی"
                })
        }
        Spacer(Modifier.height(22.dp))
    }

    if (showQualityDialog) ChoiceDialog("کیفیت پیش‌فرض پخش",
        listOf("auto" to "خودکار (بهترین)", "480" to "480p", "720" to "720p",
            "1080" to "1080p (Full HD)", "2160" to "4K"),
        defQuality, onDismiss = { showQualityDialog = false }) {
        defQuality = it; Prefs.set(ctx, "def_quality", it)
    }
    if (showSubDialog) ChoiceDialog("زیرنویس پیش‌فرض",
        listOf("fa" to "فارسی", "en" to "انگلیسی", "off" to "خاموش"),
        defSub, onDismiss = { showSubDialog = false }) {
        defSub = it; Prefs.set(ctx, "def_subtitle", it)
    }

    if (showTaste) { TasteSettingsScreen { showTaste = false }; return }

    if (showAiKey) {
        AlertDialog(onDismissRequest = { showAiKey = false },
            containerColor = Color(0xFF141418),
            title = { Text("کلید هوش مصنوعی (اختیاری)", color = Color.White,
                fontFamily = Vazir, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("کلید Groq خودت را وارد کن؛ فقط روی همین گوشی ذخیره می‌شود. " +
                        "بدون کلید هم قابلیت‌های هوشمند با داده TMDB کار می‌کنند.",
                        color = Silver, fontFamily = Vazir, fontSize = 14.sp, lineHeight = 23.sp)
                    Spacer(Modifier.height(12.dp))
                    AccountField(aiKeyInput, { aiKeyInput = it }, "کلید Groq", password = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    Prefs.set(ctx, "ai_key", aiKeyInput.trim())
                    showAiKey = false
                    msg = if (aiKeyInput.isBlank()) "کلید هوش مصنوعی حذف شد" else "کلید هوش مصنوعی ذخیره شد"
                }, colors = ButtonDefaults.buttonColors(containerColor = Red)) {
                    Text("ذخیره", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAiKey = false }) {
                    Text("لغو", color = Silver, fontFamily = Vazir)
                }
            })
    }

    if (showTvPair) {
        AlertDialog(onDismissRequest = { showTvPair = false },
            containerColor = Color(0xFF141418),
            title = { Text("اتصال تلویزیون", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("کد ۸حرفی روی صفحه تلویزیون را اینجا وارد کن:",
                        color = Silver, fontFamily = Vazir, fontSize = 14.sp)
                    Spacer(Modifier.height(12.dp))
                    AccountField(tvCode, { tvCode = it.uppercase().take(9) }, "کد تلویزیون", ltr = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (!busy) { busy = true; msg = null
                        scope.launch {
                            val err = withContext(Dispatchers.IO) { Account.approveTvPairing(ctx, tvCode) }
                            msg = err ?: "تلویزیون به حسابت وصل شد"
                            if (err == null) { showTvPair = false; tvCode = "" }
                            busy = false
                        } }
                }, colors = ButtonDefaults.buttonColors(containerColor = Red)) {
                    Text("تأیید اتصال", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showTvPair = false }) {
                    Text("لغو", color = Silver, fontFamily = Vazir)
                }
            })
    }

    if (showAccountInfo) {
        AlertDialog(onDismissRequest = { if (!busy) showAccountInfo = false },
            containerColor = Color(0xFF141418), shape = RoundedCornerShape(20.dp),
            title = { Text("اطلاعات حساب", color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(72.dp).clip(CircleShape)
                            .background(Brush.radialGradient(
                                listOf(Color(0xFFFF2B35), Color(0xFF7A0D13)))),
                            contentAlignment = Alignment.Center) {
                            val b = editAvatarBmp
                            if (b != null && !removeAvatar) Image(b.asImageBitmap(), "عکس پروفایل",
                                Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            else Text("F", color = Color.White, fontFamily = Vazir,
                                fontWeight = FontWeight.Bold, fontSize = 34.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            TextButton(onClick = { if (!busy) accountPhotoPicker.launch("image/*") }) {
                                Text("تغییر عکس", color = Color(0xFFFF3B47), fontFamily = Vazir,
                                    fontWeight = FontWeight.Bold)
                            }
                            if (editAvatarBmp != null && !removeAvatar) TextButton(onClick = {
                                removeAvatar = true; pendingAvatarData = null
                            }) {
                                Text("حذف عکس", color = Silver, fontFamily = Vazir)
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    AccountField(profileName, { profileName = it }, "اسم نمایشی")
                    Spacer(Modifier.height(10.dp))
                    AccountField(Account.username(ctx), {}, "نام کاربری",
                        ltr = true, enabled = false)
                    Spacer(Modifier.height(10.dp))
                    AccountField(accountEmail.ifBlank { "ایمیل واقعی ثبت نشده" }, {}, "ایمیل",
                        ltr = true, enabled = false)
                    Spacer(Modifier.height(12.dp))
                    Text("لیست تماشا: ${Library.watchlist(ctx).size}  •  علاقه‌مندی‌ها: ${Library.heartFavorites(ctx).size}  •  مشاهده‌ها: ${Library.continueList(ctx).size}",
                        color = Silver, fontFamily = Vazir, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    Text("نام کاربری و ایمیل قابل تغییر نیستند.",
                        color = Color(0xFF8E8E96), fontFamily = Vazir, fontSize = 12.sp)
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (!busy) { busy = true; msg = null
                        scope.launch {
                            val err = withContext(Dispatchers.IO) {
                                Account.updateAccountInfo(ctx, profileName,
                                    pendingAvatarData, removeAvatar)
                            }
                            busy = false
                            if (err == null) {
                                showAccountInfo = false
                                profileName = Account.name(ctx)
                                avatarBmp = Account.avatarBitmap(ctx)
                                msg = "اطلاعات حساب ذخیره شد"
                            } else msg = err
                        } }
                }, enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = Red),
                    shape = RoundedCornerShape(12.dp)) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White)
                    else Text("ذخیره", color = Color.White, fontFamily = Vazir,
                        fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { if (!busy) showAccountInfo = false }) {
                Text("انصراف", color = Silver, fontFamily = Vazir) } })
    }
    if (showAboutDialog) {
        AlertDialog(onDismissRequest = { showAboutDialog = false },
            containerColor = Color(0xFF141418), shape = RoundedCornerShape(20.dp),
            title = { Text("درباره فریم", color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold) },
            text = { Column {
                Text("فریم نسخه ۵٫۰", color = Silver, fontFamily = Vazir)
                Spacer(Modifier.height(6.dp))
                Text("کاتالوگ فیلم و سریال با پوستر و توضیحات، پخش مستقیم و تورنت و زیرنویس فارسی؛ همه امکانات رایگان است.",
                    color = Color.Gray, fontFamily = Vazir, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Text("منبع‌ها: کاتالوگ TMDB/YTS، منبع‌های داخلی پخش مستقیم و تورنت، زیرنویس OpenSubtitles.",
                    color = Color.Gray, fontFamily = Vazir, fontSize = 12.sp)
            } },
            confirmButton = {
                Button(onClick = { showAboutDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = Red),
                    shape = RoundedCornerShape(12.dp)) {
                    Text("باشه", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold)
                }
            })
    }
    if (confirmClearCache) {
        AlertDialog(onDismissRequest = { confirmClearCache = false },
            containerColor = Color(0xFF141418), shape = RoundedCornerShape(20.dp),
            title = { Text("پاک کردن کش؟", color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold) },
            text = { Text("پوسترها و داده‌های ذخیره‌شده پاک می‌شوند و دوباره گرفته می‌شوند. دانلودها و حساب کاربری دست نمی‌خورند.",
                color = Silver, fontFamily = Vazir) },
            confirmButton = {
                Button(onClick = {
                    confirmClearCache = false
                    scope.launch {
                        val freed = withContext(Dispatchers.IO) { FrameCache.clearAll(ctx) }
                        cacheMb = 0
                        msg = "کش پاک شد (${freed / 1048576} مگابایت آزاد شد)"
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = Red),
                    shape = RoundedCornerShape(12.dp)) {
                    Text("پاک کن", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { confirmClearCache = false }) {
                Text("انصراف", color = Silver, fontFamily = Vazir) } })
    }
    if (confirmDeleteDownloads) {
        AlertDialog(onDismissRequest = { confirmDeleteDownloads = false },
            containerColor = Color(0xFF141418), shape = RoundedCornerShape(20.dp),
            title = { Text("حذف همه دانلودها؟", color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold) },
            text = { Text("همه فیلم‌ها و قسمت‌های دانلودشده از گوشی حذف می‌شوند و قابل برگشت نیست.",
                color = Silver, fontFamily = Vazir) },
            confirmButton = {
                Button(onClick = {
                    confirmDeleteDownloads = false
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            TorrentStream.stop()
                            Library.downloads(ctx).forEach { e ->
                                if (e.filePath.isNotBlank())
                                    runCatching { java.io.File(e.filePath).delete() }
                                Library.removeDownload(ctx, e)
                            }
                            runCatching { java.io.File(ctx.filesDir, "downloads")
                                .listFiles()?.forEach { it.delete() } }
                        }
                        msg = "همه دانلودها حذف شد"
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = Red),
                    shape = RoundedCornerShape(12.dp)) {
                    Text("حذف کن", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteDownloads = false }) {
                Text("انصراف", color = Silver, fontFamily = Vazir) } })
    }

    if (showForgot) {
        AlertDialog(onDismissRequest = { showForgot = false }, containerColor = Color(0xFF141418),
            shape = RoundedCornerShape(20.dp),
            title = { Text("بازیابی رمز", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold) },
            text = { Column {
                Text("ایمیلی را که با آن ثبت‌نام کردی وارد کن تا لینک بازیابی برایت ارسال شود.",
                    color = Silver, fontFamily = Vazir)
                Spacer(Modifier.height(10.dp))
                AccountField(forgotEmail, { forgotEmail = it }, "ایمیل", ltr = true)
            } },
            confirmButton = { Button(onClick = {
                if (busy) return@Button
                busy = true
                scope.launch {
                    val err = withContext(Dispatchers.IO) { Account.recoverPassword(ctx, forgotEmail) }
                    busy = false; showForgot = false
                    msg = err ?: "لینک بازیابی به ایمیلت ارسال شد؛ روی لینک بزن تا به برنامه برگردی و رمز جدید بگذاری"
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = Red)) {
                Text("ارسال لینک بازیابی", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { showForgot = false }) {
                Text("انصراف", color = Silver, fontFamily = Vazir) } })
    }
    if (resetToken.isNotBlank()) {
        AlertDialog(onDismissRequest = {}, containerColor = Color(0xFF141418),
            shape = RoundedCornerShape(20.dp),
            title = { Text("رمز جدید", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold) },
            text = { AccountField(newPassword, { newPassword = it }, "رمز عبور جدید", password = true) },
            confirmButton = { Button(onClick = {
                if (busy) return@Button
                busy = true
                scope.launch {
                    val err = withContext(Dispatchers.IO) { Account.resetPassword(ctx, resetToken, newPassword) }
                    busy = false
                    if (err == null) {
                        Prefs.set(ctx, "pending_reset_token", ""); resetToken = ""; newPassword = ""
                        msg = "رمزت عوض شد؛ حالا با رمز جدید وارد شو"
                    } else msg = err
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = Red)) {
                Text("ذخیره رمز جدید", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = {
                Prefs.set(ctx, "pending_reset_token", ""); resetToken = ""
            }) { Text("انصراف", color = Silver, fontFamily = Vazir) } })
    }

}

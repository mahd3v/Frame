package com.moviebox.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * نظرات کاربران پایین باکس دانلود مستقیم و «عناوین مرتبط» پایین نظرات.
 * نظر اسپویل‌دار برای بقیه پوشیده می‌آید و با «نمایش اسپویل» باز می‌شود.
 * نظر دادن برای همه است؛ مهمان با نام دلخواه می‌نویسد و ورود فقط برای همگام‌سازی است.
 * اگر جدول comments هنوز در Supabase ساخته نشده باشد، پیام فارسی می‌آید و کرش نمی‌کند.
 */

private fun tmdbIdOf(movie: Movie): Int =
    movie.id.removePrefix("tmdb").toIntOrNull() ?: 0

private fun faTime(iso: String): String {
    // 2026-12-20T17:00:00Z -> 2026/12/20
    val date = iso.take(10).replace('-', '/')
    return date.map { c -> if (c.isDigit()) '۰' + (c - '0') else c }.joinToString("")
}

@Composable
fun CommentsSection(movie: Movie, requireLogin: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val tmdbId = tmdbIdOf(movie)
    val mediaType = if (movie.isTv) "tv" else "movie"
    var comments by remember(movie.id) { mutableStateOf<List<Account.Comment>?>(null) }
    var loaded by remember(movie.id) { mutableStateOf(false) }
    var draft by remember(movie.id) { mutableStateOf("") }
    var spoiler by remember(movie.id) { mutableStateOf(false) }
    var sending by remember(movie.id) { mutableStateOf(false) }
    var error by remember(movie.id) { mutableStateOf<String?>(null) }
    var loadError by remember(movie.id) { mutableStateOf<String?>(null) }
    var loadGen by remember(movie.id) { mutableStateOf(0) }
    var guestName by remember(movie.id) { mutableStateOf("") }
    val loggedIn = Account.isLoggedIn(ctx)

    fun reload() {
        val gen = ++loadGen
        val forId = tmdbId; val forType = mediaType
        scope.launch {
            try {
                val list = withContext(Dispatchers.IO) {
                    if (forId > 0) Account.fetchComments(ctx, forId, forType) else null
                }
                if (gen != loadGen) return@launch
                // خطا همان لحظه در وضعیت محلی می‌نشیند؛ خواندن متغیر سراسری
                // در ترکیب هم بازترکیب را تضمین نمی‌کند هم خطای عنوان قبلی را نشان می‌دهد.
                loadError = if (forId > 0) Account.lastCommentsError else null
                comments = list
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (gen == loadGen) { comments = emptyList(); loadError = "نظرات بارگذاری نشد؛ دوباره تلاش کن." }
            } finally { if (gen == loadGen) loaded = true }
        }
    }
    LaunchedEffect(movie.id) { reload() }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("نظرات کاربران", color = Color.White, fontFamily = Vazir,
                    fontWeight = FontWeight.Bold, fontSize = 19.sp)
                Box(Modifier.padding(top = 5.dp).width(52.dp).height(3.dp).background(Red))
            }
            Spacer(Modifier.weight(1f))
            comments?.let {
                Text("${faDigits(it.size)} نظر", color = Silver, fontFamily = Vazir, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(12.dp))

        when {
            !loaded -> Text("در حال بارگذاری نظرات…", color = Silver, fontFamily = Vazir, fontSize = 13.sp)
            loadError != null -> Text(
                loadError!!,
                color = Silver, fontFamily = Vazir, fontSize = 13.sp)
            comments == null -> Text(
                "بخش نظرات هنوز فعال نشده؛ به‌زودی می‌آید.",
                color = Silver, fontFamily = Vazir, fontSize = 13.sp)
            comments!!.isEmpty() -> Text(
                "هنوز نظری ثبت نشده؛ اولین نفر باش.",
                color = Silver, fontFamily = Vazir, fontSize = 13.sp)
            else -> comments!!.forEach { c -> CommentRow(c) }
        }

        Spacer(Modifier.height(12.dp))
            if (!loggedIn) {
                OutlinedTextField(
                    value = guestName, onValueChange = { guestName = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("نامت (اختیاری)", color = Silver, fontFamily = Vazir) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                        focusedBorderColor = Red, unfocusedBorderColor = Color(0xFF383838),
                        focusedContainerColor = Color(0xFF141414),
                        unfocusedContainerColor = Color(0xFF141414)))
                Spacer(Modifier.height(8.dp))
            }
            OutlinedTextField(
                value = draft, onValueChange = { draft = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = {
                    Text("نظرت رو بنویس… (بدون اسپویل)", color = Silver, fontFamily = Vazir)
                },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                    focusedBorderColor = Red, unfocusedBorderColor = Color(0xFF383838),
                    focusedContainerColor = Color(0xFF141414),
                    unfocusedContainerColor = Color(0xFF141414)),
                minLines = 2, maxLines = 5)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { spoiler = !spoiler }) {
                    Switch(checked = spoiler, onCheckedChange = { spoiler = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White, checkedTrackColor = Red,
                            uncheckedThumbColor = Silver, uncheckedTrackColor = Color(0xFF2B2B2B)))
                    Spacer(Modifier.width(6.dp))
                    Text("حاوی اسپویل", color = if (spoiler) Color(0xFFFFB020) else Silver,
                        fontFamily = Vazir, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = {
                        if (draft.isBlank() || sending) return@Button
                        if (tmdbId <= 0) {
                            error = "برای این عنوان هنوز امکان ثبت نظر نیست."
                            return@Button
                        }
                        // مقادیر لحظه کلیک ثابت شوند؛ ویرایش متن هنگام ارسال
                        // نباید متن ارسالی را عوض یا متن تازه را پاک کند.
                        val sentDraft = draft; val sentSpoiler = spoiler
                        val sentName = guestName
                        sending = true; error = null
                        scope.launch {
                            try {
                                val err = withContext(Dispatchers.IO) {
                                    Account.postComment(ctx, tmdbId, mediaType,
                                        sentDraft, sentSpoiler, sentName)
                                }
                                if (err == null) {
                                    if (draft == sentDraft) draft = ""
                                    spoiler = false; reload()
                                } else error = err
                            } catch (e: CancellationException) { throw e }
                            catch (e: Exception) { error = "ارسال نظر ناموفق بود؛ دوباره تلاش کن." }
                            finally { sending = false }
                        }
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = Red)) {
                    Icon(Icons.Filled.Send, null, tint = Color.White, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (sending) "در حال ارسال…" else "ارسال نظر", color = Color.White,
                        fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
            error?.let {
                Text(it, color = Color(0xFFFF6B6B), fontFamily = Vazir, fontSize = 12.sp,
                    modifier = Modifier.padding(top = 6.dp))
            }
    }
}

@Composable
private fun CommentRow(c: Account.Comment) {
    var revealed by remember(c.username, c.createdAt, c.body) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)
        .clip(RoundedCornerShape(14.dp)).background(Card)
        .border(1.dp, Color(0xFF262626), RoundedCornerShape(14.dp))
        .padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(Color(0xFF2B2B2B)),
                contentAlignment = Alignment.Center) {
                Text(c.username.take(1).uppercase(), color = Red, fontFamily = Vazir,
                    fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(c.username, color = Color.White, fontFamily = Vazir,
                    fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                Text(faTime(c.createdAt), color = Silver, fontFamily = Vazir, fontSize = 11.sp)
            }
            if (c.spoiler) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(Color(0xFF3A2A00)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                    Icon(Icons.Filled.Warning, null, tint = Color(0xFFFFB020),
                        modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("اسپویل", color = Color(0xFFFFB020), fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (c.spoiler && !revealed) {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                .clickable { revealed = true }.padding(vertical = 6.dp)) {
                Text(c.body, color = Color.LightGray, fontFamily = Vazir, fontSize = 14.sp,
                    lineHeight = 22.sp, modifier = Modifier.blur(10.dp))
                Row(Modifier.align(Alignment.Center)
                    .clip(RoundedCornerShape(50)).background(Color(0xFF2B2B2B))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Visibility, null, tint = Color.White,
                        modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("نمایش اسپویل", color = Color.White, fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        } else {
            Text(c.body, color = Color.LightGray, fontFamily = Vazir, fontSize = 14.sp,
                lineHeight = 22.sp)
        }
    }
}

/** عناوین مرتبط پایین نظرات: ردیف افقی پوسترها، کلیک = صفحه جزئیات همان عنوان.
 *  عنوان بخش همیشه هست؛ در حال لود و خالی واقعی هم پیام فارسی کوتاه می‌آید. */
@Composable
fun RelatedSection(movie: Movie, open: (Movie) -> Unit) {
    val ctx = LocalContext.current
    var related by remember(movie.id) { mutableStateOf<List<Movie>>(emptyList()) }
    var loading by remember(movie.id) { mutableStateOf(true) }
    LaunchedEffect(movie.id) {
        loading = true
        related = try {
            withContext(Dispatchers.IO) {
                // عناوین مرتبط با منطق خودمان؛ بدون VPN از دامنه فریم می‌آید
                // و فقط اگر دامنه جواب نداد، کاتالوگ دوم پشتیبان است.
                if (Api.iranMode) {
                    SmartGateway.related(ctx, movie)
                        .ifEmpty { CCloud.relatedTitles(movie) }
                } else {
                    Api.relatedTitles(Prefs.tmdbKey(ctx), movie)
                        .ifEmpty { SmartGateway.related(ctx, movie) }
                }
            }.distinctBy { it.id }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { emptyList() }
        loading = false
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text("عناوین مرتبط", color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 19.sp)
            Box(Modifier.padding(top = 5.dp).width(52.dp).height(3.dp).background(Red))
        }
        Spacer(Modifier.height(12.dp))
        when {
            loading -> Row(Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = Red, modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("در حال پیدا کردن عناوین مرتبط…", color = Silver,
                    fontFamily = Vazir, fontSize = 13.sp)
            }
            related.isEmpty() -> Text("عنوان مرتبطی پیدا نشد.", color = Silver,
                fontFamily = Vazir, fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 16.dp))
            else -> LazyRow(contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(related, key = { it.id }) { m ->
                    Column(Modifier.width(110.dp).clickable { open(m) }) {
                        NetImage(m.poster, Modifier.width(110.dp).height(160.dp)
                            .clip(RoundedCornerShape(12.dp)))
                        Spacer(Modifier.height(6.dp))
                        Text(m.title, color = Color.White, fontFamily = Vazir,
                            fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 2,
                            overflow = TextOverflow.Ellipsis, lineHeight = 17.sp)
                        if (m.year > 0)
                            Text(faDigits(m.year), color = Silver, fontFamily = Vazir, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

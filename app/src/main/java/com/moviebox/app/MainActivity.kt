package com.moviebox.app

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL

val Silver = Color(0xFFC0C6CE)
val Bg = Color(0xFF0A0A0C)
val Card = Color(0xFF17181C)
val Vazir = FontFamily(Font(R.font.vazirmatn_regular), Font(R.font.vazirmatn_bold, FontWeight.Bold))

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Silver, background = Bg, surface = Card)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(Modifier.fillMaxSize(), color = Bg) { App() }
                }
            }
        }
    }
}

sealed class Screen {
    object Home : Screen()
    object Search : Screen()
    object Settings : Screen()
    data class Detail(val movie: Movie) : Screen()
    data class Player(val source: Source, val subtitle: File?) : Screen()
}

@Composable
fun NetImage(url: String, modifier: Modifier) {
    var bmp by remember(url) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(url) {
        if (url.isNotBlank()) withContext(Dispatchers.IO) {
            runCatching { URL(url).openStream().use { BitmapFactory.decodeStream(it) } }
                .getOrNull()?.let { bmp = it }
        }
    }
    val b = bmp
    if (b != null) Image(b.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop)
    else Box(modifier.background(Card), contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.Movie, null, tint = Color.DarkGray, modifier = Modifier.size(36.dp))
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    var updateMsg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun checkUpdate(manual: Boolean) {
        scope.launch {
            val rel = withContext(Dispatchers.IO) { Api.latestRelease("mohamadzavare/Frame") }
            if (rel == null) { if (manual) updateMsg = "به‌روزرسانی پیدا نشد (ریپو یا ریلیز هنوز ساخته نشده)"; return@launch }
            val (tag, url) = rel
            if (tag == BuildConfig.VERSION_NAME) { if (manual) updateMsg = "آخرین نسخه را داری (۱٫۲)"; return@launch }
            updateMsg = "نسخه $tag در حال دانلود…"
            val dest = File(ctx.cacheDir, "frame-update.apk")
            val ok = withContext(Dispatchers.IO) { Api.downloadFile(url, dest) { } }
            if (ok) {
                val uri = FileProvider.getUriForFile(ctx, "com.moviebox.app.files", dest)
                ctx.startActivity(Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            } else updateMsg = "دانلود به‌روزرسانی ناموفق بود"
        }
    }
    LaunchedEffect(Unit) { checkUpdate(false) }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (val s = screen) {
                is Screen.Home -> HomeScreen { screen = Screen.Detail(it) }
                is Screen.Search -> SearchScreen { screen = Screen.Detail(it) }
                is Screen.Settings -> SettingsScreen(updateMsg) { checkUpdate(true) }
                is Screen.Detail -> DetailScreen(s.movie, onBack = { screen = Screen.Home }) { src, sub ->
                    screen = Screen.Player(src, sub)
                }
                is Screen.Player -> PlayerScreen(s.source, s.subtitle) { screen = Screen.Home }
            }
        }
        if (screen !is Screen.Player) {
            NavigationBar(containerColor = Card) {
                NavigationBarItem(screen is Screen.Home, { screen = Screen.Home },
                    { Icon(Icons.Filled.Home, null) }, label = { Text("خانه", fontFamily = Vazir) })
                NavigationBarItem(screen is Screen.Search, { screen = Screen.Search },
                    { Icon(Icons.Filled.Search, null) }, label = { Text("جستجو", fontFamily = Vazir) })
                NavigationBarItem(screen is Screen.Settings, { screen = Screen.Settings },
                    { Icon(Icons.Filled.Settings, null) }, label = { Text("تنظیمات", fontFamily = Vazir) })
            }
        }
    }
}

@Composable
fun MovieCard(m: Movie, onClick: () -> Unit) {
    Column(Modifier.width(118.dp).clickable { onClick() }) {
        NetImage(m.poster, Modifier.width(118.dp).height(172.dp).clip(RoundedCornerShape(10.dp)))
        Spacer(Modifier.height(5.dp))
        Text(m.title, color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold,
            fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${m.year}  ★ ${String.format("%.1f", m.rating)}", color = Silver, fontFamily = Vazir, fontSize = 12.sp)
    }
}

@Composable
fun HomeScreen(open: (Movie) -> Unit) {
    val ctx = LocalContext.current
    var rows by remember { mutableStateOf<List<Pair<String, List<Movie>>>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var sourceNote by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val key = Prefs.tmdbKey(ctx)
            if (key.isNotBlank()) {
                val r = listOf(
                    "ترند هفته" to Api.tmdbRow(key, "trending/movie/week"),
                    "محبوب‌ترین‌ها" to Api.tmdbRow(key, "movie/popular"),
                    "بهترین امتیازها" to Api.tmdbRow(key, "movie/top_rated"),
                ).filter { it.second.isNotEmpty() }
                if (r.isNotEmpty()) { rows = r; sourceNote = "کاتالوگ: TMDB"; loading = false; return@withContext }
            }
            rows = listOf(
                "پردانلودترین‌ها" to Api.ytsRow("download_count"),
                "بهترین امتیازها" to Api.ytsRow("rating"),
                "محبوب‌ترین‌ها" to Api.ytsRow("like_count"),
                "تازه‌ترین‌ها" to Api.ytsRow("date_added"),
            ).filter { it.second.isNotEmpty() }
            sourceNote = "TMDB جواب نداد؛ کاتالوگ: YTS"
            loading = false
        }
    }
    if (loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Silver)
                Text("در حال گرفتن فیلم‌ها…", color = Silver, fontFamily = Vazir)
            }
        }
        return
    }
    val hero = rows.firstOrNull()?.second?.firstOrNull()
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.PlayCircle, null, tint = Silver, modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(8.dp))
                Text("فریم", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                Spacer(Modifier.width(8.dp))
                Text("نسخه ۱٫۱", color = Silver, fontFamily = Vazir, fontSize = 12.sp)
            }
            Text(sourceNote, color = Color.Gray, fontFamily = Vazir, fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 16.dp))
        }
        if (hero != null) item {
            Box(Modifier.fillMaxWidth().height(300.dp).padding(12.dp).clip(RoundedCornerShape(16.dp))
                .clickable { open(hero) }) {
                NetImage(hero.backdrop.ifBlank { hero.poster }, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f)))))
                Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                    Text(hero.title, color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 26.sp)
                    Text("${hero.year}  ★ ${String.format("%.1f", hero.rating)}  ${hero.genres.joinToString("، ")}",
                        color = Silver, fontFamily = Vazir)
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { open(hero) }, colors = ButtonDefaults.buttonColors(containerColor = Silver)) {
                        Icon(Icons.Filled.PlayArrow, null, tint = Color.Black)
                        Text("پخش", color = Color.Black, fontFamily = Vazir, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        items(rows) { (title, movies) ->
            Text(title, color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 16.dp)) {
                items(movies) { m -> MovieCard(m) { open(m) } }
            }
        }
        if (rows.isEmpty()) item {
            Text("فیلم‌ها نیامد؛ اینترنت را چک کن و اپ را دوباره باز کن.", color = Silver,
                fontFamily = Vazir, modifier = Modifier.padding(24.dp))
        }
        item { Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
fun SearchScreen(open: (Movie) -> Unit) {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Movie>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun search() {
        if (q.isBlank()) return
        loading = true
        scope.launch {
            results = withContext(Dispatchers.IO) {
                val key = Prefs.tmdbKey(ctx)
                val tmdb = Api.tmdbSearch(key, q)
                val yts = Api.ytsSearch(q)
                // YTS منبع تورنت آماده دارد؛ اول آن‌ها
                (yts + tmdb.filter { t -> yts.none { it.title.equals(t.title, true) && it.year == t.year } })
            }
            loading = false
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(q, { q = it }, Modifier.weight(1f), singleLine = true,
                label = { Text("نام فیلم (انگلیسی بهتر جواب می‌دهد)", fontFamily = Vazir) },
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White))
            Spacer(Modifier.width(8.dp))
            Button(onClick = { search() }, colors = ButtonDefaults.buttonColors(containerColor = Silver)) {
                Icon(Icons.Filled.Search, null, tint = Color.Black)
            }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp), color = Silver)
        LazyColumn(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(results) { m ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Card)
                    .clickable { open(m) }.padding(10.dp)) {
                    NetImage(m.poster, Modifier.width(64.dp).height(92.dp).clip(RoundedCornerShape(8.dp)))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(m.title, color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("${m.year}  ★ ${String.format("%.1f", m.rating)}", color = Silver, fontFamily = Vazir)
                        Text(m.genres.joinToString("، "), color = Color.Gray, fontFamily = Vazir, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun DetailScreen(movie0: Movie, onBack: () -> Unit, play: (Source, File?) -> Unit) {
    val ctx = LocalContext.current
    var movie by remember { mutableStateOf(movie0) }
    var sources by remember { mutableStateOf(movie0.torrents) }
    var subs by remember { mutableStateOf<List<Subtitle>>(emptyList()) }
    var chosenSub by remember { mutableStateOf<File?>(null) }
    var chosenSubName by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var msg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(movie0.id) {
        withContext(Dispatchers.IO) {
            val key = Prefs.tmdbKey(ctx)
            val full = Api.tmdbDetail(key, movie0)
            movie = full
            val apibay = Api.apibay("${full.title} ${full.year}")
            val merged = (full.torrents + apibay).distinctBy { it.magnet.substringBefore("&dn") }
                .sortedByDescending { it.seeds }
            sources = merged
            subs = Api.subtitles(full.imdb, full.title)
            loading = false
        }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Box(Modifier.fillMaxWidth().height(280.dp)) {
                NetImage(movie.backdrop.ifBlank { movie.poster }, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                    listOf(Color.Transparent, Bg))))
                IconButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) {
                    Icon(Icons.Filled.ArrowBack, null, tint = Color.White)
                }
                Row(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                    NetImage(movie.poster, Modifier.width(96.dp).height(140.dp).clip(RoundedCornerShape(10.dp)))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.align(Alignment.Bottom)) {
                        Text(movie.title, color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                        Text("${movie.year}  ★ ${String.format("%.1f", movie.rating)}" +
                            if (movie.runtime > 0) "  ${movie.runtime} دقیقه" else "",
                            color = Silver, fontFamily = Vazir)
                        Text(movie.genres.joinToString("، "), color = Color.Gray, fontFamily = Vazir, fontSize = 13.sp)
                    }
                }
            }
            if (movie.overview.isNotBlank())
                Text(movie.overview, color = Color.LightGray, fontFamily = Vazir,
                    modifier = Modifier.padding(16.dp), lineHeight = 26.sp)
            if (movie.cast.isNotEmpty())
                Text("بازیگران: " + movie.cast.joinToString("، "), color = Silver, fontFamily = Vazir,
                    modifier = Modifier.padding(horizontal = 16.dp))
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp), color = Silver)
            msg?.let { Text(it, color = Color(0xFFFFC46B), fontFamily = Vazir, modifier = Modifier.padding(16.dp)) }
        }
        item {
            Text("منبع‌های پخش (تورنت)", color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(16.dp))
        }
        if (!loading && sources.isEmpty()) item {
            Text("منبعی پیدا نشد.", color = Silver, fontFamily = Vazir, modifier = Modifier.padding(horizontal = 16.dp))
        }
        items(sources) { src ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
                .clip(RoundedCornerShape(12.dp)).background(Card).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${src.quality}  •  ${src.size}  •  ${src.provider}", color = Color.White,
                        fontFamily = Vazir, fontWeight = FontWeight.Bold)
                    Text("سیدر: ${src.seeds}   پیر: ${src.peers}", color = Silver, fontFamily = Vazir, fontSize = 13.sp)
                    Text(src.name, color = Color.Gray, fontFamily = Vazir, fontSize = 11.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = {
                    val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("magnet", src.magnet))
                    Toast.makeText(ctx, "لینک مگنت کپی شد", Toast.LENGTH_SHORT).show()
                }) { Icon(Icons.Filled.ContentCopy, null, tint = Silver) }
                Button(onClick = { play(src, chosenSub) },
                    colors = ButtonDefaults.buttonColors(containerColor = Silver)) {
                    Icon(Icons.Filled.PlayArrow, null, tint = Color.Black)
                    Text("پخش", color = Color.Black, fontFamily = Vazir, fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            Text("زیرنویس (فارسی اول)", color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(16.dp))
            if (chosenSubName.isNotBlank())
                Text("زیرنویس انتخاب‌شده: $chosenSubName", color = Color(0xFF8FE388),
                    fontFamily = Vazir, modifier = Modifier.padding(horizontal = 16.dp))
        }
        if (!loading && subs.isEmpty()) item {
            Text("زیرنویسی پیدا نشد.", color = Silver, fontFamily = Vazir, modifier = Modifier.padding(horizontal = 16.dp))
        }
        items(subs) { sub ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(12.dp)).background(Card).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (sub.lang == "fa") "فارسی" else "انگلیسی", color = Color.White,
                        fontFamily = Vazir, fontWeight = FontWeight.Bold)
                    Text(sub.name, color = Color.Gray, fontFamily = Vazir, fontSize = 11.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${sub.downloads} دانلود", color = Silver, fontFamily = Vazir, fontSize = 12.sp)
                }
                OutlinedButton(onClick = {
                    val key = Prefs.get(ctx, "os_key")
                    if (key.isBlank()) {
                        msg = "برای دانلود زیرنویس، کلید رایگان OpenSubtitles را در تنظیمات بگذار."
                        return@OutlinedButton
                    }
                    msg = "در حال دانلود زیرنویس…"
                    scope.launch {
                        val f = withContext(Dispatchers.IO) {
                            Api.downloadSubtitle(key, sub, File(ctx.filesDir, "subs"))
                        }
                        if (f != null) { chosenSub = f; chosenSubName = sub.name; msg = "زیرنویس آماده شد؛ حالا پخش را بزن." }
                        else msg = "دانلود زیرنویس ناموفق بود؛ کلید را چک کن."
                    }
                }) { Text("دانلود و اتصال", fontFamily = Vazir, color = Silver) }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun PlayerScreen(source: Source, subtitle: File?, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var status by remember { mutableStateOf("در حال وصل شدن به تورنت…") }
    var file by remember { mutableStateOf<File?>(null) }
    var ready by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var rate by remember { mutableStateOf(0L) }

    LaunchedEffect(source.magnet) {
        val f = withContext(Dispatchers.IO) { TorrentStream.start(ctx, source.magnet) }
        if (f == null) { status = TorrentStream.error ?: "تورنت شروع نشد"; return@LaunchedEffect }
        file = f
        status = "در حال گرفتن ابتدای فیلم…"
        // تا وقتی چند مگابایت اول نیامده صبر کن، بعد پخش هم‌زمان با دانلود
        while (true) {
            val (p, r, peers) = TorrentStream.progress()
            progress = p; rate = r
            val have = if (f.exists()) f.length() else 0L
            status = "دانلود: ${(p * 100).toInt()}٪  •  ${Api.humanSize(r)}/s  •  پیر: $peers"
            if (have > 8 * 1024 * 1024 || p > 0.03f) { ready = true; break }
            delay(1000)
        }
    }
    DisposableEffect(Unit) { onDispose { TorrentStream.stop() } }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, null, tint = Color.White) }
            Text(source.name, color = Color.White, fontFamily = Vazir, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        if (ready && file != null) {
            val player = remember {
                ExoPlayer.Builder(ctx).build().apply {
                    val builder = MediaItem.Builder().setUri(Uri.fromFile(file))
                    if (subtitle != null && subtitle.exists()) {
                        builder.setSubtitleConfigurations(listOf(
                            MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(subtitle))
                                .setMimeType(MimeTypes.APPLICATION_SUBRIP)
                                .setLanguage("fa").setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()))
                    }
                    setMediaItem(builder.build()); prepare(); playWhenReady = true
                }
            }
            DisposableEffect(Unit) { onDispose { player.release() } }
            AndroidView(factory = { c ->
                PlayerView(c).apply { this.player = player; useController = true }
            }, modifier = Modifier.fillMaxWidth().weight(1f))
            // پیشرفت دانلود زیر پخش
            LaunchedEffect(Unit) {
                while (true) { val (p, r, _) = TorrentStream.progress(); progress = p; rate = r; delay(2000) }
            }
        } else {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    CircularProgressIndicator(color = Silver)
                    Spacer(Modifier.height(16.dp))
                    Text(status, color = Color.White, fontFamily = Vazir)
                    Spacer(Modifier.height(8.dp))
                    Text("شروع پخش به سیدر و سرعت اینترنت بستگی دارد؛ منبع با سیدر بیشتر سریع‌تر شروع می‌شود.",
                        color = Color.Gray, fontFamily = Vazir, fontSize = 13.sp)
                }
            }
        }
        LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth(), color = Silver)
        Text("دانلود فیلم: ${(progress * 100).toInt()}٪  •  ${Api.humanSize(rate)}/s",
            color = Silver, fontFamily = Vazir, fontSize = 12.sp, modifier = Modifier.padding(10.dp))
    }
}

@Composable
fun SettingsScreen(updateMsg: String?, checkUpdate: () -> Unit) {
    val ctx = LocalContext.current
    var tmdb by remember { mutableStateOf(Prefs.get(ctx, "tmdb_key")) }
    var os by remember { mutableStateOf(Prefs.get(ctx, "os_key")) }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("تنظیمات", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        Text("فریم نسخه ۱٫۲", color = Silver, fontFamily = Vazir)
        Spacer(Modifier.height(20.dp))
        Text("کلید TMDB (اختیاری؛ پیش‌فرض داخل اپ هست)", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold)
        Text("کلید TMDB به‌صورت پیش‌فرض داخل اپ گذاشته شده و لازم نیست خودت کلید بگیری. اگر خواستی کلید خودت استفاده شود، این‌جا واردش کن؛ خالی بگذاری همان کلید پیش‌فرض کار می‌کند.",
            color = Color.Gray, fontFamily = Vazir, fontSize = 13.sp)
        OutlinedTextField(tmdb, { tmdb = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("TMDB API Key", fontFamily = Vazir) },
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White))
        Spacer(Modifier.height(16.dp))
        Text("کلید OpenSubtitles (برای دانلود زیرنویس)", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold)
        Text("جستجوی زیرنویس بدون کلید کار می‌کند، دانلودش کلید رایگان می‌خواهد. از opensubtitles.com → API consumers بگیر.",
            color = Color.Gray, fontFamily = Vazir, fontSize = 13.sp)
        OutlinedTextField(os, { os = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("OpenSubtitles API Key", fontFamily = Vazir) },
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White))
        Spacer(Modifier.height(16.dp))
        Button(onClick = {
            Prefs.set(ctx, "tmdb_key", tmdb.trim()); Prefs.set(ctx, "os_key", os.trim())
            Toast.makeText(ctx, "ذخیره شد", Toast.LENGTH_SHORT).show()
        }, colors = ButtonDefaults.buttonColors(containerColor = Silver)) {
            Text("ذخیره کلیدها", color = Color.Black, fontFamily = Vazir, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(24.dp))
        OutlinedButton(onClick = checkUpdate) { Text("بررسی به‌روزرسانی", fontFamily = Vazir, color = Silver) }
        updateMsg?.let { Text(it, color = Silver, fontFamily = Vazir, modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.height(16.dp))
        Text("منبع‌ها: کاتالوگ YTS/TMDB، تورنت YTS و Apibay، زیرنویس OpenSubtitles. فیلم‌ها روی سرور ما نیستند و مستقیم از تورنت استریم می‌شوند.",
            color = Color.Gray, fontFamily = Vazir, fontSize = 12.sp)
    }
}

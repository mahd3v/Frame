package com.moviebox.app

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL

val Silver = Color(0xFFB3B3B3)
val Red = Color(0xFFE50914)
val Bg = Color(0xFF000000)
val Card = Color(0xFF141414)
val Vazir = FontFamily(Font(R.font.vazirmatn_regular), Font(R.font.vazirmatn_bold, FontWeight.Bold))

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Red, background = Bg, surface = Card)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(Modifier.fillMaxSize(), color = Bg) { App() }
                }
            }
        }
    }
}

data class PlayReq(
    val movie: Movie, val source: Source?, val localFile: File?, val subtitle: File?,
    val epLabel: String = "", val season: Int = 0, val episode: Int = 0,
    val startPositionMs: Long = 0,
    val sources: List<Source> = emptyList(),
)

sealed class Screen {
    object Home : Screen()
    object Search : Screen()
    object Downloads : Screen()
    object Settings : Screen()
    data class Detail(val movie: Movie) : Screen()
    data class Player(val req: PlayReq) : Screen()
}

@Composable
fun NetImage(url: String, modifier: Modifier) {
    val ctx = LocalContext.current
    // اول کش حافظه (فوری)، بعد دیسک، و فقط اگر هیچ‌کدام نبود شبکه
    var bmp by remember(url) { mutableStateOf(ImageCache.peek(url)) }
    LaunchedEffect(url) {
        if (bmp == null && url.isNotBlank()) {
            bmp = withContext(Dispatchers.IO) { ImageCache.load(ctx, url) }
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
    var homeRefresh by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    var updateRunning by remember { mutableStateOf(false) }
    fun checkUpdate(manual: Boolean) {
        if (updateRunning) { if (manual) updateMsg = "دانلود به‌روزرسانی در حال انجام است…"; return }
        updateRunning = true
        scope.launch {
            try {
                val rel = withContext(Dispatchers.IO) { Api.latestRelease("mohamadzavare/Frame") }
                if (rel == null) {
                    if (manual) updateMsg = "به گیت‌هاب وصل نشد یا ریلیزی پیدا نشد؛ اینترنت را چک کن و دوباره بزن"
                    return@launch
                }
                if (Api.compareVersions(rel.version, BuildConfig.VERSION_NAME) <= 0) {
                    if (manual) updateMsg = "آخرین نسخه را داری (${BuildConfig.VERSION_NAME})"
                    return@launch
                }
                if (!manual) { updateMsg = "نسخه ${rel.version} آمده؛ از تنظیمات «بررسی به‌روزرسانی» را بزن تا دانلود شود"; return@launch }
                val dest = File(ctx.cacheDir, "frame-update-${rel.version}.apk")
                updateMsg = "نسخه ${rel.version} در حال دانلود… ۰٪"
                val err = withContext(Dispatchers.IO) {
                    Api.downloadWithResume(rel.url, dest, rel.size) { done, total ->
                        val pct = if (total > 0) (done * 100 / total).toInt() else 0
                        scope.launch { updateMsg = "نسخه ${rel.version} در حال دانلود… ٪$pct (${done / 1048576} از ${total / 1048576} مگابایت)" }
                    }
                }
                if (err != null) { updateMsg = "دانلود به‌روزرسانی ناموفق بود: $err"; return@launch }
                updateMsg = "دانلود کامل شد؛ نصب را تأیید کن"
                if (android.os.Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
                    updateMsg = "دانلود کامل شد؛ اول اجازه نصب از فریم را بده، بعد دوباره «بررسی به‌روزرسانی» را بزن"
                    ctx.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    return@launch
                }
                val uri = FileProvider.getUriForFile(ctx, "com.moviebox.app.files", dest)
                ctx.startActivity(Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            } finally { updateRunning = false }
        }
    }
    LaunchedEffect(Unit) { checkUpdate(false) }

    // قسمت بعدی خودکار: منبع قسمت بعد را پیدا و پخش کن
    fun playNextEpisode(req: PlayReq) {
        val show = req.movie
        scope.launch {
            Toast.makeText(ctx, "در حال پیدا کردن قسمت بعدی…", Toast.LENGTH_LONG).show()
            val candidates = listOf(req.season to req.episode + 1, req.season + 1 to 1)
            for ((s, e) in candidates) {
                val sources = withContext(Dispatchers.IO) { Api.episodeSources(show, s, e) }
                val best = sources.firstOrNull { it.isDirect } ?: sources.firstOrNull { it.seeds > 0 } ?: sources.firstOrNull()
                if (best != null) {
                    screen = Screen.Player(PlayReq(show, best, null, null,
                        "فصل $s قسمت $e", s, e))
                    return@launch
                }
            }
            Toast.makeText(ctx, "قسمت بعدی پیدا نشد", Toast.LENGTH_LONG).show()
            screen = Screen.Detail(show)
        }
    }

    var showSplash by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(2100); showSplash = false }
    if (showSplash) { SplashScreen(); return }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (val s = screen) {
                is Screen.Home -> HomeScreen(homeRefresh,
                    open = { screen = Screen.Detail(it) },
                    resume = { entry ->
                        screen = Screen.Player(PlayReq(entry.movie,
                            Source(entry.sourceName, "", "", 0, 0,
                                if (entry.magnet.startsWith("http")) "" else entry.magnet, "",
                                url = if (entry.magnet.startsWith("http")) entry.magnet else ""),
                            null, null, entry.epLabel, entry.season, entry.episode,
                            entry.positionMs))
                    })
                is Screen.Search -> SearchScreen { screen = Screen.Detail(it) }
                is Screen.Downloads -> DownloadsScreen { entry ->
                    screen = Screen.Player(PlayReq(
                        Movie(entry.magnet.hashCode().toString(), entry.title, 0, 0.0, "", "", "",
                            emptyList(), "", 0),
                        null, File(entry.filePath), null))
                }
                is Screen.Settings -> SettingsScreen(updateMsg) { checkUpdate(true) }
                is Screen.Detail -> DetailScreen(s.movie, onBack = { screen = Screen.Home }) { req ->
                    screen = Screen.Player(req)
                }
                is Screen.Player -> PlayerScreen(s.req,
                    onBack = { homeRefresh++; screen = Screen.Home },
                    onEnded = {
                        if (s.req.movie.isTv && s.req.season > 0) playNextEpisode(s.req)
                        else { homeRefresh++; screen = Screen.Home }
                    })
            }
        }
        if (screen !is Screen.Player) {
            // نوار پایین واریانت ۳: آیکن‌های خطی مینیمال روی نوار تیره؛
            // فقط آیکن و برچسب فعال قرمز می‌شوند، بدون دایره یا هایلایت قرصی.
            Surface(
                Modifier.fillMaxWidth(),
                color = Color(0xFF0A0A0C),
                shadowElevation = 0.dp,
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF232323)))
                    Row(
                        Modifier.fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically) {
                        listOf(
                            Triple(Icons.Outlined.Home, "خانه", screen is Screen.Home),
                            Triple(Icons.Outlined.Search, "جستجو", screen is Screen.Search),
                            Triple(Icons.Outlined.Download, "دانلودها", screen is Screen.Downloads),
                            Triple(Icons.Outlined.Person, "فریم من", screen is Screen.Settings),
                        ).forEachIndexed { i, (icon, label, sel) ->
                            val tint = if (sel) Red else Silver
                            Column(
                                Modifier.weight(1f)
                                    .clickable {
                                        when (i) {
                                            0 -> { homeRefresh++; screen = Screen.Home }
                                            1 -> screen = Screen.Search
                                            2 -> screen = Screen.Downloads
                                            else -> screen = Screen.Settings
                                        }
                                    }.padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(icon, label, tint = tint, modifier = Modifier.size(25.dp))
                                Spacer(Modifier.height(3.dp))
                                Text(label, color = tint, fontFamily = Vazir, fontSize = 11.sp,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SplashScreen() {
    // مثل ویدیوی نتفلیکس محمد: صفحه مشکی، حروف قرمز FRAME وسط صفحه با قوس ملایم،
    // اسپینر دایره‌ای قرمز زیر لوگو هنگام لود و محو شدن در پایان به سمت خانه.
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(2000, easing = LinearEasing))
    }
    val p = progress.value
    val wordAlpha = when {
        p < 0.10f -> p / 0.10f
        p > 0.86f -> (1f - (p - 0.86f) / 0.14f).coerceIn(0f, 1f)
        else -> 1f
    }
    val wordScale = 0.94f + 0.08f * FastOutSlowInEasing.transform((p / 0.55f).coerceIn(0f, 1f))
    val spinnerAlpha = when {
        p < 0.22f -> 0f
        p < 0.34f -> (p - 0.22f) / 0.12f
        p > 0.86f -> wordAlpha
        else -> 1f
    }
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    modifier = Modifier.graphicsLayer {
                        scaleX = wordScale; scaleY = wordScale; alpha = wordAlpha
                    },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically) {
                    // قوس ملایم لوگو: حروف کناری پایین‌تر و کمی بلندتر، حرف وسط بالاتر
                    val arcY = listOf(16f, 6f, 0f, 6f, 16f)
                    val arcScaleY = listOf(1.08f, 1.02f, 0.97f, 1.02f, 1.08f)
                    val arcRotation = listOf(-2.5f, -1.2f, 0f, 1.2f, 2.5f)
                    "FRAME".forEachIndexed { i, ch ->
                        val lp = ((p - i * 0.045f) / 0.34f).coerceIn(0f, 1f)
                        val eased = FastOutSlowInEasing.transform(lp)
                        Text(
                            ch.toString(), color = Red, fontWeight = FontWeight.Black,
                            fontSize = 66.sp, letterSpacing = 1.sp,
                            modifier = Modifier.graphicsLayer {
                                val sc = 0.72f + 0.28f * eased
                                scaleX = sc
                                scaleY = sc * arcScaleY[i]
                                alpha = eased
                                translationY = arcY[i] + (1f - eased) * 18f
                                rotationZ = arcRotation[i] * eased
                            })
                    }
                }
            }
            Spacer(Modifier.height(54.dp))
            CircularProgressIndicator(
                modifier = Modifier.size(42.dp).alpha(spinnerAlpha),
                color = Red,
                trackColor = Red.copy(alpha = 0.18f),
                strokeWidth = 4.dp)
        }
    }
}

@Composable
fun MovieCard(m: Movie, onClick: () -> Unit) {
    Column(Modifier.width(132.dp).clickable { onClick() }) {
        NetImage(m.poster, Modifier.width(132.dp).height(198.dp).clip(RoundedCornerShape(6.dp)))
        Spacer(Modifier.height(5.dp))
        Text(m.title, color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold,
            fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${if (m.isTv) "سریال • " else ""}${m.year}  ★ ${String.format("%.1f", m.rating)}",
            color = Silver, fontFamily = Vazir, fontSize = 12.sp)
    }
}

@Composable
fun RowTitle(title: String) {
    Text(title, color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 18.sp,
        modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 8.dp))
}

@Composable
fun HomeScreen(refresh: Int, open: (Movie) -> Unit, resume: (ContinueEntry) -> Unit) {
    val ctx = LocalContext.current
    // اول کش حافظه/دیسک: برگشت از جستجو/دانلودها یا باز کردن دوباره اپ فوری است؛
    // اسپینر فقط وقتی می‌آید که هیچ کشی نباشد (اولین اجرا).
    val cached = remember { FrameCache.loadHome(ctx) }
    var rows by remember { mutableStateOf(cached?.rows ?: emptyList()) }
    var loading by remember { mutableStateOf(rows.isEmpty()) }
    var sourceNote by remember { mutableStateOf(cached?.note ?: "") }
    var chipIdx by remember { mutableStateOf(FrameCache.homeChip) }
    val continueList = remember(refresh) { Library.continueList(ctx) }
    val favorites = remember(refresh) { Library.favorites(ctx) }
    LaunchedEffect(Unit) {
        // کش تازه است؟ اصلاً شبکه صدا زده نمی‌شود. وگرنه تازه‌سازی بی‌صدا در پس‌زمینه.
        if (cached != null && System.currentTimeMillis() - cached.at < FrameCache.HOME_FRESH_MS) {
            loading = false; return@LaunchedEffect
        }
        withContext(Dispatchers.IO) {
            val key = Prefs.tmdbKey(ctx)
            if (key.isNotBlank()) {
                // هر ۶ ردیف موازی گرفته می‌شوند، نه یکی‌یکی
                val r = coroutineScope {
                    listOf(
                        async { "ترند فیلم هفته" to Api.tmdbRow(key, "trending/movie/week") },
                        async { "ترند سریال هفته" to Api.tmdbTvRow(key, "trending/tv/week") },
                        async { "محبوب‌ترین فیلم‌ها" to Api.tmdbRow(key, "movie/popular") },
                        async { "محبوب‌ترین سریال‌ها" to Api.tmdbTvRow(key, "tv/popular") },
                        async { "بهترین امتیاز فیلم‌ها" to Api.tmdbRow(key, "movie/top_rated") },
                        async { "بهترین امتیاز سریال‌ها" to Api.tmdbTvRow(key, "tv/top_rated") },
                    ).awaitAll().filter { it.second.isNotEmpty() }
                }
                if (r.isNotEmpty()) {
                    rows = r; sourceNote = "کاتالوگ: TMDB"
                    FrameCache.saveHome(ctx, r, sourceNote)
                    loading = false; return@withContext
                }
            }
            val ytsRows = coroutineScope {
                listOf(
                    async { "پردانلودترین‌ها" to Api.ytsRow("download_count") },
                    async { "بهترین امتیازها" to Api.ytsRow("rating") },
                    async { "محبوب‌ترین‌ها" to Api.ytsRow("like_count") },
                    async { "تازه‌ترین‌ها" to Api.ytsRow("date_added") },
                ).awaitAll().filter { it.second.isNotEmpty() }
            }
            // اگر شبکه قطع بود و کش داریم، همان کش روی صفحه می‌ماند
            if (ytsRows.isNotEmpty()) {
                rows = ytsRows
                sourceNote = "TMDB جواب نداد؛ کاتالوگ: YTS (سریال ندارد)"
                FrameCache.saveHome(ctx, ytsRows, sourceNote)
            }
            loading = false
        }
    }
    if (loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Red)
                Text("در حال گرفتن فیلم‌ها…", color = Silver, fontFamily = Vazir)
            }
        }
        return
    }
    val hero = rows.firstOrNull()?.second?.firstOrNull()
    // جای اسکرول خانه هم بین تب‌ها حفظ می‌شود
    val listState = FrameCache.homeListState ?: rememberLazyListState().also { FrameCache.homeListState = it }
    LazyColumn(Modifier.fillMaxSize(), state = listState) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("FRAME", color = Red, fontWeight = FontWeight.Black, fontSize = 27.sp,
                    letterSpacing = 3.sp)
                Spacer(Modifier.width(8.dp))
                Text("خانه", color = Color.White, fontFamily = Vazir,
                    fontWeight = FontWeight.Bold, fontSize = 19.sp)
                Spacer(Modifier.weight(1f))
                Icon(Icons.Filled.Cast, null, tint = Color.White)
                Spacer(Modifier.width(18.dp))
                Icon(Icons.Filled.Download, null, tint = Color.White)
                Spacer(Modifier.width(18.dp))
                Icon(Icons.Filled.Notifications, null, tint = Color.White)
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                listOf("همه", "سریال‌ها", "فیلم‌ها", "تازه‌ها").forEachIndexed { i, label ->
                    FilterChip(selected = chipIdx == i,
                        onClick = { chipIdx = i; FrameCache.homeChip = i },
                        label = { Text(label, fontFamily = Vazir, fontWeight = FontWeight.Bold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFF3A3A3A),
                            selectedLabelColor = Color.White,
                            containerColor = Color(0xFF1F1F1F), labelColor = Color.White),
                        border = null)
                }
            }
            Text(sourceNote, color = Color.Gray, fontFamily = Vazir, fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }
        if (continueList.isNotEmpty()) item {
            RowTitle("ادامه تماشا")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 16.dp)) {
                items(continueList) { e ->
                    Column(Modifier.width(160.dp).clickable { resume(e) }) {
                        Box {
                            NetImage(e.movie.backdrop.ifBlank { e.movie.poster },
                                Modifier.width(160.dp).height(95.dp).clip(RoundedCornerShape(10.dp)))
                            Icon(Icons.Filled.PlayCircle, null, tint = Color.White,
                                modifier = Modifier.align(Alignment.Center).size(40.dp))
                        }
                        if (e.durationMs > 0) LinearProgressIndicator(
                            progress = { (e.positionMs.toFloat() / e.durationMs).coerceIn(0f, 1f) },
                            modifier = Modifier.width(160.dp).padding(top = 4.dp), color = Red)
                        Text(e.movie.title + if (e.epLabel.isNotBlank()) " • ${e.epLabel}" else "",
                            color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold,
                            fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (favorites.isNotEmpty()) item {
            RowTitle("علاقه‌مندی‌های من")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 16.dp)) {
                items(favorites) { m -> MovieCard(m) { open(m) } }
            }
        }
        if (hero != null) item {
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                .height(500.dp).clip(RoundedCornerShape(18.dp))
                .clickable { open(hero) }) {
                NetImage(hero.backdrop.ifBlank { hero.poster }, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f)))))
                Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                    // عنوان فارسی بلند: فونت کوچک‌تر + ارتفاع خط کافی تا خط‌ها روی هم نیفتند
                    val heroTitleSize = when {
                        hero.title.length > 34 -> 27.sp
                        hero.title.length > 22 -> 32.sp
                        else -> 38.sp
                    }
                    Text(hero.title, color = Color.White, fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = heroTitleSize,
                        lineHeight = heroTitleSize * 1.45f, maxLines = 2,
                        overflow = TextOverflow.Ellipsis)
                    Text("${hero.year}  ★ ${String.format("%.1f", hero.rating)}  ${hero.genres.joinToString("، ")}",
                        color = Silver, fontFamily = Vazir)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { open(hero) }, shape = RoundedCornerShape(6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White)) {
                            Icon(Icons.Filled.PlayArrow, null, tint = Color.Black)
                            Text("پخش", color = Color.Black, fontFamily = Vazir, fontWeight = FontWeight.Bold)
                        }
                        Button(onClick = {
                            Library.toggleFavorite(ctx, hero)
                            Toast.makeText(ctx, "به لیست من اضافه شد", Toast.LENGTH_SHORT).show()
                        }, shape = RoundedCornerShape(6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xCC333333))) {
                            Icon(Icons.Filled.Add, null, tint = Color.White)
                            Text("لیست من", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        items(rows.filter { (t, _) -> when (chipIdx) {
            1 -> t.contains("سریال"); 2 -> t.contains("فیلم")
            3 -> t.contains("ترند") || t.contains("تازه"); else -> true } }) { (title, movies) ->
            RowTitle(title)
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

val GENRES = listOf(
    "همه" to 0, "اکشن" to 28, "کمدی" to 35, "درام" to 18, "ترسناک" to 27,
    "علمی‌تخیلی" to 878, "جنایی" to 80, "انیمیشن" to 16, "ماجراجویی" to 12,
    "عاشقانه" to 10749, "هیجانی" to 53,
)
val YTS_GENRES = mapOf(28 to "action", 35 to "comedy", 18 to "drama", 27 to "horror",
    878 to "sci-fi", 80 to "crime", 16 to "animation", 12 to "adventure",
    10749 to "romance", 53 to "thriller")

@Composable
fun FilterChips(options: List<String>, selected: Int, onPick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, label ->
            FilterChip(selected = i == selected, onClick = { onPick(i) },
                label = { Text(label, fontFamily = Vazir) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Red, selectedLabelColor = Color.White,
                    labelColor = Silver))
        }
    }
}


data class GenreCard(val label: String, val params: String, val c1: Long, val c2: Long, val icon: androidx.compose.ui.graphics.vector.ImageVector)

val GENRE_CARDS = listOf(
    GenreCard("درام", "&with_genres=18", 0xFF3A2A1A, 0xFF120D08, Icons.Filled.TheaterComedy),
    GenreCard("عاشقانه", "&with_genres=10749", 0xFF5A1020, 0xFF16060B, Icons.Filled.Favorite),
    GenreCard("کمدی", "&with_genres=35", 0xFF6B4A00, 0xFF1A1200, Icons.Filled.EmojiEmotions),
    GenreCard("فیلم کوتاه", "&with_runtime.lte=40", 0xFF4A2A10, 0xFF140B05, Icons.Filled.Movie),
    GenreCard("جنایی", "&with_genres=80", 0xFF40101A, 0xFF0E0508, Icons.Filled.LocalPolice),
    GenreCard("هیجان‌انگیز", "&with_genres=53", 0xFF0A2A44, 0xFF040E18, Icons.Filled.Bolt),
    GenreCard("خانوادگی", "&with_genres=10751", 0xFF4A3410, 0xFF161006, Icons.Filled.FamilyRestroom),
    GenreCard("فانتزی", "&with_genres=14", 0xFF34104A, 0xFF0E0518, Icons.Filled.AutoAwesome),
    GenreCard("اکشن", "&with_genres=28", 0xFF5A1808, 0xFF180602, Icons.Filled.SportsMartialArts),
    GenreCard("علمی‌تخیلی", "&with_genres=878", 0xFF082A4A, 0xFF020E1C, Icons.Filled.RocketLaunch),
    GenreCard("ماجراجویی", "&with_genres=12", 0xFF0E3A2A, 0xFF04120C, Icons.Filled.Explore),
    GenreCard("انیمیشن", "&with_genres=16", 0xFF144A5A, 0xFF06161C, Icons.Filled.Animation),
    GenreCard("انیمه", "&with_genres=16&with_original_language=ja", 0xFF4A1044, 0xFF16051A, Icons.Filled.Star),
    GenreCard("جنگی", "&with_genres=10752", 0xFF2E3418, 0xFF0C0E06, Icons.Filled.Shield),
    GenreCard("ترسناک", "&with_genres=27", 0xFF1A1A22, 0xFF050508, Icons.Filled.Nightlight),
    GenreCard("زندگی‌نامه", "&with_genres=36&with_keywords=5565", 0xFF3A3018, 0xFF120E06, Icons.Filled.Person),
    GenreCard("موزیکال", "&with_genres=10402", 0xFF44104A, 0xFF14041C, Icons.Filled.MusicNote),
    GenreCard("کلاسیک", "&primary_release_date.lte=1969-12-31&sort_by=vote_average.desc", 0xFF33302A, 0xFF100E0A, Icons.Filled.History),
    GenreCard("ایرانی", "&with_original_language=fa", 0xFF0E4428, 0xFF04160C, Icons.Filled.Flag),
    GenreCard("کودک و نوجوان", "&with_genres=10751,16&certification_country=US&certification.lte=PG", 0xFF14506B, 0xFF061A22, Icons.Filled.ChildCare),
    GenreCard("تاریخی", "&with_genres=36", 0xFF44331A, 0xFF161006, Icons.Filled.AccountBalance),
    GenreCard("ورزشی", "&with_keywords=6075", 0xFF0E4A1E, 0xFF041608, Icons.Filled.SportsSoccer),
    GenreCard("مستند", "&with_genres=99", 0xFF24384A, 0xFF0A121A, Icons.Filled.Videocam),
    GenreCard("معمایی", "&with_genres=9648", 0xFF1E1E3A, 0xFF08081A, Icons.Filled.Psychology),
    GenreCard("وسترن", "&with_genres=37", 0xFF5A3410, 0xFF1C1004, Icons.Filled.Landscape),
    GenreCard("موزیک", "&with_genres=10402", 0xFF2A104A, 0xFF0E041C, Icons.Filled.LibraryMusic),
)

@Composable
fun GenreCardView(g: GenreCard, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.height(104.dp).clip(RoundedCornerShape(18.dp))
        .background(Brush.horizontalGradient(listOf(Color(g.c1), Color(g.c2))))
        .clickable { onClick() }) {
        // نوار فیلم سینمایی
        Column(Modifier.align(Alignment.CenterStart).padding(start = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            repeat(5) {
                Box(Modifier.width(14.dp).height(9.dp).clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.28f)))
            }
        }
        Icon(g.icon, null, tint = Color.White.copy(alpha = 0.20f),
            modifier = Modifier.size(84.dp).align(Alignment.BottomStart).padding(start = 22.dp))
        Box(Modifier.fillMaxSize().background(
            Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)))))
        Column(Modifier.align(Alignment.CenterEnd).padding(end = 16.dp),
            horizontalAlignment = Alignment.End) {
            Text(g.label, color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 21.sp)
            Box(Modifier.padding(top = 5.dp).width(44.dp).height(3.dp)
                .clip(RoundedCornerShape(2.dp)).background(Red))
        }
    }
}

@Composable
fun SearchScreen(open: (Movie) -> Unit) {
    val ctx = LocalContext.current
    // آخرین جستجو بین تب‌ها حفظ می‌شود تا برگشت به جستجو از صفر شروع نشود
    var q by remember { mutableStateOf(FrameCache.searchQuery) }
    var results by remember { mutableStateOf(FrameCache.searchResults) }
    var loading by remember { mutableStateOf(false) }
    var showResults by remember { mutableStateOf(FrameCache.searchShowResults) }
    var resultTitle by remember { mutableStateOf(FrameCache.searchTitle) }
    var advanced by remember { mutableStateOf(false) }
    var typeIdx by remember { mutableStateOf(0) }
    var genreIdx by remember { mutableStateOf(0) }
    var yearIdx by remember { mutableStateOf(0) }
    var ratingIdx by remember { mutableStateOf(0) }
    val years = listOf(0, 2026, 2025, 2024, 2023, 2020, 2015, 2010)
    val ratings = listOf(0.0, 6.0, 7.0, 8.0)
    val scope = rememberCoroutineScope()

    fun rememberSearch() {
        FrameCache.searchQuery = q; FrameCache.searchResults = results
        FrameCache.searchTitle = resultTitle; FrameCache.searchShowResults = showResults
    }
    /** اول کش (حافظه/دیسک) فوری نشان داده می‌شود؛ تازه‌سازی بی‌صدا در پس‌زمینه. */
    fun run(cacheKey: String, title: String, block: () -> List<Movie>) {
        resultTitle = title; showResults = true
        val cached = FrameCache.loadList(ctx, cacheKey)
        if (cached != null) {
            results = cached.movies; loading = false; rememberSearch()
            if (System.currentTimeMillis() - cached.at < FrameCache.LIST_FRESH_MS) return
        } else loading = true
        scope.launch {
            val fresh = withContext(Dispatchers.IO) { block() }
            if (fresh.isNotEmpty()) {
                results = fresh
                withContext(Dispatchers.IO) { FrameCache.saveList(ctx, cacheKey, fresh) }
            } else if (cached == null) results = emptyList()
            loading = false; rememberSearch()
        }
    }
    fun searchText() {
        if (q.isBlank()) return
        run("search:$typeIdx:${q.trim().lowercase()}", "نتیجه جستجو: $q") {
            val key = Prefs.tmdbKey(ctx)
            if (typeIdx == 1) Api.tmdbSearchTv(key, q)
            else {
                val tmdb = Api.tmdbSearch(key, q)
                val yts = Api.ytsSearch(q)
                yts + tmdb.filter { t -> yts.none { it.title.equals(t.title, true) && it.year == t.year } }
            }
        }
    }
    fun applyAdvanced() {
        run("advanced:$typeIdx:$genreIdx:$yearIdx:$ratingIdx", "جستجوی پیشرفته") {
            val key = Prefs.tmdbKey(ctx)
            val isTv = typeIdx == 1
            val genreId = GENRES[genreIdx].second
            val tmdb = Api.tmdbDiscover(key, isTv, genreId, years[yearIdx], ratings[ratingIdx])
            if (tmdb.isNotEmpty() || isTv) tmdb
            else Api.ytsFilter(YTS_GENRES[genreId] ?: "", ratings[ratingIdx].toInt())
        }
    }
    fun openGenre(g: GenreCard) {
        run("genre:${g.label}:${g.params}", g.label) {
            val key = Prefs.tmdbKey(ctx)
            val list = Api.tmdbDiscoverParams(key, false, g.params)
            if (list.isNotEmpty()) list
            else Api.tmdbDiscoverParams(key, true, g.params.replace("primary_release_date", "first_air_date"))
        }
    }

    val listState = FrameCache.searchListState ?: rememberLazyListState().also { FrameCache.searchListState = it }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), state = listState,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Spacer(Modifier.height(10.dp))
            Text("جستجو فیلم و سریال", color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 26.sp,
                modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(q, { q = it; FrameCache.searchQuery = it },
                Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("نام فیلم یا سریال...", color = Color.Gray, fontFamily = Vazir) },
                leadingIcon = {
                    IconButton(onClick = { searchText() }) {
                        Icon(Icons.Filled.Search, "جستجو", tint = Color.White)
                    }
                },
                trailingIcon = {
                    IconButton(onClick = {
                        val intent = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
                        }
                        runCatching { ctx.startActivity(intent) }
                            .onFailure { Toast.makeText(ctx, "جستجوی صوتی در دسترس نیست", Toast.LENGTH_SHORT).show() }
                    }) { Icon(Icons.Filled.Mic, "جستجوی صوتی", tint = Silver) }
                },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { searchText() }),
                shape = RoundedCornerShape(50),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                    focusedBorderColor = Red, unfocusedBorderColor = Color(0xFF3A3C44),
                    focusedContainerColor = Color(0xFF141519), unfocusedContainerColor = Color(0xFF141519)))
            Spacer(Modifier.height(12.dp))
            Button(onClick = { advanced = !advanced },
                Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White)) {
                Icon(Icons.Filled.Tune, null, tint = Color.Black)
                Spacer(Modifier.width(8.dp))
                Text("جستجوی پیشرفته", color = Color.Black, fontFamily = Vazir,
                    fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            if (advanced) {
                Spacer(Modifier.height(8.dp))
                FilterChips(listOf("فیلم", "سریال"), typeIdx) { typeIdx = it }
                Text("ژانر", color = Color.Gray, fontFamily = Vazir, fontSize = 12.sp)
                FilterChips(GENRES.map { it.first }, genreIdx) { genreIdx = it }
                Text("سال", color = Color.Gray, fontFamily = Vazir, fontSize = 12.sp)
                FilterChips(years.map { if (it == 0) "همه" else it.toString() }, yearIdx) { yearIdx = it }
                Text("حداقل امتیاز", color = Color.Gray, fontFamily = Vazir, fontSize = 12.sp)
                FilterChips(ratings.map { if (it == 0.0) "همه" else "★ $it+" }, ratingIdx) { ratingIdx = it }
                Button(onClick = { applyAdvanced() },
                    colors = ButtonDefaults.buttonColors(containerColor = Red)) {
                    Text("اعمال فیلترها", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (showResults) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(resultTitle, color = Color.White, fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 19.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        showResults = false; results = emptyList(); rememberSearch()
                    }) {
                        Text("ژانرها", color = Silver, fontFamily = Vazir)
                    }
                }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Red)
                if (!loading && results.isEmpty())
                    Text("نتیجه‌ای پیدا نشد", color = Color.Gray, fontFamily = Vazir)
            }
            items(results) { m ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card)
                    .clickable { open(m) }.padding(10.dp)) {
                    NetImage(m.poster, Modifier.width(64.dp).height(92.dp).clip(RoundedCornerShape(8.dp)))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(m.title, color = Color.White, fontFamily = Vazir,
                            fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("${if (m.isTv) "سریال • " else ""}${m.year}  ★ ${String.format("%.1f", m.rating)}",
                            color = Silver, fontFamily = Vazir)
                        Text(m.genres.joinToString("، "), color = Color.Gray, fontFamily = Vazir, fontSize = 12.sp)
                    }
                }
            }
        } else {
            item {
                Text("ژانرها", color = Color.White, fontFamily = Vazir,
                    fontWeight = FontWeight.Bold, fontSize = 22.sp)
            }
            items(GENRE_CARDS.chunked(2)) { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GenreCardView(pair[0], Modifier.weight(1f)) { openGenre(pair[0]) }
                    if (pair.size > 1) GenreCardView(pair[1], Modifier.weight(1f)) { openGenre(pair[1]) }
                    else Spacer(Modifier.weight(1f))
                }
            }
        }
        item { Spacer(Modifier.height(14.dp)) }
    }
}

/** ردیف منبع: یا فقط پخش (باکس پخش آنلاین) یا فقط دانلود (باکس دانلود) */
@Composable
fun SourceRow(src: Source, playOnly: Boolean, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
        .clip(RoundedCornerShape(12.dp)).background(Card)
        .clickable { onAction() }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("${src.quality}  •  ${src.size}  •  ${src.provider}", color = Color.White,
                fontFamily = Vazir, fontWeight = FontWeight.Bold)
            Text(if (src.isDirect) "لینک مستقیم • بدون تورنت" else "سیدر: ${src.seeds}   پیر: ${src.peers}",
                color = if (src.isDirect) Color(0xFF8FE388) else Silver, fontFamily = Vazir, fontSize = 13.sp)
            Text(src.name, color = Color.Gray, fontFamily = Vazir, fontSize = 11.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (playOnly) {
            Button(onClick = onAction, colors = ButtonDefaults.buttonColors(containerColor = Red)) {
                Icon(Icons.Filled.PlayArrow, null, tint = Color.White)
                Text("پخش", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold)
            }
        } else {
            Button(onClick = onAction, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2A2A2A))) {
                Icon(Icons.Filled.Download, null, tint = Color.White)
                Spacer(Modifier.width(6.dp))
                Text("دانلود", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** دانلود آفلاین: تورنت در پس‌زمینه دانلود می‌شود و در صفحه دانلودها دیده می‌شود */
fun startOfflineDownload(ctx: android.content.Context, title: String, src: Source,
                         scope: kotlinx.coroutines.CoroutineScope) {
    if (src.isDirect) {
        // دانلود مستقیم فایل (HLS دانلود نمی‌شود؛ فقط لینک فایل مستقیم)
        if (src.url.contains(".m3u8", true)) {
            Toast.makeText(ctx, "این منبع فقط پخش مستقیم است و دانلود ندارد", Toast.LENGTH_LONG).show()
            return
        }
        Library.saveDownload(ctx, DownloadEntry(title, src.url, "", false))
        Toast.makeText(ctx, "دانلود شروع شد؛ در صفحه دانلودها ببین", Toast.LENGTH_LONG).show()
        scope.launch(Dispatchers.IO) {
            val ext = src.url.substringBefore("?").substringAfterLast(".", "mp4").take(4)
            val dest = File(ctx.filesDir, "downloads/${title.hashCode()}.$ext")
            val ok = Api.downloadFile(src.url, dest) { }
            Library.saveDownload(ctx, DownloadEntry(title, src.url, if (ok) dest.absolutePath else "", ok))
        }
        return
    }
    Library.saveDownload(ctx, DownloadEntry(title, src.magnet, "", false))
    Toast.makeText(ctx, "دانلود شروع شد؛ در صفحه دانلودها ببین", Toast.LENGTH_LONG).show()
    scope.launch(Dispatchers.IO) {
        val f = TorrentStream.start(ctx, src.magnet)
        if (f != null) {
            Library.saveDownload(ctx, DownloadEntry(title, src.magnet, f.absolutePath, false))
            while (TorrentStream.activeMagnet == src.magnet) {
                val (p, _, _) = TorrentStream.progress()
                if (p >= 0.999f) {
                    Library.saveDownload(ctx, DownloadEntry(title, src.magnet, f.absolutePath, true))
                    break
                }
                delay(3000)
            }
        }
    }
}


/**
 * دو باکس بزرگ منبع:
 * ۱) «پخش آنلاین» — فقط پخش؛ کیفیت‌های لینک مستقیم (دوبله/زیرنویس) را باز می‌کند، بدون هیچ دکمه دانلودی.
 * ۲) «دانلود» — فقط دانلود؛ دو زیرباکس «دانلود با لینک مستقیم» و «دانلود با تورنت» دارد
 *    و هر کدام لیست کیفیت/لینک خودش را باز می‌کند، بدون دکمه پخش.
 */
@Composable
fun SourceBoxes(sources: List<Source>, loading: Boolean, trailerKey: String,
                onPlay: (Source) -> Unit, onDownload: (Source) -> Unit) {
    val ctx = LocalContext.current
    var openPlay by remember(sources) { mutableStateOf(false) }
    var openDownload by remember(sources) { mutableStateOf(false) }
    var openDlDirect by remember(sources) { mutableStateOf(false) }
    var openDlTorrent by remember(sources) { mutableStateOf(false) }
    val direct = sources.filter { it.isDirect }
    val torrent = sources.filter { !it.isDirect }
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // باکس ۱: پخش آنلاین (فقط پخش)
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(Brush.horizontalGradient(listOf(Red, Color(0xFF8B0008))))
            .clickable { openPlay = !openPlay }.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(34.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("پخش آنلاین", color = Color.White, fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Text(if (loading) "در حال بررسی لینک‌ها…" else "${direct.size} کیفیت • دوبله و زیرنویس فارسی",
                        color = Color.White.copy(alpha = 0.85f), fontFamily = Vazir, fontSize = 13.sp)
                }
                Icon(if (openPlay) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = Color.White)
            }
        }
        if (openPlay) {
            if (direct.isEmpty() && !loading)
                Text("لینک پخش مستقیمی پیدا نشد.", color = Silver, fontFamily = Vazir)
            direct.forEach { src -> SourceRow(src, playOnly = true) { onPlay(src) } }
        }
        // باکس ۲: دانلود (فقط دانلود) با دو زیرباکس
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF1F1F1F))
            .clickable { openDownload = !openDownload }.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Download, null, tint = Color.White, modifier = Modifier.size(30.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("دانلود", color = Color.White, fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Text(if (loading) "در حال بررسی لینک‌ها…"
                        else "لینک مستقیم و تورنت • ${direct.size + torrent.size} لینک",
                        color = Silver, fontFamily = Vazir, fontSize = 13.sp)
                }
                Icon(if (openDownload) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = Color.White)
            }
        }
        if (openDownload) {
            // زیرباکس: دانلود با لینک مستقیم
            Box(Modifier.fillMaxWidth().padding(start = 12.dp).clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF262626))
                .clickable { openDlDirect = !openDlDirect }.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Download, null, tint = Color(0xFF8FE388), modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("دانلود با لینک مستقیم", color = Color.White, fontFamily = Vazir,
                            fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("${direct.size} کیفیت • دوبله و زیرنویس فارسی", color = Silver,
                            fontFamily = Vazir, fontSize = 12.sp)
                    }
                    Icon(if (openDlDirect) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        null, tint = Color.White)
                }
            }
            if (openDlDirect) {
                if (direct.isEmpty() && !loading)
                    Text("لینک مستقیمی برای دانلود پیدا نشد.", color = Silver, fontFamily = Vazir)
                direct.forEach { src -> SourceRow(src, playOnly = false) { onDownload(src) } }
            }
            // زیرباکس: دانلود با تورنت
            Box(Modifier.fillMaxWidth().padding(start = 12.dp).clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF262626))
                .clickable { openDlTorrent = !openDlTorrent }.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Download, null, tint = Silver, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("دانلود با تورنت", color = Color.White, fontFamily = Vazir,
                            fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("${torrent.size} منبع • کیفیت‌های مختلف", color = Silver,
                            fontFamily = Vazir, fontSize = 12.sp)
                    }
                    Icon(if (openDlTorrent) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        null, tint = Color.White)
                }
            }
            if (openDlTorrent) {
                if (torrent.isEmpty() && !loading)
                    Text("منبع تورنتی پیدا نشد.", color = Silver, fontFamily = Vazir)
                torrent.forEach { src -> SourceRow(src, playOnly = false) { onDownload(src) } }
            }
        }
        if (trailerKey.isNotBlank()) {
            OutlinedButton(onClick = {
                ctx.startActivity(Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://www.youtube.com/watch?v=" + trailerKey)))
            }, Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Filled.Movie, null, tint = Color.White)
                Spacer(Modifier.width(8.dp))
                Text("پخش تریلر", color = Color.White, fontFamily = Vazir,
                    fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
    }
}

@Composable
fun DetailScreen(movie0: Movie, onBack: () -> Unit, play: (PlayReq) -> Unit) {
    val ctx = LocalContext.current
    // جزئیات/فصل/قسمت از کش حافظه/دیسک و منبع‌ها از کش حافظه فوری می‌آیند؛
    // تازه‌سازی بی‌صدا در پس‌زمینه است و اسپینر فقط بدون کش دیده می‌شود.
    val cachedDetail = remember { FrameCache.loadDetail(ctx, movie0) }
    val cachedSources = remember { FrameCache.loadSources("movie:${movie0.id}") }
    var movie by remember { mutableStateOf(cachedDetail?.first ?: movie0) }
    var sources by remember { mutableStateOf(cachedSources ?: movie0.torrents) }
    var loading by remember { mutableStateOf(cachedDetail == null && cachedSources == null) }
    var msg by remember { mutableStateOf<String?>(null) }
    var isFav by remember { mutableStateOf(Library.isFavorite(ctx, movie0)) }
    // سریال
    var seasons by remember { mutableStateOf(cachedDetail?.second ?: emptyList()) }
    var season by remember { mutableStateOf(seasons.firstOrNull() ?: 1) }
    var episodes by remember {
        mutableStateOf(FrameCache.loadEpisodes(ctx, movie0, season) ?: emptyList())
    }
    var selectedEp by remember { mutableStateOf<Episode?>(null) }
    var epSources by remember { mutableStateOf<List<Source>>(emptyList()) }
    var epLoading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(movie0.id) {
        val detailFresh = FrameCache.detailAge(ctx, movie0) < FrameCache.DETAIL_FRESH_MS
        if (movie0.isTv) {
            if (detailFresh && episodes.isNotEmpty()) { loading = false; return@LaunchedEffect }
            withContext(Dispatchers.IO) {
                val key = Prefs.tmdbKey(ctx)
                val (full, ss) = Api.tmdbTvDetail(key, movie0)
                if (full.imdb.isNotBlank() || full.genres.isNotEmpty() || cachedDetail == null) {
                    movie = full; seasons = ss
                    FrameCache.saveDetail(ctx, full, ss)
                }
                if (season !in ss) season = ss.firstOrNull() ?: 1
                val eps = Api.tmdbEpisodes(key, full, season)
                if (eps.isNotEmpty()) {
                    episodes = eps
                    FrameCache.saveEpisodes(ctx, full, season, eps)
                }
                loading = false
            }
        } else {
            val sourcesFresh = cachedSources != null
            if (detailFresh && sourcesFresh) { loading = false; return@LaunchedEffect }
            withContext(Dispatchers.IO) {
                val key = Prefs.tmdbKey(ctx)
                val full = if (detailFresh && cachedDetail != null) cachedDetail.first
                    else Api.tmdbDetail(key, movie0)
                movie = full
                if (!detailFresh) FrameCache.saveDetail(ctx, full, emptyList())
                if (!sourcesFresh) {
                    // منبع مستقیم و Apibay موازی
                    val (addon, apibay) = coroutineScope {
                        val a = async { Api.builtInStreams(full.imdb, false) }
                        val b = async { Api.apibay("${full.title} ${full.year}") }
                        a.await() to b.await()
                    }
                    val fresh = (addon + full.torrents + apibay)
                        .distinctBy { it.url.ifBlank { it.magnet.substringBefore("&dn") } }
                        .sortedWith(Api.sourceOrder)
                    if (fresh.isNotEmpty()) {
                        sources = fresh
                        FrameCache.saveSources("movie:${movie0.id}", fresh)
                    }
                }
                loading = false
            }
        }
    }
    fun loadSeason(s: Int) {
        season = s; selectedEp = null; epSources = emptyList()
        val cachedEps = FrameCache.loadEpisodes(ctx, movie, s)
        if (cachedEps != null) { episodes = cachedEps; epLoading = false }
        else { episodes = emptyList(); epLoading = true }
        scope.launch {
            val fresh = withContext(Dispatchers.IO) { Api.tmdbEpisodes(Prefs.tmdbKey(ctx), movie, s) }
            if (fresh.isNotEmpty() && season == s) {
                episodes = fresh
                withContext(Dispatchers.IO) { FrameCache.saveEpisodes(ctx, movie, s, fresh) }
            }
            if (season == s) epLoading = false
        }
    }
    fun loadEpisode(ep: Episode) {
        selectedEp = ep
        val key = "episode:${movie.id}:${ep.season}:${ep.number}"
        val cached = FrameCache.loadSources(key)
        if (cached != null) { epSources = cached; epLoading = false; return }
        epSources = emptyList(); epLoading = true
        scope.launch {
            val fresh = withContext(Dispatchers.IO) { Api.episodeSources(movie, ep.season, ep.number) }
            epSources = fresh
            FrameCache.saveSources(key, fresh)
            epLoading = false
        }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Box(Modifier.fillMaxWidth().height(420.dp)) {
                NetImage(movie.backdrop.ifBlank { movie.poster }, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                    listOf(Color.Transparent, Bg))))
                IconButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) {
                    Icon(Icons.Filled.ArrowBack, null, tint = Color.White)
                }
                IconButton(onClick = { isFav = Library.toggleFavorite(ctx, movie) },
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                    Icon(if (isFav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, null,
                        tint = if (isFav) Color(0xFFFF5A76) else Color.White)
                }
                Row(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                    NetImage(movie.poster, Modifier.width(96.dp).height(140.dp).clip(RoundedCornerShape(10.dp)))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.align(Alignment.Bottom)) {
                        val detailTitleSize = when {
                            movie.title.length > 34 -> 19.sp
                            movie.title.length > 22 -> 21.sp
                            else -> 24.sp
                        }
                        Text(movie.title, color = Color.White, fontFamily = Vazir,
                            fontWeight = FontWeight.Bold, fontSize = detailTitleSize,
                            lineHeight = detailTitleSize * 1.45f, maxLines = 2,
                            overflow = TextOverflow.Ellipsis)
                        Text("${if (movie.isTv) "سریال • " else ""}${movie.year}  ★ ${String.format("%.1f", movie.rating)}" +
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
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFFF5C518))
                        .padding(horizontal = 8.dp, vertical = 2.dp)) {
                        Text("IMDb", color = Color.Black, fontFamily = Vazir, fontWeight = FontWeight.Bold)
                    }
                    Text(String.format("%.1f", movie.rating) + "/10", color = Color.White,
                        fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("سال", color = Silver, fontFamily = Vazir, fontSize = 12.sp)
                    Text("${movie.year}", color = Color.White, fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
                if (movie.runtime > 0) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("مدت", color = Silver, fontFamily = Vazir, fontSize = 12.sp)
                    Text("${movie.runtime} دقیقه", color = Color.White, fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("ژانر", color = Silver, fontFamily = Vazir, fontSize = 12.sp)
                    Text(movie.genres.firstOrNull() ?: "—", color = Color.White, fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceAround) {
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { isFav = Library.toggleFavorite(ctx, movie) }
                        .padding(8.dp)) {
                    Icon(if (isFav) Icons.Filled.Check else Icons.Filled.Add, null, tint = Color.White)
                    Text("لیست من", color = Silver, fontFamily = Vazir, fontSize = 12.sp)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable {
                        Toast.makeText(ctx, "امتیاز تو ثبت شد", Toast.LENGTH_SHORT).show()
                    }.padding(8.dp)) {
                    Icon(Icons.Filled.ThumbUp, null, tint = Color.White)
                    Text("امتیاز", color = Silver, fontFamily = Vazir, fontSize = 12.sp)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, movie.title + " (" + movie.year + ")")
                        }
                        ctx.startActivity(Intent.createChooser(send, "اشتراک‌گذاری"))
                    }.padding(8.dp)) {
                    Icon(Icons.Filled.Share, null, tint = Color.White)
                    Text("اشتراک‌گذاری", color = Silver, fontFamily = Vazir, fontSize = 12.sp)
                }
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp), color = Red)
            msg?.let { Text(it, color = Color(0xFFFFC46B), fontFamily = Vazir, modifier = Modifier.padding(16.dp)) }
        }

        if (movie.isTv) {
            item {
                Row(Modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    Column {
                        Text("قسمت‌ها", color = Color.White, fontFamily = Vazir,
                            fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Box(Modifier.padding(top = 6.dp).width(52.dp).height(3.dp)
                            .background(Red))
                    }
                    Text("جزئیات", color = Silver, fontFamily = Vazir, fontSize = 16.sp)
                    Text("مشابه‌ها", color = Silver, fontFamily = Vazir, fontSize = 16.sp)
                }
                Text("فصل‌ها", color = Color.White, fontFamily = Vazir,
                    fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(16.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    seasons.forEach { s ->
                        FilterChip(selected = s == season, onClick = { loadSeason(s) },
                            label = { Text("فصل $s", fontFamily = Vazir) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Red, selectedLabelColor = Color.White,
                                labelColor = Silver))
                    }
                }
                if (epLoading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp), color = Red)
            }
            items(episodes) { ep ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selectedEp?.number == ep.number) Color(0xFF26282E) else Card)
                    .clickable { loadEpisode(ep) }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    NetImage(ep.still, Modifier.width(110.dp).height(64.dp).clip(RoundedCornerShape(8.dp)))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("قسمت ${ep.number}" + if (ep.name.isNotBlank()) " • ${ep.name}" else "",
                            color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold)
                        if (ep.overview.isNotBlank())
                            Text(ep.overview, color = Color.Gray, fontFamily = Vazir, fontSize = 12.sp,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Filled.PlayCircle, null, tint = Silver)
                }
            }
            if (selectedEp != null) {
                item {
                    Text("منبع‌های فصل ${selectedEp!!.season} قسمت ${selectedEp!!.number}",
                        color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold,
                        fontSize = 18.sp, modifier = Modifier.padding(16.dp))
                }
                item {
                    val ep = selectedEp!!
                    SourceBoxes(epSources, epLoading, movie.trailer,
                        onPlay = { src -> play(PlayReq(movie, src, null, null,
                            "فصل ${ep.season} قسمت ${ep.number}", ep.season, ep.number,
                            sources = epSources)) },
                        onDownload = { src -> startOfflineDownload(ctx,
                            "${movie.title} فصل ${ep.season} قسمت ${ep.number}", src, scope) })
                }
            }
        } else {
            item {
                Spacer(Modifier.height(8.dp))
                SourceBoxes(sources, loading, movie.trailer,
                    onPlay = { src -> play(PlayReq(movie, src, null, null, sources = sources)) },
                    onDownload = { src -> startOfflineDownload(ctx, movie.title, src, scope) })
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun DownloadsScreen(playLocal: (DownloadEntry) -> Unit) {
    val ctx = LocalContext.current
    var list by remember { mutableStateOf(Library.downloads(ctx)) }
    var activeProgress by remember { mutableStateOf(0f) }
    var activeRate by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            list = Library.downloads(ctx)
            val (p, r, _) = TorrentStream.progress()
            activeProgress = p; activeRate = r
            delay(2000)
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("دانلودها", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        Text("دانلود آفلاین با تورنت انجام می‌شود؛ سرعتش به سیدر بستگی دارد و هم‌زمان فقط یک دانلود فعال است.",
            color = Color.Gray, fontFamily = Vazir, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        if (list.isEmpty())
            Text("هنوز دانلودی نداری. روی آیکن دانلود کنار هر منبع بزن.", color = Silver, fontFamily = Vazir)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list) { e ->
                val isActive = TorrentStream.activeMagnet == e.magnet && !e.done
                val file = File(e.filePath)
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Card).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(e.title, color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(when {
                            e.done -> "تمام شد • ${if (file.exists()) Api.humanSize(file.length()) else ""}"
                            isActive -> "در حال دانلود: ${(activeProgress * 100).toInt()}٪ • ${Api.humanSize(activeRate)}/s"
                            e.filePath.isNotBlank() && file.exists() -> "ناتمام • ${Api.humanSize(file.length())} گرفته شده"
                            else -> "در صف / متوقف"
                        }, color = Silver, fontFamily = Vazir, fontSize = 13.sp)
                        if (isActive) LinearProgressIndicator(progress = { activeProgress },
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp), color = Red)
                    }
                    if (e.filePath.isNotBlank() && file.exists() && file.length() > 1024 * 1024)
                        IconButton(onClick = { playLocal(e) }) {
                            Icon(Icons.Filled.PlayArrow, null, tint = Silver)
                        }
                    IconButton(onClick = {
                        if (TorrentStream.activeMagnet == e.magnet) TorrentStream.stop()
                        runCatching { file.delete() }
                        Library.removeDownload(ctx, e)
                        list = Library.downloads(ctx)
                    }) { Icon(Icons.Filled.Delete, null, tint = Color(0xFFFF8A8A)) }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(updateMsg: String?, checkUpdate: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("تنظیمات", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        Text("فریم نسخه ۲٫۹", color = Silver, fontFamily = Vazir)
        Spacer(Modifier.height(24.dp))
        OutlinedButton(onClick = checkUpdate) { Text("بررسی به‌روزرسانی", fontFamily = Vazir, color = Red) }
        updateMsg?.let { Text(it, color = Silver, fontFamily = Vazir, modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.height(24.dp))
        Text("درباره فریم", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold)
        Text("کاتالوگ فیلم و سریال با پوستر و توضیحات، پخش مستقیم و تورنت و زیرنویس فارسی؛ بدون نیاز به هیچ کلید یا حسابی.",
            color = Color.Gray, fontFamily = Vazir, fontSize = 13.sp)
        Spacer(Modifier.height(16.dp))
        Text("منبع‌ها: کاتالوگ TMDB/YTS، منبع‌های داخلی پخش مستقیم و تورنت، زیرنویس OpenSubtitles.",
            color = Color.Gray, fontFamily = Vazir, fontSize = 12.sp)
    }
}

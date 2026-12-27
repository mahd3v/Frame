package com.moviebox.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------- آنبوردینگ اولین اجرا + سؤال‌های سلیقه ----------

private data class FeaturePage(val icon: ImageVector, val title: String, val body: String)

/** سلیقهٔ نیمه‌کاره با چرخش گوشی/بازسازی اکتیویتی از دست نرود. */
private val TasteSaver = listSaver<TasteProfile, String>(
    save = { listOf(it.genres.joinToString(","), it.types.joinToString(","),
        it.languages.joinToString(","), it.moods.joinToString(","), it.freshness) },
    restore = { v ->
        fun csv(i: Int) = v.getOrElse(i) { "" }.split(",")
            .map { it.trim() }.filter { it.isNotBlank() }
        TasteProfile(csv(0), csv(1), csv(2), csv(3), v.getOrElse(4) { "" })
    },
)

private val FEATURE_PAGES = listOf(
    FeaturePage(Icons.Filled.PlayCircle, "پخش آنلاین و دانلود",
        "فیلم و سریال را همان لحظه آنلاین ببین یا دانلود کن و آفلاین تماشا کن؛ پخش آنلاین و دانلود مستقیم داخل خود برنامه است."),
    FeaturePage(Icons.Filled.Subtitles, "زیرنویس فارسی",
        "زیرنویس فارسی داخل پلیر آماده است؛ بدون گشتن دنبال فایل زیرنویس، همان‌جا انتخابش کن."),
    FeaturePage(Icons.Filled.AutoAwesome, "جستجوی هوشمند",
        "با زبان خودت بگو چه می‌خواهی ببینی؛ مثلاً «یه انیمه اکشن مثل حمله به تایتان» و فریم پیداش می‌کند."),
    FeaturePage(Icons.Filled.Favorite, "پیشنهاد شخصی",
        "اگر هوش مصنوعی فریم را فعال کنی، بر اساس سلیقه‌ات پیشنهاد می‌دهیم؛ نه همان ترند هفته برای همه."),
)

/**
 * شروع برنامه: برای نصب تازه معرفی ویژگی‌ها، بعد پرسش فعال‌سازی هوش
 * مصنوعی و پنج صفحه جدا برای سؤال‌های سلیقه. برای کاربر قدیمی که سلیقه
 * ندارد یا هوش مصنوعی‌اش خاموش است، فقط همان پرسشنامه یک بار برمی‌گردد.
 * «رد کردن» همیشه هست و سلیقه/وضعیت قبلی را پاک نمی‌کند.
 */
@Composable
fun OnboardingScreen(questionnaireOnly: Boolean = false, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val firstPage = if (questionnaireOnly) FEATURE_PAGES.size else 0
    // صفحه‌ها: معرفی، پرسش هوش مصنوعی، بعد پنج سؤال سلیقه در صفحه‌های جدا
    var page by rememberSaveable { mutableStateOf(firstPage) }
    var taste by rememberSaveable(stateSaver = TasteSaver) {
        mutableStateOf(Prefs.taste(ctx))
    }
    var finished by remember { mutableStateOf(false) }
    val questionCount = 5
    val totalPages = FEATURE_PAGES.size + 1 + questionCount
    val visiblePages = if (questionnaireOnly) 1 + questionCount else totalPages
    val visiblePage = if (questionnaireOnly) page - FEATURE_PAGES.size else page
    val hadPreviousState = remember {
        Prefs.onboardingDone(ctx) || Prefs.aiEnabled(ctx) || !Prefs.taste(ctx).isEmpty
    }

    fun finishComplete() {
        if (finished) return
        finished = true
        Prefs.completeTasteQuestionnaire(ctx, aiOn = true, t = taste)
        onDone()
    }
    fun finishSkip() {
        if (finished) return
        finished = true
        // ردکردن نباید سلیقه یا هوش مصنوعی روشن قبلی را خاموش/پاک کند.
        if (hadPreviousState) Prefs.completeTasteQuestionnaire(ctx, aiOn = null)
        else Prefs.completeTasteQuestionnaire(ctx, aiOn = false)
        onDone()
    }
    fun questionAnswered(index: Int): Boolean = when (index) {
        0 -> taste.genres.isNotEmpty()
        1 -> taste.types.isNotEmpty()
        2 -> taste.languages.isNotEmpty()
        3 -> taste.moods.isNotEmpty()
        else -> taste.freshness.isNotBlank()
    }

    Column(Modifier.fillMaxSize().background(Color.Black)
        .padding(horizontal = 22.dp, vertical = 18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("FRAME", color = Red, fontWeight = FontWeight.Black,
                fontSize = 24.sp, letterSpacing = 3.sp)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { finishSkip() }) {
                Text("رد کردن", color = Silver, fontFamily = Vazir,
                    fontWeight = FontWeight.Bold)
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                page < FEATURE_PAGES.size -> {
                    val f = FEATURE_PAGES[page.coerceIn(0, FEATURE_PAGES.lastIndex)]
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center) {
                        Box(Modifier.size(120.dp).clip(CircleShape)
                            .background(Brush.radialGradient(
                                listOf(Color(0xFFFF2B35), Color(0xFF8F0E16)))),
                            contentAlignment = Alignment.Center) {
                            Icon(f.icon, null, tint = Color.White,
                                modifier = Modifier.size(58.dp))
                        }
                        Spacer(Modifier.height(28.dp))
                        Text(f.title, color = Color.White, fontFamily = Vazir,
                            fontWeight = FontWeight.Bold, fontSize = 27.sp,
                            textAlign = TextAlign.Center)
                        Spacer(Modifier.height(14.dp))
                        Text(f.body, color = Silver, fontFamily = Vazir,
                            fontSize = 16.sp, lineHeight = 28.sp,
                            textAlign = TextAlign.Center)
                    }
                }
                page == FEATURE_PAGES.size -> {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center) {
                        Box(Modifier.size(120.dp).clip(CircleShape)
                            .background(Brush.radialGradient(
                                listOf(Color(0xFFFF2B35), Color(0xFF8F0E16)))),
                            contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.AutoAwesome, null, tint = Color.White,
                                modifier = Modifier.size(58.dp))
                        }
                        Spacer(Modifier.height(28.dp))
                        Text("مایلی هوش مصنوعی برنامه را فعال کنی؟", color = Color.White,
                            fontFamily = Vazir, fontWeight = FontWeight.Bold,
                            fontSize = 24.sp, textAlign = TextAlign.Center,
                            lineHeight = 36.sp)
                        Spacer(Modifier.height(14.dp))
                        Text("پنج سؤال کوتاه درباره سلیقه‌ات می‌پرسیم و بعد در خانه، " +
                            "پیشنهادها دقیقاً مطابق سلیقه خودت می‌شود. هر وقت خواستی " +
                            "از تنظیمات خاموشش کن یا سلیقه‌ات را عوض کن.",
                            color = Silver, fontFamily = Vazir, fontSize = 16.sp,
                            lineHeight = 28.sp, textAlign = TextAlign.Center)
                    }
                }
                else -> TasteQuestionPage(
                    index = page - FEATURE_PAGES.size - 1,
                    total = questionCount,
                    taste = taste,
                ) { taste = it }
            }
        }

        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp),
            horizontalArrangement = Arrangement.Center) {
            repeat(visiblePages) { i ->
                Box(Modifier.padding(horizontal = 3.dp)
                    .size(width = if (i == visiblePage) 22.dp else 8.dp, height = 8.dp)
                    .clip(CircleShape)
                    .background(if (i == visiblePage) Red else Color(0xFF3A3A42)))
            }
        }

        when {
            page < FEATURE_PAGES.size -> Button(
                onClick = { page++ },
                Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Red)) {
                Text("بعدی", color = Color.White, fontFamily = Vazir,
                    fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
            page == FEATURE_PAGES.size -> Column {
                Button(onClick = { page++ },
                    Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Red)) {
                    Icon(Icons.Filled.AutoAwesome, null, tint = Color.White,
                        modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("فعال کن و سؤال‌ها را بپرس", color = Color.White,
                        fontFamily = Vazir, fontWeight = FontWeight.Bold,
                        fontSize = 17.sp)
                }
                Spacer(Modifier.height(10.dp))
                Button(onClick = { finishSkip() },
                    Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF2A2A30))) {
                    Text("فعلاً نه", color = Color(0xFFC9C9CF), fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
            else -> {
                val questionIndex = page - FEATURE_PAGES.size - 1
                val answered = questionAnswered(questionIndex)
                Row(Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { page-- },
                        Modifier.weight(1f).height(56.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF2A2A30))) {
                        Text("قبلی", color = Color.White, fontFamily = Vazir,
                            fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    Button(
                        onClick = {
                            if (questionIndex == questionCount - 1) finishComplete()
                            else page++
                        },
                        enabled = answered,
                        modifier = Modifier.weight(2f).height(56.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Red,
                            disabledContainerColor = Color(0xFF3A3A42))) {
                        Text(if (questionIndex == questionCount - 1)
                                "تمام شد، بریم فیلم ببینیم" else "بعدی",
                            color = Color.White, fontFamily = Vazir,
                            fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                }
                if (!answered) {
                    Spacer(Modifier.height(8.dp))
                    Text("برای ادامه حداقل یکی را انتخاب کن",
                        color = Silver, fontFamily = Vazir, fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TasteChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick,
        label = { Text(label, fontFamily = Vazir, fontWeight = FontWeight.Bold) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = Red, selectedLabelColor = Color.White,
            containerColor = Color(0xFF1F1F1F), labelColor = Color.White),
        border = if (selected) null else
            androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF3A3A42)))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuestionBlock(title: String, options: List<Pair<String, String>>,
                          selected: List<String>, single: Boolean = false,
                          onChange: (List<String>) -> Unit) {
    Text(title, color = Color.White, fontFamily = Vazir,
        fontWeight = FontWeight.Bold, fontSize = 17.sp)
    Spacer(Modifier.height(10.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            TasteChip(label, value in selected) {
                onChange(when {
                    single -> listOf(value)
                    value in selected -> selected - value
                    else -> selected + value
                })
            }
        }
    }
    Spacer(Modifier.height(24.dp))
}

/** هر سؤال سلیقه در صفحه جدا؛ دکمه «بعدی» تا انتخاب کاربر فعال نمی‌شود. */
@Composable
private fun TasteQuestionPage(index: Int, total: Int, taste: TasteProfile,
                              onChange: (TasteProfile) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(vertical = 8.dp)) {
        Text("سلیقه‌ات چیه؟", color = Color.White, fontFamily = Vazir,
            fontWeight = FontWeight.Bold, fontSize = 24.sp)
        Text("سؤال ${index + 1} از $total؛ پیشنهادهای خانه بر همین انتخاب‌ها چیده می‌شود.",
            color = Silver, fontFamily = Vazir, fontSize = 14.sp,
            lineHeight = 24.sp)
        Spacer(Modifier.height(26.dp))
        when (index) {
            0 -> QuestionBlock("ژانر مورد علاقه‌ات چیه؟",
                SMART_GENRES.keys.map { it to it }, taste.genres) {
                onChange(taste.copy(genres = it))
            }
            1 -> QuestionBlock("بیشتر چی می‌بینی؟",
                listOf("فیلم" to "فیلم", "سریال" to "سریال", "انیمه" to "انیمه"),
                taste.types) { onChange(taste.copy(types = it)) }
            2 -> QuestionBlock("زبان یا کشور مورد علاقه‌ات؟",
                listOf("fa" to "ایرانی", "tr" to "ترکی", "ko" to "کره‌ای",
                    "ja" to "ژاپنی / انیمه", "en" to "هالیوودی"),
                taste.languages) { onChange(taste.copy(languages = it)) }
            3 -> QuestionBlock("چه حال‌وهوایی دوست داری؟",
                TASTE_MOOD_GENRES.keys.map { it to it }, taste.moods) {
                onChange(taste.copy(moods = it))
            }
            else -> QuestionBlock("جدیدها یا کلاسیک‌ها؟",
                listOf("new" to "جدیدها", "classic" to "کلاسیک‌ها",
                    "any" to "فرقی نمی‌کند"),
                listOf(taste.freshness).filter { it.isNotBlank() }, single = true) {
                onChange(taste.copy(freshness = it.firstOrNull().orEmpty()))
            }
        }
    }
}

/** سؤال‌های سلیقه؛ در آنبوردینگ و تنظیمات هر دو استفاده می‌شود. */
@Composable
fun TasteQuestions(taste: TasteProfile, onChange: (TasteProfile) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(vertical = 8.dp)) {
        Text("سلیقه‌ات چیه؟", color = Color.White, fontFamily = Vazir,
            fontWeight = FontWeight.Bold, fontSize = 24.sp)
        Text("هر چندتا که دوست داری انتخاب کن؛ پیشنهادهای خانه بر همین اساس چیده می‌شود.",
            color = Silver, fontFamily = Vazir, fontSize = 14.sp, lineHeight = 24.sp)
        Spacer(Modifier.height(22.dp))
        QuestionBlock("ژانر مورد علاقه‌ات چیه؟",
            SMART_GENRES.keys.map { it to it }, taste.genres) {
            onChange(taste.copy(genres = it))
        }
        QuestionBlock("بیشتر چی می‌بینی؟",
            listOf("فیلم" to "فیلم", "سریال" to "سریال", "انیمه" to "انیمه"),
            taste.types) { onChange(taste.copy(types = it)) }
        QuestionBlock("زبان یا کشور مورد علاقه‌ات؟",
            listOf("fa" to "ایرانی", "tr" to "ترکی", "ko" to "کره‌ای",
                "ja" to "ژاپنی / انیمه", "en" to "هالیوودی"),
            taste.languages) { onChange(taste.copy(languages = it)) }
        QuestionBlock("چه حال‌وهوایی دوست داری؟",
            TASTE_MOOD_GENRES.keys.map { it to it }, taste.moods) {
            onChange(taste.copy(moods = it))
        }
        QuestionBlock("جدیدها یا کلاسیک‌ها؟",
            listOf("new" to "جدیدها", "classic" to "کلاسیک‌ها", "any" to "فرقی نمی‌کند"),
            listOf(taste.freshness).filter { it.isNotBlank() }, single = true) {
            onChange(taste.copy(freshness = it.firstOrNull().orEmpty()))
        }
    }
}

/** صفحه «سلیقه و هوش مصنوعی» در تنظیمات: روشن/خاموش + ویرایش سلیقه. */
@Composable
fun TasteSettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var aiOn by rememberSaveable { mutableStateOf(Prefs.aiEnabled(ctx)) }
    var taste by rememberSaveable(stateSaver = TasteSaver) {
        mutableStateOf(Prefs.taste(ctx))
    }
    var saved by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Color.Black)
        .padding(horizontal = 20.dp, vertical = 14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowForward, "برگشت", tint = Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text("سلیقه و هوش مصنوعی", color = Color.White, fontFamily = Vazir,
                    fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text("پیشنهادهای خانه بر اساس همین سلیقه چیده می‌شود",
                    color = Silver, fontFamily = Vazir, fontSize = 12.sp)
            }
            Switch(checked = aiOn, onCheckedChange = {
                aiOn = it; Prefs.setAiEnabled(ctx, it)
            }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White,
                checkedTrackColor = Red, uncheckedThumbColor = Color.White,
                uncheckedTrackColor = Color(0xFF3A3A42),
                uncheckedBorderColor = Color.Transparent))
        }
        Spacer(Modifier.height(10.dp))
        if (!aiOn) {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card)
                .border(1.dp, Color(0xFF26262E), RoundedCornerShape(14.dp))
                .padding(16.dp)) {
                Text("هوش مصنوعی خاموش است؛ ردیف «پیشنهاد هوش مصنوعی برای تو» در خانه " +
                    "نشان داده نمی‌شود. روشنش کن تا بر اساس سلیقه‌ات پیشنهاد بگیری.",
                    color = Silver, fontFamily = Vazir, fontSize = 14.sp, lineHeight = 24.sp)
            }
            Spacer(Modifier.height(14.dp))
        }
        Box(Modifier.weight(1f)) { TasteQuestions(taste) { taste = it } }
        Button(onClick = {
            if (!saved) {
                saved = true
                Prefs.completeTasteQuestionnaire(ctx, aiOn = aiOn, t = taste)
                onBack()
            }
        }, Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Red)) {
            Text("ذخیره سلیقه", color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}

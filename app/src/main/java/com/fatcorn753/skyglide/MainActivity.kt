package com.fatcorn753.skyglide

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.DisposableEffect
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.roundToInt

sealed class Screen {
    data object Title : Screen()
    data object Stages : Screen()
    data object Hangar : Screen()
    data object Settings : Screen()
    data object Help : Screen()
    class Flight(val stage: StageDef, val nonce: Int = 0, val auto: Boolean = false) : Screen()
}

class MainActivity : ComponentActivity() {
    override fun onPause() { super.onPause(); SoundEngine.appPaused = true }
    override fun onResume() { super.onResume(); SoundEngine.appPaused = false }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val save = Save(getSharedPreferences("soarly", MODE_PRIVATE))
        setContent {
            var screen by remember { mutableStateOf<Screen>(Screen.Title) }
            Lang.ja = when (save.langMode) {
                1 -> true
                2 -> false
                else -> Locale.getDefault().language == "ja"
            }
            Units.imperial = save.imperial
            key(save.langMode, save.imperial) {
                Box(Modifier.fillMaxSize().background(Color(0xFFBFE3F5))) {
                    when (val s = screen) {
                        Screen.Title -> TitleScreen(save, onPlay = { screen = Screen.Stages }, onFree = { screen = Screen.Flight(FREE_STAGE) }, onWatch = { screen = Screen.Flight(FREE_STAGE, auto = true) }, onHangar = { screen = Screen.Hangar }, onSettings = { screen = Screen.Settings }, onHelp = { screen = Screen.Help })
                        Screen.Stages -> StagesScreen(save, onBack = { screen = Screen.Title }, onPick = { screen = Screen.Flight(it) })
                        Screen.Hangar -> HangarScreen(save, onBack = { screen = Screen.Title })
                        Screen.Help -> HelpScreen(save, onBack = { screen = Screen.Title })
        Screen.Settings -> SettingsScreen(save, onBack = { screen = Screen.Title })
                        is Screen.Flight -> FlightScreen(
                            stage = s.stage, nonce = s.nonce, auto = s.auto, save = save,
                            onExit = { screen = if (s.stage.free) Screen.Title else Screen.Stages },
                            onRetry = { screen = Screen.Flight(s.stage, s.nonce + 1, s.auto) },
                            onNext = { st -> screen = Screen.Flight(st) },
                        )
                    }
                }
            }
        }
    }
}

// ---------- 共通部品 ----------

private val Red = Color(0xFFE0892A)
private val RedD = Color(0xFFA9611A)
private val Green = Color(0xFF5E9B48)
private val GreenD = Color(0xFF3F6E30)
private val Blue = Color(0xFF4B6FA8)
private val BlueD = Color(0xFF334F7E)
private val Ink = Color(0xFF1E2428)

@Composable
fun BigButton(label: String, top: Color, bottom: Color, modifier: Modifier = Modifier, glyph: String? = null, onClick: () -> Unit) {
    Box(
        modifier
            .height(64.dp)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) {
        Box(Modifier.fillMaxWidth().height(60.dp).offset(y = 4.dp).background(bottom, RoundedCornerShape(20.dp)))
        Box(Modifier.fillMaxWidth().height(58.dp).background(top, RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) {
            Text2((if (glyph != null) "$glyph  " else "") + label, 19.sp, Color.White, FontWeight.Black)
        }
    }
}

@Composable
fun Text2(s: String, size: androidx.compose.ui.unit.TextUnit, color: Color, weight: FontWeight = FontWeight.Bold, align: TextAlign = TextAlign.Start, modifier: Modifier = Modifier) {
    androidx.compose.foundation.text.BasicText(s, modifier, style = TextStyle(fontSize = size, color = color, fontWeight = weight, textAlign = align))
}

@Composable
fun CoinPill(coins: Int, modifier: Modifier = Modifier) {
    Row(
        modifier.background(Color.White.copy(alpha = 0.92f), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoinDot(20.dp)
        Spacer(Modifier.width(8.dp))
        Text2("$coins", 17.sp, Ink, FontWeight.Black)
    }
}

@Composable
fun CoinDot(size: Dp) {
    Box(Modifier.size(size).background(Color(0xFFF2A81D), CircleShape), contentAlignment = Alignment.Center) {
        Box(Modifier.size(size * 0.66f).background(Color(0xFFFFD84A), CircleShape))
    }
}

@Composable
fun StarRow(n: Int, size: Dp = 20.dp) {
    Row(horizontalArrangement = spacedBy(3.dp)) {
        for (i in 1..3) Canvas(Modifier.size(size)) {
            val r = this.size.minDimension / 2f
            val path = androidx.compose.ui.graphics.Path()
            for (k in 0 until 10) {
                val a = Math.toRadians((-90 + k * 36).toDouble())
                val rr = if (k % 2 == 0) r else r * 0.45f
                val x = this.size.width / 2f + (kotlin.math.cos(a) * rr).toFloat()
                val y = this.size.height / 2f + (kotlin.math.sin(a) * rr).toFloat()
                if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path, if (i <= n) Color(0xFFFFC21A) else Color(0xFFD5DAE0))
        }
    }
}

@Composable
fun GliderIcon(g: GliderSpec, modifier: Modifier = Modifier) {
    val gfx = remember { Gfx() }
    Canvas(modifier) {
        drawIntoCanvas { c ->
            val cv = c.nativeCanvas
            val sc = this.size.minDimension / 80f
            val cx = this.size.width * 0.5f
            val cy = this.size.height * 0.5f
            drawGlider(cv, gfx, cx + 4f * sc, cy + 6f * sc, 0.75f, 0.12f, sc * 0.85f, 0, shadow = true, spec = g)
            drawGlider(cv, gfx, cx, cy, 0.75f, 0.12f, sc * 0.85f, g.color, spec = g)
        }
    }
}

@Composable
fun ScreenHeader(title: String, save: Save, onBack: () -> Unit, showCoins: Boolean = true) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onBack), contentAlignment = Alignment.Center) {
            Text2("‹", 34.sp, Ink, FontWeight.Black)
        }
        Spacer(Modifier.width(6.dp))
        Text2(title, 24.sp, Ink, FontWeight.Black, modifier = Modifier.weight(1f))
        if (showCoins) CoinPill(save.coins)
    }
}

// ---------- タイトル ----------

@Composable
fun TitleScreen(save: Save, onPlay: () -> Unit, onFree: () -> Unit, onWatch: () -> Unit, onHangar: () -> Unit, onSettings: () -> Unit, onHelp: () -> Unit) {
    val world = remember { World(STAGES[0]) }
    val glider = save.glider()
    val sim = remember(glider.id) { Sim(world, glider, demo = true).also { it.x = -120f; it.y = 520f; it.heading = 2.2f } }
    val input = remember { Input().apply { pitch = 0.25f } }
    var tick by remember { mutableLongStateOf(0L) }
    val gfx = remember { Gfx() }
    LaunchedEffect(sim) {
        var last = 0L
        while (true) {
            androidx.compose.runtime.withFrameNanos { now ->
                val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
                last = now
                sim.advance(dt, input)
                tick = now
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            @Suppress("UNUSED_VARIABLE") val tk = tick
            drawIntoCanvas { c ->
                val cv = c.nativeCanvas
                val ppm = this.size.width / 700f
                val gx = this.size.width / 2f
                val gy = this.size.height * 0.5f
                drawWorld(cv, gfx, world, emptySet(), sim.x, sim.y, gx, gy, ppm, this.size.width, this.size.height, sim.t, density)
                drawGlider(cv, gfx, gx + 20f, gy + 26f, sim.heading, sim.bank, density * 1.6f, 0, shadow = true, spec = glider)
                drawGlider(cv, gfx, gx, gy, sim.heading, sim.bank, density * 1.6f, glider.color, spec = glider)
            }
        }
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(46.dp).background(Color.White, CircleShape)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onSettings),
                    contentAlignment = Alignment.Center,
                ) { Text2("⚙", 24.sp, Ink, FontWeight.Black) }
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.size(46.dp).background(Color.White, CircleShape)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onHelp),
                    contentAlignment = Alignment.Center,
                ) { Text2("?", 24.sp, Ink, FontWeight.Black) }
                Spacer(Modifier.weight(1f))
                CoinPill(save.coins)
            }
            Spacer(Modifier.weight(0.9f))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                OutlineText("SOARLY", 56.sp, Color.White, Color(0xFF1E2428))
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text2(
                    tr("空を読んで、のんびり遠くへ", "Read the sky. Glide far."), 14.sp, Color.White, FontWeight.Bold, TextAlign.Center,
                    Modifier.background(Color(0xAA2A2F33), RoundedCornerShape(50)).padding(horizontal = 18.dp, vertical = 7.dp),
                )
            }
            Spacer(Modifier.weight(1.4f))
            BigButton(tr("あそぶ", "Play"), Red, RedD, Modifier.fillMaxWidth().padding(horizontal = 30.dp), "▶", onPlay)
            Spacer(Modifier.height(14.dp))
            BigButton(tr("フリーフライト", "Free Flight"), Green, GreenD, Modifier.fillMaxWidth().padding(horizontal = 30.dp), "◎", onFree)
            Spacer(Modifier.height(14.dp))
            BigButton(tr("格納庫", "Hangar"), Blue, BlueD, Modifier.fillMaxWidth().padding(horizontal = 30.dp), "✈", onHangar)
            Spacer(Modifier.height(14.dp))
            BigButton(tr("オート観賞", "Watch (Auto)"), Color(0xFF7B63A8), Color(0xFF5C4A82), Modifier.fillMaxWidth().padding(horizontal = 30.dp), "👁", onWatch)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun OutlineText(s: String, size: androidx.compose.ui.unit.TextUnit, color: Color, outline: Color) {
    Box {
        androidx.compose.foundation.text.BasicText(s, style = TextStyle(fontSize = size, fontWeight = FontWeight.Black, color = outline, drawStyle = Stroke(width = 14f, join = StrokeJoin.Round)))
        androidx.compose.foundation.text.BasicText(s, style = TextStyle(fontSize = size, fontWeight = FontWeight.Black, color = color))
    }
}

// ---------- ステージ選択 ----------

@Composable
fun StagesScreen(save: Save, onBack: () -> Unit, onPick: (StageDef) -> Unit) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        ScreenHeader(tr("ステージ", "Stages"), save, onBack)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = spacedBy(12.dp)) {
            items(STAGES) { st ->
                val open = save.unlocked(st.id)
                val stars = save.stars[st.id] ?: 0
                Row(
                    Modifier.fillMaxWidth().height(96.dp)
                        .background(if (open) Color.White else Color.White.copy(alpha = 0.5f), RoundedCornerShape(22.dp))
                        .clip(RoundedCornerShape(22.dp))
                        .clickable(enabled = open, interactionSource = remember { MutableInteractionSource() }, indication = null) { onPick(st) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.width(96.dp).fillMaxHeight().background(Color.White.copy(alpha = if (open) 1f else 0.5f))) {
                        for (c in st.theme.thumb) Box(Modifier.fillMaxWidth().weight(1f).background(Color(c).copy(alpha = if (open) 1f else 0.5f)))
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp), verticalArrangement = spacedBy(4.dp)) {
                        Text2("${st.id}. ${tr(st.ja, st.en)}", 20.sp, if (open) Ink else Color(0xFF5E6E78), FontWeight.Black)
                        val wm = when (st.windMode) { WindMode.TAIL -> tr("追い風", "Tailwind"); WindMode.CROSS -> tr("横風", "Crosswind"); WindMode.HEAD -> tr("向かい風", "Headwind") }
                        Text2("${Units.dist(st.km * 1000f)} ・ $wm ${Units.speed(st.windMs)} ${Units.speedUnit()}", 12.sp, Color(0xFF8A939A), FontWeight.Medium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StarRow(stars, 20.dp)
                            if (st.checkpoints > 0) {
                                Spacer(Modifier.width(8.dp))
                                Text2(tr("チェックポイント ${st.checkpoints}", "Checkpoints ${st.checkpoints}"), 11.sp, Color(0xFF6B5A00), FontWeight.Bold, modifier = Modifier.background(Color(0xFFFFE15A), RoundedCornerShape(50)).padding(horizontal = 9.dp, vertical = 3.dp))
                            }
                        }
                    }
                    if (open) {
                        Box(Modifier.padding(end = 14.dp).size(40.dp).background(Color(st.playColor), CircleShape), contentAlignment = Alignment.Center) {
                            Text2("▶", 16.sp, Color.White, FontWeight.Black)
                        }
                    } else {
                        Column(Modifier.padding(end = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text2("🔒", 20.sp, Color(0xFF5E6E78))
                            Text2(tr("未クリア", "Locked"), 10.sp, Color(0xFF5E6E78), FontWeight.Bold)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

// ---------- 格納庫 ----------

@Composable
fun HangarScreen(save: Save, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        ScreenHeader(tr("格納庫", "Hangar"), save, onBack)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = spacedBy(14.dp)) {
            items(GLIDERS) { g ->
                val own = g.id in save.owned
                val sel = save.selected == g.id
                Row(
                    Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(22.dp))
                        .then(if (sel) Modifier.border(3.dp, Blue, RoundedCornerShape(22.dp)) else Modifier)
                        .padding(16.dp),
                ) {
                    Box(Modifier.size(100.dp).background(Color(0xFF8FD05C), RoundedCornerShape(18.dp))) {
                        GliderIcon(g, Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f), verticalArrangement = spacedBy(5.dp)) {
                        Text2(g.name, 20.sp, Ink, FontWeight.Black)
                        Text2(g.note(), 12.sp, Color(0xFF8A939A), FontWeight.Medium)
                        StatBar(tr("滑空比", "L/D"), g.realLd / 70f, Color(g.color), "${g.realLd.roundToInt()}")
                        StatBar(tr("速度", "Speed"), (g.vKmh - 70f) / 50f, Color(g.color), "${Units.speed(g.vBest)} ${Units.speedUnit()}")
                        StatBar(tr("翼幅", "Span"), g.spanM / 32f, Color(g.color), if (Units.imperial) "%.0f ft".format(g.spanM * 3.28084f) else "%.1f m".format(g.spanM))
                        Spacer(Modifier.height(2.dp))
                        when {
                            sel -> Text2(tr("使用中", "In use"), 15.sp, Blue, FontWeight.Black)
                            own -> BigButtonSmall(tr("えらぶ", "Select"), Blue, BlueD) { save.select(g.id) }
                            else -> BigButtonSmall("●  ${g.price}", Color(0xFFE09A12), Color(0xFF9A6A08), enabled = save.coins >= g.price) { save.buy(g) }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

@Composable
fun BigButtonSmall(label: String, top: Color, bottom: Color, enabled: Boolean = true, onClick: () -> Unit) {
    val a = if (enabled) 1f else 0.45f
    Box(Modifier.height(40.dp).width(110.dp).clickable(enabled = enabled, interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)) {
        Box(Modifier.fillMaxSize().offset(y = 3.dp).background(bottom.copy(alpha = a), RoundedCornerShape(16.dp)))
        Box(Modifier.fillMaxWidth().height(37.dp).background(top.copy(alpha = a), RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
            Text2(label, 15.sp, Color.White, FontWeight.Black)
        }
    }
}

@Composable
fun StatBar(label: String, v: Float, color: Color, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text2(label, 11.sp, Color(0xFF8A939A), FontWeight.Medium, modifier = Modifier.width(38.dp))
        Box(Modifier.weight(1f).height(7.dp).background(Color(0xFFE8EAEF), RoundedCornerShape(50))) {
            Box(Modifier.fillMaxWidth(v.coerceIn(0.05f, 1f)).fillMaxHeight().background(color, RoundedCornerShape(50)))
        }
        Text2(value, 11.sp, Ink, FontWeight.Bold, TextAlign.End, Modifier.width(64.dp))
    }
}

// ---------- 遊び方 ----------

@Composable
fun HelpScreen(save: Save, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val items = listOf(
        tr("ゴールを目指す", "Reach the goal") to tr(
            "ウィンチ(地上の車)に引かれて上昇し、離脱してからは風と上昇気流だけで飛びます。ゴールの円の中に静かに降りれば成功で、着いたあとは少し滑って止まります。強く降りたり、水に落ちたり、ゴールの手前で降りると失敗です。星は成功で 1 つ、早く着くほど最大 3 つです。",
            "A ground winch tows you up. After release you fly on wind and thermals alone. Land gently inside the goal circle, then roll to a stop. Hard landings, water, or landing short count as a fail. You earn 1 star for landing, up to 3 for a faster time.",
        ),
        tr("傾ける(画面下の ‹ ›)", "Bank (‹ › at the bottom)") to tr(
            "左右のボタンを押している間、その向きに傾いて旋回します。機体の上の目盛りが今の傾き。深く傾けるほど小さく回れますが、沈む速さも増えます。",
            "Hold a button to bank and turn that way. The dial above the glider shows the angle. Steeper banks turn tighter but sink faster.",
        ),
        tr("ピッチ(右のバー)", "Pitch (right bar)") to tr(
            "速度を決めます。「最良」の位置がいちばん遠くへ滑れます。速くすると風に負けにくく、遅くすると沈みにくい代わりに、遅すぎると失速して急に沈みます。",
            "Sets your speed. “Best” glides farthest. Faster fights headwind; slower sinks less, but too slow stalls and drops fast.",
        ),
        tr("離脱 / ブレーキ", "Release / Brake") to tr(
            "離脱: ウィンチのワイヤーを外します。ピッチで速度を保たないとワイヤーが切れることがあります。ブレーキ: 押している間スポイラーを開いて、急に降下します(高すぎるとき用)。",
            "Release: drop the winch cable. Keep the speed right or the cable can snap. Brake: hold to open the spoilers and descend steeply when you are too high.",
        ),
        tr("上昇気流(白い輪)", "Thermals (white rings)") to tr(
            "輪の中で旋回すると上昇します。時間とともに風下へ流れ、やがて消えます。濃い輪は下降気流、雨の下では大きく沈みます。",
            "Circle inside a ring to climb. Thermals drift downwind and fade away. Dark rings are sinking air; rain sinks you hard.",
        ),
        tr("計器の見かた", "Instruments") to tr(
            "左下: 速度。中央: 昇降計(+ 上昇 / − 降下、「Ave.」は少し前からの平均)。右下: 海抜高度と、地面からの高さ(AGL)。左のバー「滑空比」: 赤い印より上なら今の高度でゴールに届きます。",
            "Bottom left: speed. Center: vario (+ climb / − sink, “Ave.” is a recent average). Bottom right: altitude and height above ground (AGL). Left “L/D” bar: above the red mark means you can reach the goal.",
        ),
        tr("地図と矢印", "Map and arrow") to tr(
            "左上の丸い地図に、スタート・ゴール・上昇気流が出ます。画面の紫の矢印はゴールの方向と距離。上のバーは進み具合です。",
            "The round map (top left) shows start, goal and thermals. The purple arrow points to the goal with distance. The top bar is your progress.",
        ),
        tr("コインと格納庫", "Coins and Hangar") to tr(
            "飛びながらコインを集めると、格納庫で機体を買えます。機体ごとに滑空比・速度・得意な飛び方が違います。右上の ×1 は時間を速めるボタンです。",
            "Collect coins in flight to buy gliders in the Hangar. Each glider differs in glide ratio, speed and handling. The ×1 button (top right) speeds up time.",
        ),
    )
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        ScreenHeader(tr("遊び方", "How to play"), save, onBack, showCoins = false)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = spacedBy(12.dp)) {
            for ((h, b) in items) {
                Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(18.dp)).padding(16.dp), verticalArrangement = spacedBy(6.dp)) {
                    Text2(h, 16.sp, Ink, FontWeight.Black)
                    Text2(b, 14.sp, Color(0xFF5E6E78), FontWeight.Medium)
                }
            }
        }
    }
}

// ---------- 設定 ----------

@Composable
fun SettingsScreen(save: Save, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        ScreenHeader(tr("設定", "Settings"), save, onBack, showCoins = false)
        Column(Modifier.padding(16.dp), verticalArrangement = spacedBy(18.dp)) {
            Text2(tr("言語", "Language"), 14.sp, Color(0xFF5E6E78))
            Row(horizontalArrangement = spacedBy(10.dp)) {
                Choice(tr("自動", "Auto"), save.langMode == 0) { save.chooseLang(0) }
                Choice("日本語", save.langMode == 1) { save.chooseLang(1) }
                Choice("English", save.langMode == 2) { save.chooseLang(2) }
            }
            Text2(tr("効果音", "Sound"), 14.sp, Color(0xFF5E6E78))
            Row(horizontalArrangement = spacedBy(10.dp)) {
                Choice(tr("オン", "On"), save.sound) { save.chooseSound(true) }
                Choice(tr("オフ", "Off"), !save.sound) { save.chooseSound(false) }
            }
            Text2(tr("単位", "Units"), 14.sp, Color(0xFF5E6E78))
            Row(horizontalArrangement = spacedBy(10.dp)) {
                Choice(tr("メートル (m, km/h)", "Metric (m, km/h)"), !save.imperial) { save.chooseImperial(false) }
                Choice(tr("フィート (ft, mph)", "Imperial (ft, mph)"), save.imperial) { save.chooseImperial(true) }
            }
            Spacer(Modifier.height(8.dp))
            Text2(
                tr("進行状況は端末の中に保存されます。アカウント登録は不要です。", "Progress is saved on this device. No account needed."),
                13.sp, Color(0xFF5E6E78), FontWeight.Medium,
            )
        }
    }
}

@Composable
fun Choice(label: String, on: Boolean, onClick: () -> Unit) {
    Text2(
        label, 14.sp, if (on) Color.White else Ink, FontWeight.Bold, TextAlign.Center,
        Modifier.background(if (on) Blue else Color.White, RoundedCornerShape(50))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

// ---------- 飛行 ----------

class FlightResult(
    val success: Boolean, val stars: Int, val time: Float, val coins: Int, val bonus: Int,
    val reason: String, val flown: Float, val first: Boolean, val free: Boolean,
)

fun fmtTime(s: Float): String {
    val t = s.toInt()
    return "%d:%02d".format(t / 60, t % 60)
}

@Composable
fun FlightScreen(stage: StageDef, nonce: Int, auto: Boolean, save: Save, onExit: () -> Unit, onRetry: () -> Unit, onNext: (StageDef) -> Unit) {
    val glider = remember(nonce) { save.glider() }
    val world = remember(stage) { World(stage) }
    val sim = remember(nonce, stage) { Sim(world, glider) }
    val input = remember(nonce, stage) { Input() }
    val bot = remember(nonce, stage) { Autopilot(world) }
    val gfx = remember { Gfx() }
    var paused by remember { mutableStateOf(false) }
    var tick by remember { mutableLongStateOf(0L) }
    var result by remember(nonce, stage) { mutableStateOf<FlightResult?>(null) }
    val density = LocalDensity.current
    val insT = WindowInsets.safeDrawing.getTop(density).toFloat()
    val insB = WindowInsets.safeDrawing.getBottom(density).toFloat()

    BackHandler { if (result == null) paused = !paused else onExit() }

    val sound = remember { SoundEngine() }
    DisposableEffect(Unit) {
        sound.start()
        onDispose { sound.release() }
    }

    LaunchedEffect(sim, paused) {
        if (paused) return@LaunchedEffect
        var last = 0L
        while (!sim.done) {
            androidx.compose.runtime.withFrameNanos { now ->
                val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
                last = now
                if (auto) bot.control(sim, input, dt * input.speedMul)
                sim.advance(dt * input.speedMul, input)
                sound.update(sim, save.sound && input.speedMul == 1, paused)
                tick = now
            }
        }
        if (result == null) {
            val ok = sim.phase == Phase.LANDED
            val stars = sim.stars()
            val before = save.stars[stage.id] ?: 0
            var bonus = 0
            if (ok && !stage.free) bonus = if (before == 0) 30 + 10 * stars else 10 + 5 * maxOf(0, stars - before)
            if (!auto) {
                save.addCoins(sim.coins + bonus)
                if (ok && !stage.free) save.setStars(stage.id, stars)
            }
            result = FlightResult(ok, stars, sim.flyTime + sim.releaseT, sim.coins, bonus, sim.failReason, sim.flown, before == 0, stage.free)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(sim, insT, insB) {
                val lay = HudLayout(size.width.toFloat(), size.height.toFloat(), density.density, insT, insB)
                val roles = HashMap<androidx.compose.ui.input.pointer.PointerId, Int>()
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent()
                        var left = false
                        var right = false
                        var brake = false
                        for (c in ev.changes) {
                            if (c.pressed && !c.previousPressed) {
                                roles[c.id] = lay.role(c.position.x, c.position.y, sim.phase == Phase.WINCH)
                                // オート中は操縦系の操作を受け付けない(一時停止と倍速だけ)
                                if (auto && (roles[c.id] ?: 0) !in intArrayOf(4, 5)) roles[c.id] = 0
                                if (roles[c.id] == 6) input.release = true
                            }
                            val role = roles[c.id] ?: 0
                            if (!c.pressed) {
                                if (c.previousPressed) {
                                    if (role == 4 && result == null) paused = true
                                    if (role == 5) input.speedMul = when (input.speedMul) { 1 -> 2; 2 -> 4; else -> 1 }
                                }
                                roles.remove(c.id)
                                c.consume()
                                continue
                            }
                            when (role) {
                                1 -> left = true
                                2 -> right = true
                                7 -> brake = true
                                3 -> input.pitch = lay.pitchFromY(c.position.y)
                            }
                            c.consume()
                        }
                        if (!auto) {
                            input.bank = (if (right) 1f else 0f) - (if (left) 1f else 0f)
                            input.brake = brake
                        }
                    }
                }
            },
        ) {
            @Suppress("UNUSED_VARIABLE") val tk = tick
            val lay = HudLayout(size.width, size.height, this.density, insT, insB)
            val hint = if (auto) tr("オート操縦で飛行中", "Autopilot flying") else if (stage.id == 1 && sim.phase == Phase.FLY) {
                when {
                    sim.bankedT < 0f && sim.flyTime < 40f -> tr("画面の下の左右を押して傾けよう", "Press left or right at the bottom to bank")
                    sim.bankedT >= 0f && sim.flyTime < sim.bankedT + 14f -> tr("白い輪の中で旋回して高度を稼ごう", "Circle inside the white rings to climb")
                    else -> null
                }
            } else null
            drawIntoCanvas { c -> drawFlightFrame(c.nativeCanvas, gfx, sim, input, lay, hint, paused) }
        }

        if (paused && result == null) {
            Overlay {
                Card {
                    Text2(tr("一時停止", "Paused"), 26.sp, Ink, FontWeight.Black)
                    Spacer(Modifier.height(18.dp))
                    BigButton(tr("再開", "Resume"), Red, RedD, Modifier.fillMaxWidth()) { paused = false }
                    Spacer(Modifier.height(12.dp))
                    BigButton(tr("やりなおす", "Restart"), Green, GreenD, Modifier.fillMaxWidth()) { onRetry() }
                    Spacer(Modifier.height(12.dp))
                    BigButton(if (stage.free) tr("タイトルへ", "Title") else tr("ステージ選択", "Stages"), Blue, BlueD, Modifier.fillMaxWidth()) { onExit() }
                }
            }
        }
        val r = result
        if (r != null) {
            Overlay {
                Card {
                    Text2(
                        if (r.success) tr("着陸成功!", "Landed!") else tr("不時着", "Outlanded"),
                        28.sp, if (r.success) Green else Color(0xFFD23E1E), FontWeight.Black,
                    )
                    if (!r.success && r.reason.isNotEmpty()) Text2(r.reason, 13.sp, Color(0xFF5E6E78), FontWeight.Medium, TextAlign.Center)
                    if (!r.free) {
                        Spacer(Modifier.height(10.dp))
                        StarRow(r.stars, 38.dp)
                    }
                    Spacer(Modifier.height(14.dp))
                    ResultRow(tr("飛行時間", "Time"), fmtTime(r.time))
                    ResultRow(tr("飛行距離", "Distance"), Units.dist(r.flown))
                    ResultRow(tr("集めたコイン", "Coins collected"), "${r.coins}")
                    if (r.bonus > 0) ResultRow(tr("クリアボーナス", "Clear bonus"), "+${r.bonus}")
                    Spacer(Modifier.height(18.dp))
                    val next = STAGES.firstOrNull { it.id == stage.id + 1 }
                    if (r.success && next != null) {
                        BigButton(tr("つぎのステージ", "Next stage"), Red, RedD, Modifier.fillMaxWidth()) { onNext(next) }
                        Spacer(Modifier.height(12.dp))
                    }
                    BigButton(tr("もういちど", "Retry"), Green, GreenD, Modifier.fillMaxWidth()) { onRetry() }
                    Spacer(Modifier.height(12.dp))
                    BigButton(if (stage.free) tr("タイトルへ", "Title") else tr("ステージ選択", "Stages"), Blue, BlueD, Modifier.fillMaxWidth()) { onExit() }
                }
            }
        }
    }
}

@Composable
fun ResultRow(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text2(k, 15.sp, Color(0xFF5E6E78), FontWeight.Medium, modifier = Modifier.weight(1f))
        Text2(v, 16.sp, Ink, FontWeight.Black)
    }
}

@Composable
fun Overlay(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color(0x99101820)).pointerInput(Unit) { detectTapGestures { } }.windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
fun Card(content: @Composable () -> Unit) {
    Column(
        Modifier.padding(28.dp).fillMaxWidth().background(Color.White, RoundedCornerShape(28.dp)).padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}

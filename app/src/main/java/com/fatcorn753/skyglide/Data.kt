package com.fatcorn753.skyglide

import kotlin.math.*

object Noise {
    fun hash(ix: Int, iy: Int, seed: Int): Float {
        var h = ix * 374761393 + iy * 668265263 + seed * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFF) / 65535f
    }

    fun value(x: Float, y: Float, seed: Int): Float {
        val x0 = floor(x).toInt()
        val y0 = floor(y).toInt()
        val fx = x - x0
        val fy = y - y0
        val sx = fx * fx * (3f - 2f * fx)
        val sy = fy * fy * (3f - 2f * fy)
        val a = hash(x0, y0, seed)
        val b = hash(x0 + 1, y0, seed)
        val c = hash(x0, y0 + 1, seed)
        val d = hash(x0 + 1, y0 + 1, seed)
        val top = a + (b - a) * sx
        val bot = c + (d - c) * sx
        return top + (bot - top) * sy
    }

    fun fbm(x: Float, y: Float, seed: Int, oct: Int): Float {
        var s = 0f
        var a = 0.5f
        var f = 1f
        var n = 0f
        for (i in 0 until oct) {
            s += a * value(x * f, y * f, seed + i * 131)
            n += a
            a *= 0.5f
            f *= 2f
        }
        return s / n
    }
}

fun clamp01(v: Float) = if (v < 0f) 0f else if (v > 1f) 1f else v
fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
fun smooth(a: Float, b: Float, v: Float): Float {
    val t = clamp01((v - a) / (b - a))
    return t * t * (3f - 2f * t)
}

/** 実在のグライダーをモデルにした機体。数値は公表値のおおよそ(ゲーム用に丸めている)。 */
data class GliderSpec(
    val id: Int,
    val name: String,
    val noteJa: String,
    val noteEn: String,
    val realLd: Float,    // 最大滑空比
    val vKmh: Float,      // 最適滑空速度
    val spanM: Float,     // 翼幅
    val price: Int,
    val color: Int,
    val shapeChord: Float = 1f,
    val tail: Int = 0,      // 0 水平尾翼 / 1 T 尾翼
    val taper: Float = 0.85f, // 翼端の弦長比
    val body: Float = 1f,
    val seats: Int = 1,
    val boom: Float = 0.6f,         // 尾部の細さ(胴体前部に対する比)
    val winglet: Boolean = false,
    val strut: Boolean = false,     // 翼を支える支柱
    val elliptic: Boolean = false,  // 翼端が丸い楕円翼
) {
    /** ゲーム内の滑空比。実機の差を縮めてステージが破綻しないようにしている。 */
    val ldMax get() = 14f + 0.58f * realLd
    val vBest get() = vKmh / 3.6f
    val maxBankDeg get() = 50f - 0.35f * spanM
    val bankRateDeg get() = (75f - 1.9f * spanM).coerceIn(25f, 60f)
    val span get() = (spanM / 17f).coerceAtMost(1.5f)
    val chord get() = shapeChord
    fun note() = tr(noteJa, noteEn)
}

val GLIDERS = listOf(
    GliderSpec(0, "SGS 2-33", "素直で安定した練習機", "Stable, forgiving trainer", 23f, 88f, 15.5f, 0, 0xFFE0892A.toInt(), shapeChord = 1.3f, taper = 0.95f, seats = 2, boom = 0.4f, body = 1.1f),
    GliderSpec(1, "ASK 13", "往年の複座練習機", "Classic two-seat trainer", 28f, 85f, 16.0f, 25, 0xFFD2432E.toInt(), shapeChord = 1.15f, taper = 0.9f, seats = 2),
    GliderSpec(2, "ASK 21", "定番の複座。バランスが良い", "The all-round two-seater", 34f, 95f, 17.0f, 60, 0xFF2D4FC8.toInt(), shapeChord = 1.0f, taper = 0.8f, seats = 2),
    GliderSpec(3, "Discus 2", "軽快な 15m 級レーサー", "Nimble 15 m racer", 43f, 100f, 15.0f, 110, 0xFF2FA05A.toInt(), shapeChord = 0.9f, taper = 0.6f, winglet = true, elliptic = true),
    GliderSpec(4, "ASG 29", "高性能な 18m 級", "High-performance 18 m", 52f, 105f, 18.0f, 180, 0xFF7C3FC2.toInt(), shapeChord = 0.8f, tail = 1, taper = 0.55f, body = 1.1f, winglet = true, elliptic = true),
    GliderSpec(5, "Eta", "超長翼の究極機", "Ultra-long-wing ultimate", 70f, 110f, 30.9f, 260, 0xFFE8A81A.toInt(), shapeChord = 0.55f, tail = 1, taper = 0.45f, body = 1.2f, elliptic = true),
)

class Theme(
    val groundA: Int,
    val groundB: Int,
    val sand: Int,
    val water: Int,
    val rock: Int,
    val snow: Int,
    val tree: Int,
    val thumb: IntArray,
    val buildings: Boolean,
)

val THEME_GRASS = Theme(
    0xFF8FD45A.toInt(), 0xFF84CC4F.toInt(), 0xFFEBD9A2.toInt(), 0xFF4AA8E0.toInt(),
    0xFF8A8F8C.toInt(), 0xFFF2F6FA.toInt(), 0xFF2E7D3A.toInt(),
    intArrayOf(0xFFC9A67B.toInt(), 0xFF9BD861.toInt(), 0xFF43B0E8.toInt()), false,
)
val THEME_FOOT = Theme(
    0xFFE0C063.toInt(), 0xFFD6B558.toInt(), 0xFFEBD9A2.toInt(), 0xFF4F78D4.toInt(),
    0xFFB56F58.toInt(), 0xFFF2F6FA.toInt(), 0xFF2F7A3C.toInt(),
    intArrayOf(0xFFFFE7D6.toInt(), 0xFFBC7060.toInt(), 0xFFDDB454.toInt(), 0xFF5D86D8.toInt()), true,
)
val THEME_ALPS = Theme(
    0xFF7FB35A.toInt(), 0xFF75A951.toInt(), 0xFFD9D3C0.toInt(), 0xFF6FBDE3.toInt(),
    0xFF8B9299.toInt(), 0xFFF4F8FC.toInt(), 0xFF2A6B3C.toInt(),
    intArrayOf(0xFF9BA8B5.toInt(), 0xFFF2F6FA.toInt(), 0xFF7CC4E4.toInt()), false,
)
val THEME_LAKE = Theme(
    0xFF93D86B.toInt(), 0xFF88CF60.toInt(), 0xFFEBD9A2.toInt(), 0xFF3F9FE0.toInt(),
    0xFF8A8F8C.toInt(), 0xFFF2F6FA.toInt(), 0xFF2E7D3A.toInt(),
    intArrayOf(0xFFE0E4DC.toInt(), 0xFFBB9E94.toInt(), 0xFFD6CFA0.toInt(), 0xFF8EAEE0.toInt()), false,
)

enum class Route { ONE_WAY, TRIANGLE, CIRCUIT, FREE }
enum class WindMode { TAIL, CROSS, HEAD }

class StageDef(
    val id: Int,
    val ja: String,
    val en: String,
    val km: Float,
    val route: Route,
    val windMode: WindMode,
    val windKmh: Int,
    val theme: Theme,
    val seed: Int,
    val dirDeg: Float,
    val base: Float,
    val amp: Float,
    val scale: Float,
    val ridge: Float = 0f,
    val waterBias: Float = 0f,
    val riverW: Float = 0f,
    val trees: Float = 0.35f,
    val thermalP: Float = 0.8f,
    val thermalStr: Float = 3.2f,
    val sinkP: Float = 0.2f,
    val rainP: Float = 0f,
    val cloudAbove: Float = 1700f,
    val snowLine: Float = 99999f,
    val rockLine: Float = 99999f,
    val playColor: Int = 0xFFF0623E.toInt(),
) {
    val checkpoints get() = when (route) {
        Route.TRIANGLE -> 2
        Route.CIRCUIT -> 3
        else -> 0
    }
    val windMs get() = windKmh / 3.6f
    val free get() = route == Route.FREE
    val parTime2 get() = km * 1000f / 14f
    val parTime3 get() = km * 1000f / 20f
}

val FREE_STAGE = StageDef(
    0, "フリーフライト", "Free Flight", 0f, Route.FREE, WindMode.CROSS, 12, THEME_GRASS, 777, 0f,
    90f, 120f, 2500f, ridge = 80f, waterBias = 0.25f, riverW = 0.02f, trees = 0.4f,
    thermalP = 0.75f, thermalStr = 3.3f, sinkP = 0.25f, cloudAbove = 1800f, rockLine = 330f,
)

val STAGES = listOf(
    StageDef(1, "そよ風の野原", "Breeze Meadow", 14.0f, Route.ONE_WAY, WindMode.TAIL, 11, THEME_GRASS, 11, 0f,
        90f, 25f, 2500f, trees = 0.30f, thermalP = 0.85f, thermalStr = 3.3f, sinkP = 0.15f),
    StageDef(2, "森をこえて", "Over the Woods", 19.2f, Route.ONE_WAY, WindMode.TAIL, 14, THEME_GRASS, 22, 25f,
        90f, 90f, 2200f, trees = 0.62f, thermalP = 0.8f, thermalStr = 3.4f, sinkP = 0.2f),
    StageDef(3, "水辺の道", "Waterside Run", 23.2f, Route.ONE_WAY, WindMode.CROSS, 18, THEME_GRASS, 33, -30f,
        80f, 45f, 2600f, waterBias = 0.2f, riverW = 0.03f, trees = 0.4f, thermalP = 0.75f, thermalStr = 3.4f, sinkP = 0.25f),
    StageDef(4, "ふもとの里", "Foothill Villages", 26.1f, Route.ONE_WAY, WindMode.CROSS, 18, THEME_FOOT, 44, 40f,
        200f, 140f, 3000f, ridge = 110f, trees = 0.35f, thermalP = 0.7f, thermalStr = 3.5f, sinkP = 0.25f,
        cloudAbove = 1800f, rockLine = 380f, playColor = 0xFF7B4FB8.toInt()),
    StageDef(5, "尾根づたい", "Ridge Run", 30.2f, Route.ONE_WAY, WindMode.HEAD, 22, THEME_FOOT, 55, -20f,
        250f, 190f, 3200f, ridge = 220f, trees = 0.3f, thermalP = 0.65f, thermalStr = 3.8f, sinkP = 0.3f,
        cloudAbove = 2000f, rockLine = 480f, playColor = 0xFF7B4FB8.toInt()),
    StageDef(6, "白い稜線", "White Crest", 34.0f, Route.ONE_WAY, WindMode.CROSS, 25, THEME_ALPS, 66, 70f,
        350f, 220f, 3400f, ridge = 330f, trees = 0.35f, thermalP = 0.6f, thermalStr = 4.0f, sinkP = 0.3f,
        rainP = 0.04f, cloudAbove = 2300f, snowLine = 900f, rockLine = 640f, playColor = 0xFFDE4545.toInt()),
    StageDef(7, "旗めぐり", "Flag Tour", 27.6f, Route.TRIANGLE, WindMode.CROSS, 14, THEME_GRASS, 77, 15f,
        90f, 70f, 2300f, trees = 0.45f, thermalP = 0.9f, thermalStr = 3.6f, sinkP = 0.15f),
    StageDef(8, "ぐるり湖畔", "Lakeside Loop", 26.9f, Route.TRIANGLE, WindMode.CROSS, 18, THEME_LAKE, 88, -50f,
        70f, 40f, 2600f, waterBias = 0.45f, riverW = 0.02f, trees = 0.4f, thermalP = 0.75f, thermalStr = 3.4f, sinkP = 0.25f),
    StageDef(9, "峰の周回路", "Peak Circuit", 36.0f, Route.CIRCUIT, WindMode.CROSS, 20, THEME_FOOT, 99, 0f,
        250f, 200f, 3100f, ridge = 240f, trees = 0.3f, thermalP = 0.65f, thermalStr = 3.8f, sinkP = 0.3f,
        cloudAbove = 2100f, rockLine = 500f, playColor = 0xFF7B4FB8.toInt()),
)

class Settings(var ja: Boolean, var imperial: Boolean)

/** ja/en 切り替え。日本語端末なら日本語。 */
object Lang {
    var ja: Boolean = true
}

fun tr(ja: String, en: String) = if (Lang.ja) ja else en

object Units {
    var imperial = false
    fun alt(m: Float) = if (imperial) "${(m * 3.28084f).roundToInt()}" else "${m.roundToInt()}"
    fun altUnit() = if (imperial) "ft" else "m"
    fun speed(ms: Float) = if (imperial) "${(ms * 2.23694f).roundToInt()}" else "${(ms * 3.6f).roundToInt()}"
    fun speedUnit() = if (imperial) "mph" else "km/h"
    fun dist(m: Float): String =
        if (imperial) "%.1f mi".format(m / 1609.34f) else "%.1f km".format(m / 1000f)
    fun vario(ms: Float): String {
        val v = if (imperial) ms * 196.85f else ms
        return if (imperial) "%+d".format(v.roundToInt()) else "%+.1f".format(v)
    }
    fun varioUnit() = if (imperial) "ft/min" else "m/s"
}

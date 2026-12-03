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

/** 機体。glide/turn/speed は格納庫の 0..1 ステータス。 */
data class GliderSpec(
    val id: Int,
    val ja: String,
    val en: String,
    val glide: Float,
    val turn: Float,
    val speed: Float,
    val price: Int,
    val color: Int,
    val span: Float = 1f,
    val chord: Float = 1f,
    val tail: Int = 0,      // 0 水平尾翼 / 1 T 尾翼(大) / 2 V 尾翼
    val taper: Float = 0.85f, // 翼端の弦長比
    val body: Float = 1f,
) {
    val ldMax get() = 16f + glide * 26f
    val vBest get() = 20f + speed * 16f
    val maxBankDeg get() = 30f + turn * 30f
    val bankRateDeg get() = 35f + turn * 45f
}

val GLIDERS = listOf(
    GliderSpec(0, "トレーナー", "Trainer", 0.50f, 0.50f, 0.43f, 0, 0xFFD2432E.toInt()),
    GliderSpec(1, "スウィフト", "Swift", 0.55f, 0.75f, 0.58f, 25, 0xFF2D4FC8.toInt()),
    GliderSpec(2, "アルバトロス", "Albatross", 0.87f, 0.30f, 0.35f, 45, 0xFFE0A21A.toInt(), span = 1.25f, chord = 0.85f, taper = 0.9f),
    GliderSpec(3, "ファルコン", "Falcon", 0.66f, 0.95f, 0.87f, 70, 0xFF7C3FC2.toInt(), span = 0.9f, chord = 1.2f, taper = 0.55f, tail = 1),
    GliderSpec(4, "フェニックス", "Phoenix", 0.95f, 0.85f, 0.95f, 140, 0xFFE8542A.toInt(), span = 1.05f, taper = 0.6f, tail = 2),
    GliderSpec(5, "コンドル", "Condor", 0.98f, 0.22f, 0.50f, 200, 0xFF1FA39A.toInt(), span = 1.4f, chord = 0.75f, taper = 0.5f, tail = 1, body = 1.15f),
    GliderSpec(6, "コメット", "Comet", 0.52f, 1.00f, 1.00f, 260, 0xFFE0408C.toInt(), span = 0.72f, chord = 1.5f, taper = 0.45f, tail = 2, body = 0.85f),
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
    StageDef(1, "草原", "Grassland", 14.0f, Route.ONE_WAY, WindMode.TAIL, 11, THEME_GRASS, 11, 0f,
        90f, 25f, 2500f, trees = 0.30f, thermalP = 0.85f, thermalStr = 3.3f, sinkP = 0.15f),
    StageDef(2, "丘と森", "Hills & Forest", 19.2f, Route.ONE_WAY, WindMode.TAIL, 14, THEME_GRASS, 22, 25f,
        90f, 90f, 2200f, trees = 0.62f, thermalP = 0.8f, thermalStr = 3.4f, sinkP = 0.2f),
    StageDef(3, "川と湖", "Rivers & Lakes", 23.2f, Route.ONE_WAY, WindMode.CROSS, 18, THEME_GRASS, 33, -30f,
        80f, 45f, 2600f, waterBias = 0.2f, riverW = 0.03f, trees = 0.4f, thermalP = 0.75f, thermalStr = 3.4f, sinkP = 0.25f),
    StageDef(4, "山麓", "Foothills", 26.1f, Route.ONE_WAY, WindMode.CROSS, 18, THEME_FOOT, 44, 40f,
        200f, 140f, 3000f, ridge = 110f, trees = 0.35f, thermalP = 0.7f, thermalStr = 3.5f, sinkP = 0.25f,
        cloudAbove = 1800f, rockLine = 380f, playColor = 0xFF7B4FB8.toInt()),
    StageDef(5, "山脈", "Mountains", 30.2f, Route.ONE_WAY, WindMode.HEAD, 22, THEME_FOOT, 55, -20f,
        250f, 190f, 3200f, ridge = 220f, trees = 0.3f, thermalP = 0.65f, thermalStr = 3.8f, sinkP = 0.3f,
        cloudAbove = 2000f, rockLine = 480f, playColor = 0xFF7B4FB8.toInt()),
    StageDef(6, "雪のアルプス", "Snowy Alps", 34.0f, Route.ONE_WAY, WindMode.CROSS, 25, THEME_ALPS, 66, 70f,
        350f, 220f, 3400f, ridge = 330f, trees = 0.35f, thermalP = 0.6f, thermalStr = 4.0f, sinkP = 0.3f,
        rainP = 0.04f, cloudAbove = 2300f, snowLine = 900f, rockLine = 640f, playColor = 0xFFDE4545.toInt()),
    StageDef(7, "三角コース", "Triangle Course", 27.6f, Route.TRIANGLE, WindMode.CROSS, 14, THEME_GRASS, 77, 15f,
        90f, 70f, 2300f, trees = 0.45f, thermalP = 0.9f, thermalStr = 3.6f, sinkP = 0.15f),
    StageDef(8, "湖めぐり", "Lake Tour", 26.9f, Route.TRIANGLE, WindMode.CROSS, 18, THEME_LAKE, 88, -50f,
        70f, 40f, 2600f, waterBias = 0.45f, riverW = 0.02f, trees = 0.4f, thermalP = 0.75f, thermalStr = 3.4f, sinkP = 0.25f),
    StageDef(9, "山岳周回", "Mountain Circuit", 36.0f, Route.CIRCUIT, WindMode.CROSS, 20, THEME_FOOT, 99, 0f,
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

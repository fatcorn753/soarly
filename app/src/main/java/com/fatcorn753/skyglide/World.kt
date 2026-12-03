package com.fatcorn753.skyglide

import kotlin.math.*

/**
 * 上昇気流。x,y は生まれる場所の目安。時間とともに風下へ流れ、寿命が来ると消えて、
 * 別の場所に生まれ直す。[update] を呼ぶと curX/curY/env が時刻 t のものになる。
 */
class Thermal(val x: Float, val y: Float, val r: Float, val s: Float, val phase: Float) {
    val life = 150f + 25f * phase
    private val off = phase / 6.28f * life
    @JvmField var curX = x
    @JvmField var curY = y
    /** 0..1。生まれて強くなり、しばらく保って、弱まって消える。 */
    @JvmField var env = 1f

    fun update(t: Float, wx: Float, wy: Float) {
        val a = t + off
        val cyc = floor(a / life).toInt()
        val age = a - cyc * life
        val f = age / life
        val jx = (Noise.hash(cyc, (x / 10f).toInt(), 41) - 0.5f) * 400f
        val jy = (Noise.hash(cyc, (y / 10f).toInt(), 42) - 0.5f) * 400f
        curX = x + jx + wx * 0.2f * age
        curY = y + jy + wy * 0.2f * age
        env = smooth(0f, 0.2f, f) * (1f - smooth(0.72f, 1f, f))
    }
}
class Zone(val x: Float, val y: Float, val r: Float, val s: Float, val rain: Boolean)
class Coin(val id: Long, val x: Float, val y: Float)
class Cell(val thermals: List<Thermal>, val zones: List<Zone>, val coins: List<Coin>)

class Pt(val x: Float, val y: Float)

const val CELL = 1000f
const val WINCH_DIST = 400f

/**
 * ステージの世界。地形・上昇気流・コインはすべてセル単位のハッシュで決まるので、
 * 無限に広がるフリーフライトも同じコードで動く。
 */
class World(val def: StageDef) {
    val dirRad = Math.toRadians(def.dirDeg.toDouble()).toFloat()
    val waterLevel = if (def.waterBias <= 0f && def.riverW <= 0f) def.base - def.amp * 3f - def.ridge - 50f else def.base - def.amp * def.waterBias - 3f
    val cloudBase = def.base + def.cloudAbove

    /** 風ベクトル(m/s)。x 東・y 南(画面下)。 */
    val windX: Float
    val windY: Float

    /** ルート上の点。[0] がスタート、最後がゴール。 */
    val route: List<Pt>
    val start: Pt get() = route.first()

    /** ウィンチ車の位置。スタートから進行方向へ [WINCH_DIST] 先の芝の端。 */
    val winchPos: Pt get() = Pt(start.x + sin(dirRad) * WINCH_DIST, start.y - cos(dirRad) * WINCH_DIST)
    val goal: Pt get() = route.last()

    /** 通過が必要なチェックポイント(ゴールは含まない)。 */
    val checkpoints: List<Pt>
    val routeLen: Float

    private val cells = HashMap<Long, Cell>()

    @JvmField var bank = false

    init {
        val dx = sin(dirRad)
        val dy = -cos(dirRad)
        val w = def.windMs
        when (def.windMode) {
            WindMode.TAIL -> { windX = dx * w; windY = dy * w }
            WindMode.HEAD -> { windX = -dx * w; windY = -dy * w }
            WindMode.CROSS -> { windX = -dy * w; windY = dx * w }
        }
        val pts = ArrayList<Pt>()
        pts += Pt(0f, 0f)
        val total = def.km * 1000f
        when (def.route) {
            Route.ONE_WAY -> pts += Pt(dx * total, dy * total)
            Route.TRIANGLE -> legs(pts, 3, total / 3f, 120f)
            Route.CIRCUIT -> legs(pts, 4, total / 4f, 90f)
            Route.FREE -> {}
        }
        route = pts
        checkpoints = if (pts.size > 2) pts.subList(1, pts.size - 1) else emptyList()
        var len = 0f
        for (i in 1 until pts.size) len += hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
        routeLen = len
    }

    private fun legs(pts: ArrayList<Pt>, n: Int, side: Float, turnDeg: Float) {
        var h = dirRad
        var x = 0f
        var y = 0f
        repeat(n) {
            x += sin(h) * side
            y += -cos(h) * side
            pts += Pt(x, y)
            h += Math.toRadians(turnDeg.toDouble()).toFloat()
        }
        // 浮動小数の誤差でゴールとスタートがずれないよう、最後は原点へ。
        pts[pts.size - 1] = Pt(0f, 0f)
    }

    private fun siteDist(x: Float, y: Float): Float {
        var d = hypot(x - start.x, y - start.y)
        if (route.size > 1) d = min(d, hypot(x - goal.x, y - goal.y))
        for (c in checkpoints) d = min(d, hypot(x - c.x, y - c.y) * 1.6f)
        return d
    }

    /** 地面標高(m)。水面は waterLevel で平ら。呼ぶと [bank] に岸辺かどうかが入る。 */
    fun elev(x: Float, y: Float): Float {
        bank = false
        val sc = def.scale
        var e = def.base + (Noise.fbm(x / sc + 10f, y / sc + 10f, def.seed, 4) - 0.5f) * 2f * def.amp
        if (def.ridge > 0f) {
            val r = 1f - abs(Noise.fbm(x / (sc * 0.6f), y / (sc * 0.6f), def.seed + 5, 3) * 2f - 1f)
            e += def.ridge * r * r
        }
        if (def.riverW > 0f) {
            val rv = abs(Noise.fbm(x / 1400f, y / 1400f, def.seed + 9, 2) - 0.5f)
            if (rv < def.riverW) {
                e = waterLevel
            } else if (rv < def.riverW + 0.012f) bank = true
        }
        if (e <= waterLevel) e = waterLevel else if (e < waterLevel + 4f) bank = true
        val f = smooth(260f, 760f, siteDist(x, y))
        if (f < 1f) {
            e = lerp(def.base + 2f, e, f)
            bank = bank && f > 0.7f
        }
        return e
    }

    fun isWater(e: Float) = e <= waterLevel + 0.01f

    private fun cell(cx: Int, cy: Int): Cell {
        val key = (cx.toLong() shl 32) xor (cy.toLong() and 0xffffffffL)
        cells[key]?.let { return it }
        if (cells.size > 600) cells.clear()
        val s = def.seed * 7 + 3
        fun r(k: Int) = Noise.hash(cx, cy, s + k * 17)
        val th = ArrayList<Thermal>()
        for (i in 0 until 2) {
            val p = if (i == 0) def.thermalP else def.thermalP * 0.5f
            if (r(i * 10) < p) {
                th += Thermal(
                    (cx + 0.12f + 0.76f * r(i * 10 + 1)) * CELL,
                    (cy + 0.12f + 0.76f * r(i * 10 + 2)) * CELL,
                    100f + 80f * r(i * 10 + 3),
                    def.thermalStr * 1.6f * (0.55f + 0.6f * r(i * 10 + 4)),
                    r(i * 10 + 5) * 6.28f,
                )
            }
        }
        val zs = ArrayList<Zone>()
        if (r(20) < def.sinkP) {
            zs += Zone((cx + r(21)) * CELL, (cy + r(22)) * CELL, 160f + 120f * r(23), -(1.2f + 1.8f * r(24)), false)
        }
        if (r(30) < def.rainP) {
            zs += Zone((cx + r(31)) * CELL, (cy + r(32)) * CELL, 300f, -4.5f, true)
        }
        // 発着場の近くは下降気流を置かない。
        zs.removeAll { siteDist(it.x, it.y) < 1100f }
        val cs = ArrayList<Coin>()
        for (i in 0 until 3) {
            if (r(40 + i * 3) < 0.7f) {
                val x = (cx + r(41 + i * 3)) * CELL
                val y = (cy + r(42 + i * 3)) * CELL
                if (!isWater(elev(x, y))) {
                    cs += Coin((key * 8) + i, x, y)
                }
            }
        }
        return Cell(th, zs, cs).also { cells[key] = it }
    }

    inline fun forCells(x0: Float, y0: Float, x1: Float, y1: Float, f: (Cell) -> Unit) {
        val cx0 = floor(x0 / CELL).toInt()
        val cx1 = floor(x1 / CELL).toInt()
        val cy0 = floor(y0 / CELL).toInt()
        val cy1 = floor(y1 / CELL).toInt()
        for (cy in cy0..cy1) for (cx in cx0..cx1) f(cellAt(cx, cy))
    }

    fun cellAt(cx: Int, cy: Int) = cell(cx, cy)

    /** 縦方向の空気の動き(m/s)。上昇が正。 */
    fun air(x: Float, y: Float, alt: Float, ground: Float, t: Float): Float {
        val agl = alt - ground
        var v = 0f
        val ccx = floor(x / CELL).toInt()
        val ccy = floor(y / CELL).toInt()
        val fadeLow = clamp01(agl / 100f)
        val fadeTop = clamp01((cloudBase - alt) / 220f)
        for (cy in ccy - 1..ccy + 1) for (cx in ccx - 1..ccx + 1) {
            val c = cell(cx, cy)
            for (th in c.thermals) {
                th.update(t, windX, windY)
                val dx = x - th.curX
                val dy = y - th.curY
                val d2 = dx * dx + dy * dy
                if (d2 < th.r * th.r) {
                    val q = 1f - d2 / (th.r * th.r)
                    v += th.s * th.env * q * (0.88f + 0.12f * sin(t * 0.3f + th.phase)) * fadeLow * fadeTop
                }
            }
            for (z in c.zones) {
                val dx = x - z.x
                val dy = y - z.y
                val d2 = dx * dx + dy * dy
                if (d2 < z.r * z.r) v += z.s * (1f - d2 / (z.r * z.r))
            }
        }
        if (def.amp > 60f && agl < 400f) {
            v += ridgeLift(x, y, agl)
        }
        return v
    }

    /** 風上の斜面で上昇、風下で下降。 */
    fun ridgeLift(x: Float, y: Float, agl: Float): Float {
        val e = elev(x, y)
        val gx = (elev(x + 12f, y) - e) / 12f
        val gy = (elev(x, y + 12f) - e) / 12f
        val dot = windX * gx + windY * gy
        val fall = clamp01(1f - agl / 380f)
        return (if (dot > 0f) dot * 1.4f else dot * 0.6f) * fall
    }
}

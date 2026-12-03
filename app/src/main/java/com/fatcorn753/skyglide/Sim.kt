package com.fatcorn753.skyglide

import kotlin.math.*

enum class Phase { WINCH, FLY, LANDED, FAILED }

class Input {
    @JvmField var bank = 0f      // -1 左 .. +1 右
    @JvmField var pitch = 0.5f   // 0 遅い .. 1 速い(0.25 が最良滑空、曳航中は 0.5 前後が最良)
    @JvmField var speedMul = 1
    @JvmField var release = false  // 曳航ワイヤーを外す
    @JvmField var brake = false    // スポイラー(エアブレーキ)を開く。押している間だけ
}

const val G = 9.8f
const val WINCH_MAX = 12f   // これを過ぎると自動で離脱
const val WINCH_CLIMB = 56f
const val GOAL_RADIUS = 300f
const val CP_RADIUS = 300f

class Sim(val world: World, val glider: GliderSpec, val demo: Boolean = false, cableBreaks: Boolean = true, rng: kotlin.random.Random = kotlin.random.Random.Default) {
    var x = world.start.x
    var y = world.start.y
    var heading = world.dirRad
    var bank = 0f
    val groundStart = world.def.base + 2f
    var alt = groundStart
    var v = 0f
    var vz = 0f
    var avgVz = 0f
    var t = 0f
    var phase = Phase.WINCH
    var failReason = ""
    var coins = 0
    var maxAlt = 0f
    var flown = 0f
    var nextCp = 0
    var cpFlash = 0f
    var ground = groundStart
    var gsx = 0f
    var gsy = 0f
    val collected = HashSet<Long>()
    var flyTime = 0f
    var touchSink = 0f
    var brakeAmt = 0f          // スポイラーの開き 0..1
    var releaseT = 0f          // ワイヤーを外した時刻
    var cableBroke = false
    var note = ""              // 画面に出す知らせ
    var noteUntil = 0f
    var noteBad = false
    private var stallT = 0f
    private var gotSpeed = false
    private var overT = 0f
    /** 索切れが起きる時刻。-1 は起きない。 */
    private val breakAt: Float = if (cableBreaks && !demo && !world.def.free && world.def.id >= 3 && rng.nextFloat() < 0.12f) 2.5f + 6f * rng.nextFloat() else -1f

    // 軌跡(世界座標)。0.12 秒ごとに 1 点。
    val trailX = FloatArray(90)
    val trailY = FloatArray(90)
    val trailH = FloatArray(90)   // その時の機首方位
    val trailB = FloatArray(90)   // その時のバンク
    var trailN = 0
    private var trailAcc = 0f

    val done get() = phase == Phase.LANDED || phase == Phase.FAILED
    val agl get() = alt - ground

    init {
        if (demo) {
            phase = Phase.FLY
            alt = groundStart + 650f
            v = glider.vBest
        }
    }

    fun advance(dt: Float, input: Input) {
        var rem = dt
        while (rem > 0f && !done) {
            val h = min(rem, 0.05f)
            step(h, input)
            rem -= h
        }
    }

    /** スタートから残りルートの長さ(m)。 */
    fun remaining(): Float {
        val r = world.route
        if (r.size < 2) return hypot(x - world.goal.x, y - world.goal.y)
        // 次のターゲットまで + それ以降の脚。
        val idx = min(nextCp + 1, r.size - 1)
        var d = hypot(x - r[idx].x, y - r[idx].y)
        for (i in idx + 1 until r.size) d += hypot(r[i].x - r[i - 1].x, r[i].y - r[i - 1].y)
        return d
    }

    fun target(): Pt = if (world.route.size < 2) world.start else world.route[min(nextCp + 1, world.route.size - 1)]

    fun requiredLd(): Float {
        val h = alt - (world.def.base + 2f)
        return remaining() / max(h, 1f)
    }

    private fun step(dt: Float, inp: Input) {
        t += dt
        val wx = world.windX
        val wy = world.windY
        if (phase == Phase.WINCH) {
            // ウィンチ曳航: ピッチで速度を保つ。曳航速度が合わないと失速やワイヤー切れになる。
            val xr = 0.7f + 1.2f * inp.pitch
            val targetV = glider.vBest * xr
            v = if (v < targetV) min(targetV, v + 9f * dt) else v + (targetV - v) * min(1f, 0.9f * dt)
            val vr = v / glider.vBest
            val q = if (!gotSpeed) 1f else (1f - ((vr - 1.3f) / 0.45f).let { it * it }).coerceIn(0.15f, 1f)
            val taper = 1f - 0.7f * smooth(6f, WINCH_MAX, t)
            val climb = WINCH_CLIMB * q * taper * min(1f, t / 1.2f)
            alt += climb * dt
            vz = climb
            gsx = sin(heading) * v + wx
            gsy = -cos(heading) * v + wy
            x += gsx * dt
            y += gsy * dt
            ground = world.elev(x, y)
            maxAlt = max(maxAlt, alt)
            if (vr >= 1f) gotSpeed = true
            if (gotSpeed && vr < 0.85f) stallT += dt else stallT = max(0f, stallT - dt)
            if (vr > 1.7f) overT += dt else overT = 0f
            val wp = world.winchPos
            val nearTruck = hypot(x - wp.x, y - wp.y) < 60f
            when {
                breakAt in 0f..t -> endTow(true, tr("ワイヤーが切れた!", "The cable broke!"), inp)
                overT > 0.6f -> endTow(true, tr("速すぎてウィークリンクが切れた!", "Too fast — the weak link broke!"), inp)
                stallT > 1.2f -> endTow(true, tr("速度が足りず、ワイヤーを外した", "Too slow — cable released"), inp)
                inp.release -> endTow(false, tr("離脱", "Released"), inp)
                t >= WINCH_MAX || nearTruck -> endTow(false, tr("曳航の限界。自動で離脱", "End of tow — auto release"), inp)
            }
            inp.release = false
            return
        }
        flyTime += dt
        // 速度: 0..1 のピッチを v/vBest = 0.7..1.9 に対応づける。
        val xr = 0.7f + 1.2f * inp.pitch
        val targetV = glider.vBest * xr
        v += (targetV - v) * min(1f, 0.9f * dt)
        // バンク
        val tgtBank = if (demo) Math.toRadians(24.0).toFloat() else inp.bank * Math.toRadians(glider.maxBankDeg.toDouble()).toFloat()
        val rate = Math.toRadians(glider.bankRateDeg.toDouble()).toFloat()
        val db = tgtBank - bank
        bank += db.coerceIn(-rate * dt, rate * dt)
        heading += G * tan(bank) / max(v, 8f) * dt
        // 沈下率(放物線の極曲線。xr=1 で最良 L/D)
        val xs = v / glider.vBest
        val sBest = glider.vBest / glider.ldMax
        var sink = sBest * (0.5f * xs * xs * xs + 0.5f / xs)
        val cb = cos(bank)
        sink *= 1f / (cb * sqrt(cb))
        // スポイラー: 抵抗が増えて沈下率が上がる(滑空比は 4 割ほどに落ちる)。
        brakeAmt += ((if (inp.brake && !demo) 1f else 0f) - brakeAmt) * min(1f, 3f * dt)
        sink *= 1f + 1.6f * brakeAmt
        val air = world.air(x, y, alt, ground, t)
        vz = air - sink
        if (demo) vz = 0f
        alt += vz * dt
        avgVz += (vz - avgVz) * min(1f, dt / 10f)
        gsx = sin(heading) * v + wx
        gsy = -cos(heading) * v + wy
        val nx = x + gsx * dt
        val ny = y + gsy * dt
        flown += hypot(nx - x, ny - y)
        x = nx
        y = ny
        ground = world.elev(x, y)
        maxAlt = max(maxAlt, alt)
        if (cpFlash > 0f) cpFlash -= dt
        if (demo) return

        trailAcc += dt
        if (trailAcc > 0.12f) {
            trailAcc = 0f
            if (trailN < trailX.size) trailN++
            for (i in trailN - 1 downTo 1) {
                trailX[i] = trailX[i - 1]; trailY[i] = trailY[i - 1]
                trailH[i] = trailH[i - 1]; trailB[i] = trailB[i - 1]
            }
            trailX[0] = x; trailY[0] = y; trailH[0] = heading; trailB[0] = bank
        }

        // コイン
        world.forCells(x - 40f, y - 40f, x + 40f, y + 40f) { c ->
            for (co in c.coins) {
                if (co.id !in collected && hypot(co.x - x, co.y - y) < 36f) {
                    collected += co.id
                    coins++
                }
            }
        }
        // チェックポイント
        val r = world.route
        if (r.size > 2 && nextCp < r.size - 2) {
            val cp = r[nextCp + 1]
            if (hypot(x - cp.x, y - cp.y) < CP_RADIUS) {
                nextCp++
                cpFlash = 2.5f
            }
        }
        if (alt > world.cloudBase) alt = world.cloudBase
        if (alt <= ground) land()
    }

    private fun endTow(broke: Boolean, msg: String, inp: Input) {
        phase = Phase.FLY
        vz = 0f
        releaseT = t
        cableBroke = broke
        note = msg
        noteUntil = t + 3f
        noteBad = broke
        inp.pitch = 0.25f   // 機首を下げて滑空へ
    }

    private fun land() {
        alt = ground
        touchSink = -vz
        val inGoal = hypot(x - world.goal.x, y - world.goal.y) < GOAL_RADIUS
        val allCp = world.checkpoints.isEmpty() || nextCp >= world.checkpoints.size
        val water = world.isWater(ground)
        when {
            water -> { phase = Phase.FAILED; failReason = tr("水に落ちました", "You landed in the water") }
            world.def.free && inGoal -> phase = Phase.LANDED
            world.def.free -> { phase = Phase.FAILED; failReason = tr("不時着しました", "Outlanding") }
            inGoal && allCp && touchSink < 9f -> phase = Phase.LANDED
            inGoal && !allCp -> { phase = Phase.FAILED; failReason = tr("チェックポイントを通っていません", "You missed a checkpoint") }
            inGoal -> { phase = Phase.FAILED; failReason = tr("着陸が激しすぎました", "Landing was too hard") }
            cableBroke -> { phase = Phase.FAILED; failReason = tr("ワイヤーが切れて不時着しました", "You landed after the cable failed") }
            else -> { phase = Phase.FAILED; failReason = tr("ゴールの手前で不時着しました", "You landed short of the goal") }
        }
    }

    val ldNow: Float
        get() {
            val gs = hypot(gsx, gsy)
            return if (vz >= -0.05f) Float.POSITIVE_INFINITY else gs / -vz
        }

    fun stars(): Int {
        if (phase != Phase.LANDED || world.def.free) return 0
        var s = 1
        if (flyTime + releaseT <= world.def.parTime2) s++
        if (flyTime + releaseT <= world.def.parTime3) s++
        return s
    }
}

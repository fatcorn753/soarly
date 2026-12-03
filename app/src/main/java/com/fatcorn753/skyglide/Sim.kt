package com.fatcorn753.skyglide

import kotlin.math.*

enum class Phase { WINCH, FLY, ROLLOUT, LANDED, FAILED }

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
    /** 初めて深く傾けた時刻(flyTime)。-1 はまだ。チュートリアル用。 */
    var bankedT = -1f
    private var pendingPhase = Phase.FAILED
    private var pendingReason = ""
    private var bankVel = 0f
    private var turnRate = 0f
    private var lastAir = 0f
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
        if (phase == Phase.ROLLOUT) { rollout(dt, inp); return }
        flyTime += dt
        if (bankedT < 0f && abs(bank) > 0.35f) bankedT = flyTime
        // 速度: 0..1 のピッチを v/vBest = 0.7..1.9 に対応づける。
        val xr = 0.7f + 1.2f * inp.pitch
        val targetV = glider.vBest * xr
        val vPrev = v
        v += (targetV - v) * min(1f, 1.0f * dt)
        val dvdt = (v - vPrev) / dt
        // バンク: ばね-ダンパの 2 次系。操作の開始と終わりがなめらかで、速度が低いほど舵の効きが鈍い。
        val maxBank = Math.toRadians(glider.maxBankDeg.toDouble()).toFloat()
        val tgtBank = if (demo) Math.toRadians(24.0).toFloat() else inp.bank * maxBank
        val eff = (v / glider.vBest).coerceIn(0.6f, 1.4f)
        val maxRate = Math.toRadians(glider.bankRateDeg.toDouble()).toFloat() * eff
        // 乱れた空気(上昇気流の縁など)で機体が軽く揺れる
        val turb = 0.08f + 0.16f * min(abs(lastAir), 4f)
        val gust = (Noise.value(x * 0.012f, t * 1.6f, 101) - 0.5f) * 2f * turb * 0.6f
        val acc = (tgtBank - bank) * (26f * eff) - bankVel * 8f + gust
        bankVel = (bankVel + acc * dt).coerceIn(-maxRate, maxRate)
        bank = (bank + bankVel * dt).coerceIn(-maxBank * 1.05f, maxBank * 1.05f)
        // 旋回率は少し遅れて追従する
        turnRate += (G * tan(bank) / max(v, 8f) - turnRate) * min(1f, 4f * dt)
        heading += turnRate * dt
        // 沈下率(放物線の極曲線。xr=1 で最良 L/D)
        val xs = v / glider.vBest
        val sBest = glider.vBest / glider.ldMax
        var sink = sBest * (0.5f * xs * xs * xs + 0.5f / xs)
        // 低速域(失速に近い)では急に沈む
        if (xs < 0.78f) sink *= 1f + 60f * (0.78f - xs) * (0.78f - xs)
        // 地面効果: 翼幅ほどの高さまで下がると沈下が弱まる
        val agl0 = alt - ground
        if (agl0 < glider.spanM) sink *= lerp(0.75f, 1f, clamp01(agl0 / glider.spanM))
        val cb = cos(bank)
        sink *= 1f / cb
        // スポイラー: 抵抗が増えて沈下率が上がる(滑空比は 4 割ほどに落ちる)。
        brakeAmt += ((if (inp.brake && !demo) 1f else 0f) - brakeAmt) * min(1f, 3f * dt)
        sink *= 1f + 1.6f * brakeAmt
        val air = world.air(x, y, alt, ground, t)
        lastAir = air
        // 機首上げで速度を捨てると一時的に上昇する(運動エネルギー→位置エネルギー)
        val zoomVz = -(v * dvdt / G) * 0.5f
        // 縦速度には慣性がある。気流の出入りで急には変わらない。
        val targetVz = air - sink + zoomVz
        vz += ((targetVz - vz) * min(1f, dt / 0.35f)).coerceIn(-20f * dt, 20f * dt)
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
        if (alt > world.cloudBase) { alt = world.cloudBase; if (vz > 0f) vz = 0f }
        if (alt <= ground) land()
    }

    private fun endTow(broke: Boolean, msg: String, inp: Input) {
        phase = Phase.FLY
        vz = min(vz * 0.35f, 12f)   // 離脱の瞬間に急に止まらず、上昇の余韻を引き継ぐ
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
        var ph = Phase.FAILED
        var why = ""
        when {
            water -> why = tr("水に落ちました", "You landed in the water")
            world.def.free && inGoal -> ph = Phase.LANDED
            world.def.free -> why = tr("不時着しました", "Outlanding")
            inGoal && allCp && touchSink < 9f -> ph = Phase.LANDED
            inGoal && !allCp -> why = tr("チェックポイントを通っていません", "You missed a checkpoint")
            inGoal -> why = tr("着陸が激しすぎました", "Landing was too hard")
            cableBroke -> why = tr("ワイヤーが切れて不時着しました", "You landed after the cable failed")
            else -> why = tr("ゴールの手前で不時着しました", "You landed short of the goal")
        }
        if (water || ph == Phase.FAILED && touchSink >= 9f) {
            // 水没や激しい墜落はその場で終わり
            phase = ph; failReason = why
            return
        }
        // 接地後に少し滑走する。結果は接地した場所で決まっていて、止まってから確定する。
        pendingPhase = ph; pendingReason = why
        phase = Phase.ROLLOUT
        vz = 0f
    }

    /** 接地後の滑走: 車輪のころがりで減速する。ブレーキを押すと早く止まる。 */
    private fun rollout(dt: Float, inp: Input) {
        brakeAmt += ((if (inp.brake) 1f else 0f) - brakeAmt) * min(1f, 6f * dt)
        v = max(0f, v - (4.5f + 10f * brakeAmt) * dt)
        bank -= bank * min(1f, 3f * dt)
        gsx = sin(heading) * v + world.windX * 0.2f
        gsy = -cos(heading) * v + world.windY * 0.2f
        x += gsx * dt
        y += gsy * dt
        ground = world.elev(x, y)
        alt = ground
        vz = 0f
        if (v < 1.5f || world.isWater(ground)) {
            phase = pendingPhase
            failReason = pendingReason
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

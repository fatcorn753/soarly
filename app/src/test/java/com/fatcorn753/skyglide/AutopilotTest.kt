package com.fatcorn753.skyglide

import org.junit.Test
import kotlin.math.*

/** 簡単な自動操縦で各ステージが現実的にクリアできるか調べる。 */
class AutopilotTest {
    private fun fly(stage: StageDef, g: GliderSpec, @Suppress("UNUSED_PARAMETER") circleThresh: Float): String {
        val w = World(stage)
        val sim = Sim(w, g, cableBreaks = false)
        val inp = Input()
        var circling = false
        var ct = 0f
        var lowMode = false
        var used: Thermal? = null
        var steps = 0
        while (!sim.done && steps < 200000) {
            steps++
            if (sim.phase == Phase.WINCH) { inp.pitch = 0.5f; inp.release = sim.t >= 9f }
            if (sim.phase == Phase.FLY) {
                val tgt = sim.target()
                fun steer(tx: Float, ty: Float): Float {
                    val want = atan2(tx - sim.x, -(ty - sim.y))
                    var diff = want - sim.heading
                    while (diff > PI) diff -= (2 * PI).toFloat()
                    while (diff < -PI) diff += (2 * PI).toFloat()
                    return (diff * 2f).coerceIn(-1f, 1f)
                }
                val need = sim.requiredLd()
                if (need < g.ldMax * 0.55f) lowMode = false else if (sim.agl < 450f) lowMode = true else if (sim.agl > 1000f) lowMode = false
                val low = lowMode
                if (circling) {
                    val u = used
                    if (u != null) u.update(sim.t, w.windX, w.windY)
                    inp.bank = if (u != null && hypot(u.curX - sim.x, u.curY - sim.y) > u.r * 0.5f) steer(u.curX, u.curY) else 1f
                    inp.pitch = 0.15f
                    ct += 0.1f
                    if (!low || sim.alt > w.cloudBase - 60f || (ct > 25f && sim.avgVz < 0.3f)) { circling = false }
                } else if (low) {
                    // 見える上昇気流のうち、近くて強いものへ向かう
                    var best: Thermal? = null
                    var bs = 1e9f
                    w.forCells(sim.x - 1800f, sim.y - 1800f, sim.x + 1800f, sim.y + 1800f) { c ->
                        for (t in c.thermals) {
                            t.update(sim.t, w.windX, w.windY)
                            val d = hypot(t.curX - sim.x, t.curY - sim.y)
                            val ahead = hypot(tgt.x - t.curX, tgt.y - t.curY) < hypot(tgt.x - sim.x, tgt.y - sim.y) + 800f
                            val sc = d / (t.s * t.env + 0.01f)
                            if (ahead && t.s * t.env > 3f && sc < bs && (used == null || used!! !== t)) { bs = sc; best = t }
                        }
                    }
                    val b = best
                    if (b != null) {
                        inp.bank = steer(b.curX, b.curY)
                        inp.pitch = 0.3f
                        if (hypot(b.curX - sim.x, b.curY - sim.y) < b.r * 0.6f) { circling = true; ct = 0f; used = b }
                    } else { inp.bank = steer(tgt.x, tgt.y); inp.pitch = 0.25f }
                } else {
                    inp.bank = steer(tgt.x, tgt.y)
                    inp.pitch = 0.4f
                }
            }
            val ph0 = sim.phase
            sim.advance(0.1f, inp)
            if (ph0 == Phase.WINCH && sim.phase == Phase.FLY) println("REL ${stage.id} ${g.name} t=${sim.t} agl=${sim.agl.roundToInt()} v=${sim.v} note=${sim.note}")
        }
        return "stage ${stage.id} ${stage.ja} ${g.name}: ${sim.phase} t=${(sim.flyTime).toInt()}s flown=${(sim.flown / 1000).roundToInt()}km/${stage.km} stars=${sim.stars()} remain=${sim.remaining().roundToInt()}m alt=${sim.agl.roundToInt()} ${sim.failReason}"
    }

    @Test
    fun report() {
        for (st in STAGES) {
            for (gi in listOf(0, 4)) println(fly(st, GLIDERS[gi], 1.2f))
        }
    }
}

package com.fatcorn753.skyglide

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.cos

/**
 * 自動操縦。上昇気流を見つけて乗り、高度を稼いでから目標へ進む。
 * 観賞モードの操縦と、ステージが現実的にクリアできるかを調べるテストの両方で使う。
 */
class Autopilot(private val world: World) {
    private var circling = false
    private var circT = 0f
    private var lowMode = false
    private var used: Thermal? = null

    private fun steer(sim: Sim, tx: Float, ty: Float): Float {
        val want = atan2(tx - sim.x, -(ty - sim.y))
        var diff = want - sim.heading
        while (diff > PI) diff -= (2 * PI).toFloat()
        while (diff < -PI) diff += (2 * PI).toFloat()
        return (diff * 2f).coerceIn(-1f, 1f)
    }

    /** dt 秒ぶんの操作を inp に書く。 */
    fun control(sim: Sim, inp: Input, dt: Float) {
        if (sim.phase == Phase.WINCH) {
            inp.pitch = 0.5f
            inp.release = sim.t >= 9f
            return
        }
        if (sim.phase != Phase.FLY) { inp.bank = 0f; inp.brake = false; return }
        val free = world.def.free
        // フリーでは目標がないので、風の進行方向のずっと先を目標にする。
        val tgt = if (free) Pt(sim.x + sin(world.dirRad) * 3000f, sim.y - cos(world.dirRad) * 3000f) else sim.target()
        val g = sim.glider
        if (!free && sim.requiredLd() < g.ldMax * 0.55f) lowMode = false
        else if (sim.agl < 450f) lowMode = true
        else if (sim.agl > 1000f) lowMode = false
        val low = lowMode
        if (circling) {
            val u = used
            u?.update(sim.t, world.windX, world.windY)
            inp.bank = if (u != null && hypot(u.curX - sim.x, u.curY - sim.y) > u.r * 0.5f) steer(sim, u.curX, u.curY) else 1f
            inp.pitch = 0.15f
            circT += dt
            if (!low || sim.alt > world.cloudBase - 60f || (circT > 25f && sim.avgVz < 0.3f)) circling = false
        } else if (low) {
            // 見える上昇気流のうち、近くて強いものへ向かう
            var best: Thermal? = null
            var bs = 1e9f
            world.forCells(sim.x - 1800f, sim.y - 1800f, sim.x + 1800f, sim.y + 1800f) { c ->
                for (t in c.thermals) {
                    t.update(sim.t, world.windX, world.windY)
                    val d = hypot(t.curX - sim.x, t.curY - sim.y)
                    val ahead = hypot(tgt.x - t.curX, tgt.y - t.curY) < hypot(tgt.x - sim.x, tgt.y - sim.y) + 800f
                    val sc = d / (t.s * t.env + 0.01f)
                    if (ahead && t.s * t.env > 3f && sc < bs && (used == null || used !== t)) { bs = sc; best = t }
                }
            }
            val b = best
            if (b != null) {
                inp.bank = steer(sim, b.curX, b.curY)
                inp.pitch = 0.3f
                if (hypot(b.curX - sim.x, b.curY - sim.y) < b.r * 0.6f) { circling = true; circT = 0f; used = b }
            } else {
                inp.bank = steer(sim, tgt.x, tgt.y)
                inp.pitch = 0.25f
            }
        } else {
            inp.bank = steer(sim, tgt.x, tgt.y)
            inp.pitch = 0.4f
        }
    }
}

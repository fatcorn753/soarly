package com.fatcorn753.skyglide

import org.junit.Test
import kotlin.math.*

class PhysicsTest {
    @Test
    fun thermals() {
        val w = World(STAGES[0])
        var n = 0
        var strong = 0
        w.forCells(-5000f, -15000f, 5000f, 0f) { c -> for (t in c.thermals) { n++; if (t.s > 2.5f) strong++ } }
        println("DBG thermals in 10x15km: $n strong=$strong")
        // 理想的に中心を回る場合の平均上昇
        val g = GLIDERS[0]
        val sim = Sim(w, g)
        var t0: Thermal? = null
        w.forCells(-3000f, -8000f, 3000f, -2000f) { c -> if (t0 == null && c.thermals.isNotEmpty()) t0 = c.thermals[0] }
        val th = t0!!
        println("DBG thermal r=${th.r} s=${th.s}")
        // 速度 24m/s・バンク 45 度の旋回半径
        val v = g.vBest * 0.88f
        println("DBG v=$v turnR45=${v * v / (G * tan(Math.toRadians(45.0)).toFloat())}")
        val sBest = g.vBest / g.ldMax
        val xs = v / g.vBest
        val sink = sBest * (0.5f * xs * xs * xs + 0.5f / xs) / (cos(Math.toRadians(45.0)).toFloat().let { it * sqrt(it) })
        println("DBG sinkInBank=$sink  centerLift=${th.s}")
        for (dd in listOf(0f, 40f, 60f, 80f, 100f)) println("DBG lift at ${dd}m = ${th.s * (1 - dd * dd / (th.r * th.r))}")
    }
}

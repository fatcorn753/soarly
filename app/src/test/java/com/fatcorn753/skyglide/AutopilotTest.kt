package com.fatcorn753.skyglide

import org.junit.Test
import kotlin.math.*

/** 簡単な自動操縦で各ステージが現実的にクリアできるか調べる。 */
class AutopilotTest {
    private fun fly(stage: StageDef, g: GliderSpec, @Suppress("UNUSED_PARAMETER") circleThresh: Float): String {
        val w = World(stage)
        val sim = Sim(w, g, cableBreaks = false)
        val inp = Input()
        val bot = Autopilot(w)
        var steps = 0
        while (!sim.done && steps < 200000) {
            steps++
            bot.control(sim, inp, 0.1f)
            val ph0 = sim.phase
            sim.advance(0.1f, inp)
            if (ph0 == Phase.WINCH && sim.phase == Phase.FLY) println("REL ${stage.id} ${g.name} t=${sim.t} agl=${sim.agl.roundToInt()} v=${sim.v} note=${sim.note}")
        }
        return "stage ${stage.id} ${stage.ja} ${g.name}: ${sim.phase} t=${(sim.flyTime).toInt()}s flown=${(sim.flown / 1000).roundToInt()}km/${stage.km} stars=${sim.stars()} remain=${sim.remaining().roundToInt()}m alt=${sim.agl.roundToInt()} ${sim.failReason}"
    }

    @Test
    fun report() {
        for (gi in listOf(0, 4)) println(fly(FREE_STAGE, GLIDERS[gi], 1.2f).replace("stage 0", "stage F"))
        for (st in STAGES) {
            for (gi in listOf(0, 4)) println(fly(st, GLIDERS[gi], 1.2f))
        }
    }
}

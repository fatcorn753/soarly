package com.fatcorn753.skyglide

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * 効果音はすべてその場で合成する(音声ファイルなし)。
 * 風切り音(速度で変わる)、昇降計のビープ(上昇で高く・速く)、ウィンチの唸り、接地音、コインの音。
 * UI スレッドは [update] でパラメータを置くだけで、波形は専用スレッドが作る。
 */
class SoundEngine {
    companion object {
        /** アプリが背景に回っている間は無音にする。 */
        @Volatile var appPaused = false
        private const val RATE = 22050
    }

    @Volatile private var wind = 0f
    @Volatile private var windTone = 0.1f
    @Volatile private var varioVz = 0f
    @Volatile private var winch = 0f
    @Volatile private var thump = 0f
    @Volatile private var ping = 0f
    @Volatile private var master = 0f
    @Volatile private var running = false
    private var thread: Thread? = null
    private var track: AudioTrack? = null

    private var lastCoins = 0
    private var lastPhase = Phase.WINCH

    fun start() {
        if (running) return
        val min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val tr = try {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(max(min, 4096) * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: Exception) { return }
        track = tr
        running = true
        tr.play()
        thread = Thread({ loop(tr) }, "soarly-audio").also { it.isDaemon = true; it.start() }
    }

    fun release() {
        running = false
        thread?.join(300)
        thread = null
        track?.let { try { it.stop() } catch (_: Exception) {}; it.release() }
        track = null
    }

    /** フレームごとに呼ぶ。enabled が false や一時停止中は無音。 */
    fun update(sim: Sim, enabled: Boolean, paused: Boolean) {
        master = if (enabled && !paused && !appPaused && !sim.done) 1f else 0f
        val flying = sim.phase == Phase.FLY
        val ratio = (sim.v / sim.glider.vBest).coerceIn(0f, 2f)
        wind = when (sim.phase) {
            Phase.FLY -> 0.25f + 0.55f * (ratio / 2f)
            Phase.WINCH -> 0.3f + 0.3f * (ratio / 2f)
            Phase.ROLLOUT -> 0.1f * (ratio / 2f)
            else -> 0f
        }
        windTone = 0.05f + 0.25f * (ratio / 2f)
        varioVz = if (flying) sim.vz else 0f
        winch = if (sim.phase == Phase.WINCH) (60f + sim.v * 2.4f) else 0f
        if (sim.collected.size > lastCoins) ping = 1f
        lastCoins = sim.collected.size
        if (lastPhase == Phase.FLY && sim.phase == Phase.ROLLOUT || lastPhase == Phase.FLY && sim.done) {
            thump = (0.45f + 0.08f * sim.touchSink).coerceAtMost(1f)
        }
        lastPhase = sim.phase
    }

    private fun loop(tr: AudioTrack) {
        val buf = ShortArray(512)
        val rnd = Random(7)
        var lp = 0f
        var vPhase = 0f
        var vClock = 0f
        var wPhase = 0f
        var tPhase = 0f
        var pPhase = 0f
        var vEnvSmooth = 0f
        var gain = 0f
        val dt = 1f / RATE
        while (running) {
            val m = master
            val w = wind
            val tone = windTone
            val vz = varioVz
            val wn = winch
            for (i in buf.indices) {
                gain += (m - gain) * 0.002f
                // 風: ローパスをかけたノイズ。速いほど明るく大きい。
                val n = rnd.nextFloat() * 2f - 1f
                lp += (n - lp) * tone
                var s = lp * w * 0.55f
                // 昇降計: 上昇中だけ鳴る。上昇が強いほど高く、間隔が短く。
                var vEnv = 0f
                if (vz > 0.35f) {
                    val period = (0.55f - 0.07f * min(vz, 6f)).coerceAtLeast(0.14f)
                    vClock += dt
                    if (vClock >= period) vClock -= period
                    val on = vClock < period * 0.5f
                    vEnv = if (on) min(1f, vClock / 0.01f) * min(1f, (period * 0.5f - vClock) / 0.02f) else 0f
                    vPhase += (2f * PI.toFloat()) * (520f + 95f * min(vz, 6f)) * dt
                } else vClock = 0f
                vEnvSmooth += (vEnv - vEnvSmooth) * 0.2f
                s += sin(vPhase) * vEnvSmooth * 0.22f
                // 降下警報: 強い下降のあいだ低いうなり。
                if (vz < -3.5f) s += sin(vPhase * 0.4f + 1f) * 0.06f
                // ウィンチ: 速度に合わせて上がる唸り(鋸波っぽく)。
                if (wn > 0f) {
                    wPhase += wn * dt
                    if (wPhase > 1f) wPhase -= 1f
                    s += (wPhase * 2f - 1f) * 0.08f + n * 0.03f
                }
                // 接地音
                if (thump > 0.001f) {
                    tPhase += 2f * PI.toFloat() * 70f * dt
                    s += sin(tPhase) * thump * 0.6f
                    thump *= 0.9995f
                } else tPhase = 0f
                // コイン
                if (ping > 0.001f) {
                    pPhase += 2f * PI.toFloat() * (1100f + 500f * (1f - ping)) * dt
                    s += sin(pPhase) * ping * 0.2f
                    ping *= 0.9993f
                } else pPhase = 0f
                buf[i] = (s.coerceIn(-1f, 1f) * gain * 20000f).toInt().toShort()
            }
            tr.write(buf, 0, buf.size)
        }
    }
}

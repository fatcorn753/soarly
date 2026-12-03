package com.fatcorn753.skyglide

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.*

/** 画面レイアウト。描画とタッチ判定で共有する。単位は px。 */
class HudLayout(val w: Float, val h: Float, val d: Float, insetTop: Float, insetBottom: Float) {
    val topY = insetTop + 12f * d
    val bottomY = h - insetBottom - 12f * d
    val ppm = w / 900f
    val gx = w / 2f
    val gy = h * 0.5f

    val miniR = 48f * d
    val miniCx = 12f * d + miniR
    val miniCy = topY + miniR

    val pauseR = 22f * d
    val pauseCx = w - 12f * d - pauseR
    val pauseCy = topY + pauseR
    val coinRect = RectF(pauseCx - pauseR - 10f * d - 88f * d, topY + 4f * d, pauseCx - pauseR - 10f * d, topY + 44f * d)
    val speedBtnCx = pauseCx
    val speedBtnCy = pauseCy + pauseR + 22f * d

    val barL = miniCx + miniR + 14f * d
    val barR = coinRect.left - 12f * d
    val barCy = topY + 24f * d

    val gR = 44f * d
    val vR = 58f * d
    val speedCx = 12f * d + gR
    val altCx = w - 12f * d - gR
    val gaugeCy = bottomY - vR

    val pill = RectF(10f * d, gaugeCy - vR - 12f * d - 52f * d, w - 10f * d, gaugeCy - vR - 12f * d)

    val panelW = 56f * d
    val panelH = 176f * d
    val ldPanel = RectF(12f * d, pill.top - 12f * d - panelH, 12f * d + panelW, pill.top - 12f * d)
    val pitchPanel = RectF(w - 12f * d - panelW, ldPanel.top, w - 12f * d, ldPanel.bottom)
    val sliderTop get() = pitchPanel.top + 62f * d
    val sliderBottom get() = pitchPanel.bottom - 24f * d

    fun role(px: Float, py: Float): Int {
        if (hypot(px - pauseCx, py - pauseCy) < pauseR + 8f * d) return 4
        if (hypot(px - speedBtnCx, py - speedBtnCy) < 20f * d) return 5
        if (pitchPanel.contains(px, py) || (px > w - 80f * d && py > pitchPanel.top - 20f * d && py < pill.top)) return 3
        if (py >= pill.top - 20f * d && py <= bottomY + 12f * d) return if (px < w / 2f) 1 else 2
        return 0
    }

    fun pitchFromY(py: Float): Float = clamp01(1f - (py - sliderTop) / (sliderBottom - sliderTop))
}

class Gfx {
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val path = Path()
    val rf = RectF()
    private var mini: Bitmap? = null
    private var miniAt = -10f
    private val miniPx = IntArray(32 * 32)

    init {
        p.typeface = Typeface.DEFAULT_BOLD
    }

    fun fill(c: Int) { p.style = Paint.Style.FILL; p.color = c }
    fun stroke(c: Int, wd: Float) { p.style = Paint.Style.STROKE; p.color = c; p.strokeWidth = wd; p.strokeCap = Paint.Cap.ROUND }

    fun text(cv: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align = Paint.Align.CENTER, outline: Int = 0) {
        p.textSize = size
        p.textAlign = align
        if (outline != 0) {
            p.style = Paint.Style.STROKE; p.strokeWidth = size * 0.22f; p.strokeJoin = Paint.Join.ROUND; p.color = outline
            cv.drawText(s, x, y, p)
        }
        p.style = Paint.Style.FILL; p.color = color
        cv.drawText(s, x, y, p)
    }

    fun rrect(cv: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float, color: Int) {
        fill(color)
        rf.set(l, t, r, b)
        cv.drawRoundRect(rf, rad, rad, p)
    }

    fun minimap(world: World, sim: Sim, now: Float): Bitmap {
        var bm = mini
        if (bm == null) {
            bm = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            mini = bm
        }
        if (now - miniAt > 0.5f || now < miniAt) {
            miniAt = now
            val th = world.def.theme
            for (j in 0 until 32) for (i in 0 until 32) {
                val wx = sim.x + (i - 15.5f) * 110f
                val wy = sim.y + (j - 15.5f) * 110f
                val e = world.elev(wx, wy)
                val col = when {
                    world.isWater(e) -> th.water
                    e > world.def.snowLine -> th.snow
                    e > world.def.rockLine -> th.rock
                    else -> th.groundA
                }
                miniPx[j * 32 + i] = mul(col, 0.8f)
            }
            bm.setPixels(miniPx, 0, 32, 0, 0, 32, 32)
        }
        return bm
    }
}

fun mul(c: Int, f: Float): Int {
    val r = (((c shr 16) and 255) * f).toInt().coerceIn(0, 255)
    val g = (((c shr 8) and 255) * f).toInt().coerceIn(0, 255)
    val b = ((c and 255) * f).toInt().coerceIn(0, 255)
    return (c and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
}

fun withAlpha(c: Int, a: Int) = (c and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)

const val TILE = 48f

/** 世界(地形・気流・コイン・発着場)を描く。camX/camY は画面上の (sx0, sy0) に対応する世界座標。 */
fun drawWorld(cv: Canvas, g: Gfx, world: World, collected: Set<Long>, camX: Float, camY: Float, sx0: Float, sy0: Float, ppm: Float, W: Float, H: Float, time: Float, d: Float) {
    val def = world.def
    val th = def.theme
    val x0 = camX - sx0 / ppm
    val x1 = camX + (W - sx0) / ppm
    val y0 = camY - sy0 / ppm
    val y1 = camY + (H - sy0) / ppm
    val i0 = floor(x0 / TILE).toInt()
    val i1 = floor(x1 / TILE).toInt()
    val j0 = floor(y0 / TILE).toInt()
    val j1 = floor(y1 / TILE).toInt()
    val ts = TILE * ppm
    val half = TILE * 0.5f
    val windX = world.windX
    val windY = world.windY
    val p = g.p
    val path = g.path
    val treeCol = th.tree
    val treeLight = mul(th.tree, 1.25f)

    for (j in j0..j1) for (i in i0..i1) {
        val wx = (i + 0.5f) * TILE
        val wy = (j + 0.5f) * TILE
        val e = world.elev(wx, wy)
        val bankF = world.bank
        val water = world.isWater(e)
        val sx = sx0 + (i * TILE - camX) * ppm
        val sy = sy0 + (j * TILE - camY) * ppm
        val chk = ((i + j) and 1) == 0
        var gx = 0f
        var gy = 0f
        if (!water) {
            gx = (world.elev(wx + half, wy) - e) / half
            gy = (world.elev(wx, wy + half) - e) / half
        }
        val slope = hypot(gx, gy)
        val kind: Int = when {
            water -> 2
            e > def.snowLine -> 4
            e > def.rockLine || slope > 0.55f -> 3
            bankF -> 1
            else -> 0
        }
        var col = when (kind) {
            2 -> if (chk) th.water else mul(th.water, 0.96f)
            4 -> if (chk) th.snow else mul(th.snow, 0.97f)
            3 -> if (chk) th.rock else mul(th.rock, 0.94f)
            1 -> if (chk) th.sand else mul(th.sand, 0.95f)
            else -> if (chk) th.groundA else th.groundB
        }
        if (kind != 2) col = mul(col, (1f + (gx + gy) * 0.9f).coerceIn(0.74f, 1.22f))
        g.fill(col)
        cv.drawRect(sx, sy, sx + ts + 1f, sy + ts + 1f, p)
        if (kind != 2 && def.amp > 60f) {
            val lift = (windX * gx + windY * gy) * 1.4f
            if (lift > 0.5f) {
                g.fill(withAlpha(0xFFFFE070.toInt(), (40 + lift * 30f).toInt().coerceAtMost(110)))
                cv.drawRect(sx, sy, sx + ts + 1f, sy + ts + 1f, p)
            }
        }
        if (kind == 0 || kind == 3) {
            val h1 = Noise.hash(i, j, def.seed + 77)
            val cx = sx + ts * (0.25f + 0.5f * Noise.hash(i, j, 5))
            val cy = sy + ts * (0.3f + 0.45f * Noise.hash(i, j, 6))
            if (kind == 0) {
                val fN = Noise.fbm(wx / 500f, wy / 500f, def.seed + 3, 2)
                val dens = def.trees * (0.2f + 1.6f * fN * fN * 1.6f)
                if (h1 < dens) {
                    val r = ts * 0.3f
                    g.fill(0x30000000)
                    rfOval(cv, g, cx + r * 0.4f, cy + r * 0.9f, r * 0.9f, r * 0.45f)
                    path.reset()
                    path.moveTo(cx, cy - r * 1.35f); path.lineTo(cx - r * 0.9f, cy + r * 0.65f); path.lineTo(cx + r * 0.9f, cy + r * 0.65f); path.close()
                    g.fill(treeCol); cv.drawPath(path, p)
                    path.reset()
                    path.moveTo(cx, cy - r * 1.35f); path.lineTo(cx + r * 0.9f, cy + r * 0.65f); path.lineTo(cx, cy + r * 0.65f); path.close()
                    g.fill(treeLight); cv.drawPath(path, p)
                } else if (th.buildings && h1 > 0.965f) {
                    val r = ts * 0.2f
                    g.fill(0xFFC8573C.toInt()); cv.drawRect(cx - r, cy - r, cx + r, cy + r, p)
                    g.fill(0xFF9E3F2B.toInt()); cv.drawRect(cx, cy - r, cx + r, cy + r, p)
                } else if (h1 > 0.93f) {
                    val r = ts * 0.16f
                    g.fill(0xFF8A8F8C.toInt()); cv.drawRect(cx - r, cy - r * 0.8f, cx + r, cy + r * 0.8f, p)
                    g.fill(0xFF6D736F.toInt()); cv.drawRect(cx, cy - r * 0.8f, cx + r, cy + r * 0.8f, p)
                } else if (h1 > 0.8f) {
                    g.fill(if (h1 > 0.9f) 0xFFFFE15A.toInt() else 0xFFF59BC0.toInt())
                    cv.drawCircle(cx, cy, 2f * d, p)
                    cv.drawCircle(cx + 6f * d, cy + 3f * d, 1.8f * d, p)
                }
            } else if (h1 < 0.18f) {
                val r = ts * 0.15f
                g.fill(mul(th.rock, 0.7f)); cv.drawRect(cx - r, cy - r, cx + r, cy + r, p)
            }
        }
    }

    // 風の筋
    g.stroke(0x66FFFFFF, 1.5f * d)
    val wl = hypot(windX, windY)
    if (wl > 0.1f) {
        val ux = windX / wl
        val uy = windY / wl
        for (k in 0 until 14) {
            val hx = Noise.hash(k, 1, 91)
            val hy = Noise.hash(k, 2, 91)
            val period = 900f
            val px = ((hx * period + time * windX * 2f - camX) % period + period) % period
            val py = ((hy * period * 2f + time * windY * 2f - camY) % (period * 2f) + period * 2f) % (period * 2f)
            val sx = px * ppm
            val sy = py * ppm
            val len = 45f * d
            cv.drawLine(sx, sy, sx + ux * len, sy + uy * len, p)
        }
    }

    // 発着場
    drawStrip(cv, g, world, world.start, sx0, sy0, camX, camY, ppm, d)
    if (world.route.size > 1) {
        val gl = world.goal
        if (hypot(gl.x - world.start.x, gl.y - world.start.y) > 50f) drawStrip(cv, g, world, gl, sx0, sy0, camX, camY, ppm, d, goal = true)
    }
    // チェックポイント
    for ((k, cp) in world.checkpoints.withIndex()) {
        val px = sx0 + (cp.x - camX) * ppm
        val py = sy0 + (cp.y - camY) * ppm
        val rr = CP_RADIUS * ppm
        if (px + rr < 0 || px - rr > W || py + rr < 0 || py - rr > H) continue
        g.fill(0x22FFE15A); cv.drawCircle(px, py, rr, p)
        g.stroke(0xFFFFD84A.toInt(), 3f * d); cv.drawCircle(px, py, rr, p)
        g.text(cv, ('A' + k).toString(), px, py + 34f * d, 100f * d, 0xCCFFD84A.toInt())
    }

    // 気流
    world.forCells(x0 - 220f, y0 - 220f, x1 + 220f, y1 + 220f) { c ->
        for (z in c.zones) {
            val px = sx0 + (z.x - camX) * ppm
            val py = sy0 + (z.y - camY) * ppm
            val rr = z.r * ppm
            if (px + rr < 0 || px - rr > W || py + rr < 0 || py - rr > H) continue
            if (z.rain) {
                g.fill(0x66384250); cv.drawCircle(px, py, rr, p)
                g.stroke(0x88DDEEFF.toInt(), 1.5f * d)
                for (k in 0 until 16) {
                    val a = Noise.hash(k, (z.x / 7).toInt(), 3) * 6.28f
                    val rd = sqrt(Noise.hash(k, (z.y / 7).toInt(), 4)) * rr * 0.9f
                    val ox = px + cos(a) * rd
                    val oy = py + sin(a) * rd + ((time * 120f * d + k * 31f) % (30f * d))
                    cv.drawLine(ox, oy, ox - 4f * d, oy + 14f * d, p)
                }
            } else {
                g.fill(0x2E162A18); cv.drawCircle(px, py, rr, p)
            }
        }
        for (t in c.thermals) {
            val px = sx0 + (t.x - camX) * ppm
            val py = sy0 + (t.y - camY) * ppm
            val rr = t.r * ppm
            if (px + rr < 0 || px - rr > W || py + rr < 0 || py - rr > H) continue
            // 雲の影(風下にずらす)
            g.fill(0x24101C10); cv.drawCircle(px + windX * 6f * ppm, py + windY * 6f * ppm, rr * 0.8f, p)
            if (t.s > 5.2f) { g.fill(0x30FFE45A); cv.drawCircle(px, py, rr, p) }
            g.stroke(0xA0FFFFFF.toInt(), 2f * d); cv.drawCircle(px, py, rr, p)
            for (k in 0 until 6) {
                val fr = (time * 0.25f + k / 6f + t.phase) % 1f
                val ang = time * 0.7f + k * 1.047f + t.phase
                val rad = rr * (0.25f + 0.55f * fr)
                g.fill(withAlpha(0xFFFFFFFF.toInt(), (230 * (1f - fr * 0.6f)).toInt()))
                cv.drawCircle(px + cos(ang) * rad, py + sin(ang) * rad, (4.5f - 2f * fr) * d, p)
            }
        }
        for (co in c.coins) {
            if (co.id in collected) continue
            val px = sx0 + (co.x - camX) * ppm
            val py = sy0 + (co.y - camY) * ppm
            if (px < -20 || px > W + 20 || py < -20 || py > H + 20) continue
            val bob = sin(time * 3f + co.x) * 1.5f * d
            g.fill(0x30000000); rfOval(cv, g, px + 3f * d, py + 8f * d, 6f * d, 3f * d)
            g.fill(0xFFF2A81D.toInt()); rfOval(cv, g, px, py + bob, 6.5f * d, 8.5f * d)
            g.fill(0xFFFFD84A.toInt()); rfOval(cv, g, px, py + bob, 4.2f * d, 6.4f * d)
        }
    }
}

fun rfOval(cv: Canvas, g: Gfx, cx: Float, cy: Float, rx: Float, ry: Float) {
    g.rf.set(cx - rx, cy - ry, cx + rx, cy + ry)
    cv.drawOval(g.rf, g.p)
}

private fun drawStrip(cv: Canvas, g: Gfx, world: World, pt: Pt, sx0: Float, sy0: Float, camX: Float, camY: Float, ppm: Float, d: Float, goal: Boolean = false) {
    val px = sx0 + (pt.x - camX) * ppm
    val py = sy0 + (pt.y - camY) * ppm
    cv.save()
    cv.translate(px, py)
    cv.rotate(world.def.dirDeg)
    val hl = 190f * ppm
    val hw = 30f * ppm
    g.fill(0xFFEFDDA8.toInt()); cv.drawRect(-hw, -hl, hw, hl, g.p)
    g.stroke(0xFFFFFFFF.toInt(), 2.5f * d)
    cv.drawLine(-hw + 4f * d, -hl, -hw + 4f * d, hl, g.p)
    cv.drawLine(hw - 4f * d, -hl, hw - 4f * d, hl, g.p)
    for (k in -4..4) cv.drawLine(-hw * 0.4f, k * hl * 0.2f - hl * 0.05f, hw * 0.4f, k * hl * 0.2f - hl * 0.05f, g.p)
    cv.restore()
    // 着陸ゾーンの輪
    g.stroke(withAlpha(0xFFFFFFFF.toInt(), 150), 2.5f * d)
    cv.drawCircle(px, py, GOAL_RADIUS * ppm, g.p)
    if (goal) {
        g.stroke(0xFF5A4A3A.toInt(), 2f * d); cv.drawLine(px, py, px, py - 40f * d, g.p)
        g.fill(0xFFE84A3C.toInt())
        g.path.reset(); g.path.moveTo(px, py - 40f * d); g.path.lineTo(px + 22f * d, py - 33f * d); g.path.lineTo(px, py - 26f * d); g.path.close()
        cv.drawPath(g.path, g.p)
    }
}

fun drawGlider(cv: Canvas, g: Gfx, cx: Float, cy: Float, headingRad: Float, bank: Float, sc: Float, color: Int, shadow: Boolean = false, spec: GliderSpec = GLIDERS[0]) {
    cv.save()
    cv.translate(cx, cy)
    cv.rotate(Math.toDegrees(headingRad.toDouble()).toFloat())
    val p = g.p
    val span = 36f * sc * spec.span * (0.42f + 0.58f * cos(bank))
    val tilt = sin(bank) * 5f * sc
    val wingC = if (shadow) 0x00000000 else 0xFFE6EAEE.toInt()
    val wingT = if (shadow) 0 else color
    val sh = if (shadow) 0x30000000 else 0
    fun wing(xa: Float, xb: Float, ya: Float, yb: Float, chord: Float, col: Int) {
        g.path.reset()
        g.path.moveTo(xa, ya - chord); g.path.lineTo(xb, yb - chord * 0.7f); g.path.lineTo(xb, yb + chord * 0.7f); g.path.lineTo(xa, ya + chord); g.path.close()
        g.fill(if (shadow) sh else col)
        cv.drawPath(g.path, p)
    }
    // 翼(左右) 内側はグレー、先端は機体色。バンク側の翼は少し下がって見える。
    val chord = 4.6f * sc * spec.chord
    val yl = -3f * sc + tilt
    val yr = -3f * sc - tilt
    wing(-span * 0.45f, 0f, yl * 0.4f, -3f * sc, chord, mul(0xFFE6EAEE.toInt(), 0.9f))
    wing(0f, span * 0.45f, -3f * sc, yr * 0.4f, chord, 0xFFF4F6F8.toInt())
    wing(-span, -span * 0.45f, yl, yl * 0.4f, chord * spec.taper, mul(wingT, 0.85f))
    wing(span * 0.45f, span, yr * 0.4f, yr, chord * spec.taper, wingT)
    // 胴体
    g.fill(if (shadow) sh else 0xFFB9C0C7.toInt())
    g.rf.set(-1.8f * sc, -15f * sc * spec.body, 1.8f * sc, 22f * sc * spec.body)
    cv.drawRoundRect(g.rf, 2f * sc, 2f * sc, p)
    if (!shadow) {
        g.fill(0xFF2A3350.toInt())
        g.rf.set(-2.4f * sc, -13f * sc, 2.4f * sc, -5f * sc)
        cv.drawOval(g.rf, p)
    }
    // 尾翼
    val tb = 22f * sc * spec.body
    g.fill(if (shadow) sh else 0xFFD5DADF.toInt())
    when (spec.tail) {
        1 -> { cv.drawRect(-12f * sc, tb - 4f * sc, 12f * sc, tb - 0.5f * sc, p) }
        2 -> {
            for (sgn in intArrayOf(-1, 1)) {
                g.path.reset()
                g.path.moveTo(0f, tb - 6f * sc); g.path.lineTo(sgn * 9f * sc, tb + 1f * sc); g.path.lineTo(sgn * 9f * sc, tb + 3.5f * sc); g.path.lineTo(0f, tb - 1f * sc); g.path.close()
                cv.drawPath(g.path, p)
            }
        }
        else -> cv.drawRect(-9f * sc, tb - 4f * sc, 9f * sc, tb - 0.5f * sc, p)
    }
    cv.restore()
}

fun drawFlightFrame(cv: Canvas, g: Gfx, sim: Sim, input: Input, lay: HudLayout, hint: String?, paused: Boolean) {
    val world = sim.world
    val d = lay.d
    val W = lay.w
    val H = lay.h
    val p = g.p
    val ppm = lay.ppm
    val gx = lay.gx
    val gy = lay.gy
    drawWorld(cv, g, world, sim.collected, sim.x, sim.y, gx, gy, ppm, W, H, sim.t, d)

    // 軌跡
    if (sim.trailN > 1) {
        for (i in 0 until sim.trailN - 1) {
            val a = (150f * (1f - i / sim.trailN.toFloat())).toInt()
            g.stroke(withAlpha(0xFFFFFFFF.toInt(), a), 2f * d)
            cv.drawLine(gx + (sim.trailX[i] - sim.x) * ppm, gy + (sim.trailY[i] - sim.y) * ppm,
                gx + (sim.trailX[i + 1] - sim.x) * ppm, gy + (sim.trailY[i + 1] - sim.y) * ppm, p)
        }
    }
    // ウィンチのロープ
    if (sim.phase == Phase.WINCH) {
        g.stroke(0xFF4A3A2A.toInt(), 1.8f * d)
        cv.drawLine(gx, gy, gx + (world.start.x - sim.x) * ppm, gy + (world.start.y - sim.y) * ppm, p)
    }
    // 影と機体
    val agl = sim.agl
    val off = min(agl * 0.06f, 26f) * d
    drawGlider(cv, g, gx + off, gy + off * 1.2f, sim.heading, sim.bank, d * 1.55f, 0, shadow = true, spec = sim.glider)
    drawGlider(cv, g, gx, gy, sim.heading, sim.bank, d * 1.55f, sim.glider.color, spec = sim.glider)

    drawHud(cv, g, sim, input, lay, hint, paused)
}

private fun pointer(cv: Canvas, g: Gfx, lay: HudLayout, sim: Sim, tx: Float, ty: Float, color: Int, label: String) {
    val d = lay.d
    val sx = lay.gx + (tx - sim.x) * lay.ppm
    val sy = lay.gy + (ty - sim.y) * lay.ppm
    val l = 34f * d
    val r = lay.w - 34f * d
    val t = lay.topY + 110f * d
    val b = lay.pill.top - 16f * d
    var px = sx
    var py = sy
    val dx = sx - lay.gx
    val dy = sy - lay.gy
    val inside = sx in l..r && sy in t..b
    if (!inside) {
        var k = 1f
        if (dx > 0f) k = min(k, (r - lay.gx) / dx) else if (dx < 0f) k = min(k, (l - lay.gx) / dx)
        if (dy > 0f) k = min(k, (b - lay.gy) / dy) else if (dy < 0f) k = min(k, (t - lay.gy) / dy)
        px = lay.gx + dx * k
        py = lay.gy + dy * k
    }
    val ang = atan2(dy, dx) + (PI / 2).toFloat()
    cv.save(); cv.translate(px, py); cv.rotate(Math.toDegrees(ang.toDouble()).toFloat())
    g.path.reset(); g.path.moveTo(0f, -13f * d); g.path.lineTo(11f * d, 10f * d); g.path.lineTo(0f, 5f * d); g.path.lineTo(-11f * d, 10f * d); g.path.close()
    g.fill(0x40000000); cv.translate(1.5f * d, 2f * d); cv.drawPath(g.path, g.p); cv.translate(-1.5f * d, -2f * d)
    g.fill(color); cv.drawPath(g.path, g.p)
    cv.restore()
    g.p.textSize = 11f * d
    val tw = g.p.measureText(label) + 16f * d
    val lx = px.coerceIn(tw / 2f + 4f * d, lay.w - tw / 2f - 4f * d)
    g.rrect(cv, lx - tw / 2f, py + 16f * d, lx + tw / 2f, py + 34f * d, 9f * d, 0xCC2A2F33.toInt())
    g.text(cv, label, lx, py + 29.5f * d, 11f * d, 0xFFFFFFFF.toInt())
}

fun drawHud(cv: Canvas, g: Gfx, sim: Sim, input: Input, lay: HudLayout, hint: String?, paused: Boolean) {
    val d = lay.d
    val W = lay.w
    val world = sim.world
    val def = world.def
    val p = g.p
    val flying = sim.phase == Phase.FLY || sim.phase == Phase.WINCH
    val panel = 0xB0262B30.toInt()

    // ポインター
    if (!paused) {
        val sd = hypot(world.start.x - sim.x, world.start.y - sim.y)
        val remainCps = sim.nextCp < world.checkpoints.size
        if (def.free) {
            if (sd > 300f) pointer(cv, g, lay, sim, world.start.x, world.start.y, 0xFF3A66DB.toInt(), "HOME " + Units.dist(sd))
        } else {
            val tgt = sim.target()
            val td = hypot(tgt.x - sim.x, tgt.y - sim.y)
            val label = if (remainCps) "WAYPOINT ${'A' + sim.nextCp}" else "GOAL"
            pointer(cv, g, lay, sim, tgt.x, tgt.y, if (remainCps) 0xFFFFD84A.toInt() else 0xFF8E4FD8.toInt(), "$label ${Units.dist(td)}")
            if (world.route.size == 2 && sd > 500f) pointer(cv, g, lay, sim, world.start.x, world.start.y, 0xFF3A66DB.toInt(), "START ${Units.dist(sd)}")
        }
    }

    // ミニマップ
    run {
        val bm = g.minimap(world, sim, sim.t)
        cv.save()
        g.path.reset(); g.path.addCircle(lay.miniCx, lay.miniCy, lay.miniR, Path.Direction.CW)
        cv.clipPath(g.path)
        g.rf.set(lay.miniCx - lay.miniR, lay.miniCy - lay.miniR, lay.miniCx + lay.miniR, lay.miniCy + lay.miniR)
        p.style = Paint.Style.FILL; p.color = 0xFFFFFFFF.toInt(); p.isFilterBitmap = true
        cv.drawBitmap(bm, null, g.rf, p)
        g.fill(0x22000000); cv.drawCircle(lay.miniCx, lay.miniCy, lay.miniR, p)
        val mr = lay.miniR / (16f * 110f)
        fun dot(tx: Float, ty: Float, col: Int, label: String?) {
            var dx = (tx - sim.x) * mr
            var dy = (ty - sim.y) * mr
            val dl = hypot(dx, dy)
            val lim = lay.miniR - 6f * d
            if (dl > lim) { dx *= lim / dl; dy *= lim / dl }
            g.fill(col); cv.drawCircle(lay.miniCx + dx, lay.miniCy + dy, 5f * d, p)
            if (label != null) g.text(cv, label, lay.miniCx + dx, lay.miniCy + dy + 3.5f * d, 9f * d, 0xFF222222.toInt())
        }
        if (!def.free) {
            dot(world.start.x, world.start.y, 0xFF3A66DB.toInt(), null)
            for ((k, cp) in world.checkpoints.withIndex()) dot(cp.x, cp.y, 0xFFFFD84A.toInt(), ('A' + k).toString())
            dot(world.goal.x, world.goal.y, 0xFFE8483C.toInt(), null)
        } else dot(world.start.x, world.start.y, 0xFF3A66DB.toInt(), null)
        cv.restore()
        g.stroke(0xFFFFFFFF.toInt(), 3f * d); cv.drawCircle(lay.miniCx, lay.miniCy, lay.miniR, p)
        cv.save(); cv.translate(lay.miniCx, lay.miniCy); cv.rotate(Math.toDegrees(sim.heading.toDouble()).toFloat())
        g.path.reset(); g.path.moveTo(0f, -8f * d); g.path.lineTo(6f * d, 7f * d); g.path.lineTo(0f, 3f * d); g.path.lineTo(-6f * d, 7f * d); g.path.close()
        g.fill(0xFFFFFFFF.toInt()); cv.drawPath(g.path, p); cv.restore()
    }

    // 進捗バー
    if (!def.free) {
        val frac = clamp01(1f - sim.remaining() / max(world.routeLen, 1f))
        g.rrect(cv, lay.barL, lay.barCy - 7f * d, lay.barR, lay.barCy + 7f * d, 7f * d, 0xE6FFFFFF.toInt())
        val fr = lay.barL + (lay.barR - lay.barL) * frac
        if (fr - lay.barL > 10f * d) g.rrect(cv, lay.barL, lay.barCy - 7f * d, fr, lay.barCy + 7f * d, 7f * d, 0xFF3A66DB.toInt())
        g.fill(0xFFE8483C.toInt())
        g.path.reset(); g.path.moveTo(lay.barR + 2f * d, lay.barCy - 10f * d); g.path.lineTo(lay.barR + 14f * d, lay.barCy - 5f * d); g.path.lineTo(lay.barR + 2f * d, lay.barCy); g.path.close()
        cv.drawPath(g.path, p)
        g.stroke(0xFF5A4A3A.toInt(), 1.5f * d); cv.drawLine(lay.barR + 2f * d, lay.barCy - 10f * d, lay.barR + 2f * d, lay.barCy + 8f * d, p)
    } else {
        g.rrect(cv, lay.barL, lay.barCy - 12f * d, lay.barR, lay.barCy + 12f * d, 12f * d, 0xB0262B30.toInt())
        val hd = hypot(sim.x - world.start.x, sim.y - world.start.y)
        g.text(cv, "HOME " + Units.dist(hd), (lay.barL + lay.barR) / 2f, lay.barCy + 5f * d, 13f * d, 0xFFFFFFFF.toInt())
    }

    // コイン・一時停止・倍速
    g.rrect(cv, lay.coinRect.left, lay.coinRect.top, lay.coinRect.right, lay.coinRect.bottom, 20f * d, 0xE6FFFFFF.toInt())
    g.fill(0xFFF2A81D.toInt()); cv.drawCircle(lay.coinRect.left + 20f * d, lay.coinRect.centerY(), 11f * d, p)
    g.fill(0xFFFFD84A.toInt()); cv.drawCircle(lay.coinRect.left + 20f * d, lay.coinRect.centerY(), 7.5f * d, p)
    g.text(cv, "${sim.coins}", lay.coinRect.left + 38f * d, lay.coinRect.centerY() + 6f * d, 17f * d, 0xFF222222.toInt(), Paint.Align.LEFT)
    g.fill(0xE6FFFFFF.toInt()); cv.drawCircle(lay.pauseCx, lay.pauseCy, lay.pauseR, p)
    g.fill(0xFF222222.toInt())
    cv.drawRect(lay.pauseCx - 7f * d, lay.pauseCy - 8f * d, lay.pauseCx - 2.5f * d, lay.pauseCy + 8f * d, p)
    cv.drawRect(lay.pauseCx + 2.5f * d, lay.pauseCy - 8f * d, lay.pauseCx + 7f * d, lay.pauseCy + 8f * d, p)

    g.fill(0xB0262B30.toInt()); cv.drawCircle(lay.speedBtnCx, lay.speedBtnCy, 16f * d, p)
    g.text(cv, "x${input.speedMul}", lay.speedBtnCx, lay.speedBtnCy + 5f * d, 13f * d, 0xFFFFFFFF.toInt())

    val gs = hypot(sim.gsx, sim.gsy)
    // 左: L/D パネル
    run {
        val r = lay.ldPanel
        g.rrect(cv, r.left, r.top, r.right, r.bottom, 24f * d, panel)
        g.text(cv, tr("滑空比", "L/D"), r.centerX(), r.top + 17f * d, 11f * d, 0xCCFFFFFF.toInt())
        val ld = sim.ldNow
        g.text(cv, if (ld.isInfinite()) "∞" else if (ld > 99f) "99" else "${ld.roundToInt()}", r.centerX(), r.top + 42f * d, 24f * d, 0xFFFFFFFF.toInt())
        val tr = r.top + 52f * d
        val tb = r.bottom - 24f * d
        val bw = 16f * d
        g.rrect(cv, r.centerX() - bw / 2f, tr, r.centerX() + bw / 2f, tb, 8f * d, 0x40FFFFFF)
        val fillF = if (ld.isInfinite()) 1f else clamp01(ld / 45f)
        val req = if (def.free) -1f else sim.requiredLd()
        val good = ld.isInfinite() || (req >= 0f && ld >= req) || (req < 0f && ld >= 20f)
        g.rrect(cv, r.centerX() - bw / 2f, tb - (tb - tr) * fillF, r.centerX() + bw / 2f, tb, 8f * d, if (good) 0xFF2FC25B.toInt() else 0xFFE9A12B.toInt())
        if (req > 0f) {
            val my = tb - (tb - tr) * clamp01(req / 45f)
            g.fill(0xFFE8483C.toInt())
            g.path.reset(); g.path.moveTo(r.centerX() - bw / 2f - 2f * d, my); g.path.lineTo(r.centerX() - bw / 2f - 11f * d, my - 7f * d); g.path.lineTo(r.centerX() - bw / 2f - 11f * d, my + 7f * d); g.path.close()
            cv.drawPath(g.path, p)
            g.text(cv, tr("必要 ${min(req, 99f).roundToInt()}", "Need ${min(req, 99f).roundToInt()}"), r.centerX(), r.bottom - 7f * d, 10f * d, 0xCCFFFFFF.toInt())
        }
    }
    // 右: ピッチ
    run {
        val r = lay.pitchPanel
        g.rrect(cv, r.left, r.top, r.right, r.bottom, 24f * d, panel)
        g.text(cv, tr("ピッチ", "Pitch"), r.centerX(), r.top + 17f * d, 11f * d, 0xCCFFFFFF.toInt())
        g.text(cv, "${((0.25f - input.pitch) * 30f).roundToInt()}°", r.centerX(), r.top + 42f * d, 21f * d, 0xFFFFFFFF.toInt())
        val tt = lay.sliderTop
        val tb = lay.sliderBottom
        val bw = 40f * d
        g.rrect(cv, r.centerX() - bw / 2f, tt, r.centerX() + bw / 2f, tb, 10f * d, 0x40FFFFFF)
        val ty = tb - (tb - tt) * input.pitch
        val bestY = tb - (tb - tt) * 0.25f
        // 最良より遅い側(失速に近い)を赤で示す
        g.rrect(cv, r.centerX() - bw / 2f, bestY, r.centerX() + bw / 2f, tb, 10f * d, 0xFFC94A3F.toInt())
        g.rrect(cv, r.centerX() - bw / 2f, ty - 10f * d, r.centerX() + bw / 2f, ty + 10f * d, 10f * d, 0xFFFFFFFF.toInt())
        val lab = if (abs(input.pitch - 0.25f) < 0.04f) tr("最良", "Best") else if (input.pitch > 0.25f) tr("速い", "Fast") else tr("遅い", "Slow")
        g.text(cv, lab, r.centerX(), r.bottom - 7f * d, 10f * d, 0xCCFFFFFF.toInt())
    }
    // バンク操作
    run {
        val r = lay.pill
        g.rrect(cv, r.left, r.top, r.right, r.bottom, 26f * d, 0x66FFFFFF)
        val kn = 22f * d
        val lx = r.left + 8f * d + kn
        val rx = r.right - 8f * d - kn
        val cy = r.centerY()
        val lp = input.bank < -0.1f
        val rp = input.bank > 0.1f
        g.fill(if (lp) 0xFFFFFFFF.toInt() else 0xCCEFEFEF.toInt()); cv.drawCircle(lx, cy, kn * (if (lp) 1.08f else 1f), p)
        g.fill(if (rp) 0xFFFFFFFF.toInt() else 0xCCEFEFEF.toInt()); cv.drawCircle(rx, cy, kn * (if (rp) 1.08f else 1f), p)
        g.stroke(0xFF2A2F33.toInt(), 3f * d)
        cv.drawLine(lx + 4f * d, cy - 9f * d, lx - 4f * d, cy, p); cv.drawLine(lx - 4f * d, cy, lx + 4f * d, cy + 9f * d, p)
        cv.drawLine(rx - 4f * d, cy - 9f * d, rx + 4f * d, cy, p); cv.drawLine(rx + 4f * d, cy, rx - 4f * d, cy + 9f * d, p)
    }
    // ゲージ 3 つ
    fun gauge(cx: Float, rad: Float, frac: Float, color: Int, big: String, unit: String, sub: String?) {
        val cy = lay.gaugeCy
        g.fill(0xCC262B30.toInt()); cv.drawCircle(cx, cy, rad, p)
        g.rf.set(cx - rad + 7f * d, cy - rad + 7f * d, cx + rad - 7f * d, cy + rad - 7f * d)
        g.stroke(0x33FFFFFF, 7f * d); cv.drawArc(g.rf, 135f, 270f, false, p)
        g.stroke(color, 7f * d); if (frac > 0.01f) cv.drawArc(g.rf, 135f, 270f * clamp01(frac), false, p)
        g.text(cv, big, cx, cy + 8f * d, rad * 0.62f, 0xFFFFFFFF.toInt())
        g.text(cv, unit, cx, cy + 25f * d, 11f * d, 0xCCFFFFFF.toInt())
        if (sub != null) g.text(cv, sub, cx, cy + 40f * d, 10f * d, 0xCCFFFFFF.toInt())
    }
    gauge(lay.speedCx, lay.gR, gs / 60f, 0xFF3E8BFF.toInt(), Units.speed(gs), Units.speedUnit(), null)
    gauge(lay.altCx, lay.gR, sim.agl / 2000f, 0xFF29C4D8.toInt(), Units.alt(sim.alt), Units.altUnit(), "AGL ${Units.alt(sim.agl)}")
    run {
        val cx = lay.w / 2f
        val cy = lay.gaugeCy
        val rad = lay.vR
        g.fill(0xCC262B30.toInt()); cv.drawCircle(cx, cy, rad, p)
        g.rf.set(cx - rad + 8f * d, cy - rad + 8f * d, cx + rad - 8f * d, cy + rad - 8f * d)
        g.stroke(0x33FFFFFF, 8f * d); cv.drawArc(g.rf, 0f, 360f, false, p)
        val vz = sim.vz
        val sw = 180f * clamp01(abs(vz) / 6f)
        val up = vz >= 0f
        g.stroke(if (up) 0xFF2FC25B.toInt() else 0xFFE8483C.toInt(), 8f * d)
        if (sw > 1f) cv.drawArc(g.rf, -90f, if (up) sw else -sw, false, p)
        val ang = Math.toRadians((-90f + (if (up) sw else -sw)).toDouble())
        g.stroke(0xFFFFFFFF.toInt(), 3f * d)
        cv.drawLine(cx + cos(ang).toFloat() * (rad - 16f * d), cy + sin(ang).toFloat() * (rad - 16f * d), cx + cos(ang).toFloat() * (rad + 1f * d), cy + sin(ang).toFloat() * (rad + 1f * d), p)
        g.text(cv, Units.vario(vz), cx, cy + 6f * d, 34f * d, 0xFFFFFFFF.toInt())
        g.text(cv, Units.varioUnit(), cx, cy + 24f * d, 12f * d, 0xCCFFFFFF.toInt())
        g.text(cv, "Ave. " + Units.vario(sim.avgVz), cx, cy + 41f * d, 10f * d, 0xCCFFFFFF.toInt())
    }

    // メッセージ
    if (sim.phase == Phase.WINCH) {
        g.text(cv, tr("ウィンチで上昇中…", "Winch launch…"), W / 2f, lay.topY + 130f * d, 20f * d, 0xFFFFFFFF.toInt(), outline = 0xCC2A2F33.toInt())
    } else if (sim.cpFlash > 0f) {
        g.text(cv, "CHECKPOINT!", W / 2f, lay.topY + 130f * d, 26f * d, 0xFFFFD84A.toInt(), outline = 0xCC2A2F33.toInt())
    } else if (hint == null && !def.free && def.id == 1 && sim.flyTime in 20f..45f) {
        g.text(cv, tr("左のバーが赤い印より上なら、ゴールに届く", "If the bar is above the red mark, you can reach the goal"), W / 2f, lay.ldPanel.top - 14f * d, 15f * d, 0xFFFFFFFF.toInt(), outline = 0xCC2A2F33.toInt())
    } else if (hint != null) {
        g.text(cv, hint, W / 2f, lay.ldPanel.top - 14f * d, 16f * d, 0xFFFFFFFF.toInt(), outline = 0xCC2A2F33.toInt())
    }
    if (flying && sim.phase == Phase.FLY && sim.agl < 90f && sim.vz < -0.3f) {
        if ((sim.t * 3f).toInt() % 2 == 0) g.text(cv, tr("高度が低い!", "LOW ALTITUDE!"), W / 2f, lay.topY + 160f * d, 20f * d, 0xFFFF6A5A.toInt(), outline = 0xCC2A2F33.toInt())
    }
}

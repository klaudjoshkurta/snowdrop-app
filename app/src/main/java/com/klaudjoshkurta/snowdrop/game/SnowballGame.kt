package com.klaudjoshkurta.snowdrop.game

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private val SkyTop = Color(0xFF7FA7D9)
private val SkyBottom = Color(0xFFDCE8F5)
private val FarPines = Color(0xFFA9C3DC)
private val NearPines = Color(0xFF7E9FBF)
private val SnowWhite = Color(0xFFF8FBFF)
private val SnowBlue = Color(0xFFCFDDEE)
private val SnowLine = Color(0xFFB4C8E0)
private val Ink = Color(0xFF1F2D4D)
private val CaneRed = Color(0xFFD32F2F)
private val Band = Color(0xFF7A1F1F)
private val ElfGreen = Color(0xFF2E9D5A)
private val ElfHatRed = Color(0xFFD7263D)
private val Skin = Color(0xFFF6C9A0)
private val Cheek = Color(0xFFF28C8C)
private val Fur = Color(0xFF8A5A36)
private val FurLight = Color(0xFFC49A6C)
private val Antler = Color(0xFFD9BE8C)
private val BaubleGold = Color(0xFFFFC83D)
private val GoodText = Color(0xFF1B7F3B)
private val BadText = Color(0xFFC62828)
private val Accent = Color(0xFFD7263D)

@Composable
fun SnowballGame(modifier: Modifier = Modifier) {
    val state = remember { SnowballGameState() }
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val insets = WindowInsets.safeDrawing
    val topInset = insets.getTop(density).toFloat()
    val bottomInset = insets.getBottom(density).toFloat()

    SideEffect {
        state.topInset = topInset
        state.bottomInset = bottomInset
    }

    LaunchedEffect(state) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            state.update(((now - last) / 1_000_000_000f).coerceAtMost(0.05f))
            last = now
        }
    }

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { state.resize(it.width.toFloat(), it.height.toFloat()) }
            .pointerInput(state) {
                // Slingshot: press anywhere, pull back, let go to throw.
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (state.press(down.position)) return@awaitEachGesture
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        state.aimAt(change.position)
                        change.consume()
                    }
                    state.release()
                }
            }
            .drawWithCache {
                // Static scenery, rebuilt only when the size changes.
                val skyBrush = Brush.verticalGradient(listOf(SkyTop, SkyBottom))
                val farPines = pineRow(size.width, state.groundY - size.height * 0.03f, size.height * 0.16f, 9, Random(1))
                val nearPines = pineRow(size.width, state.groundY, size.height * 0.11f, 7, Random(2))
                val dp = 1.dp.toPx()

                onDrawBehind {
                    state.tick // redraw every frame

                    drawRect(skyBrush)
                    drawPath(farPines, FarPines)
                    drawPath(nearPines, NearPines)
                    drawRect(
                        Brush.verticalGradient(listOf(SnowWhite, SnowBlue), startY = state.groundY, endY = size.height),
                        topLeft = Offset(0f, state.groundY),
                        size = Size(size.width, size.height - state.groundY),
                    )

                    with(state) {
                        hideouts.forEach { h ->
                            h.ledgeRect()?.let { drawLedge(it, unit) }
                            // Clip at the wall's base so a ducking peeker never pokes out below it.
                            h.peeker?.let { p ->
                                clipRect(bottom = h.surfaceY()) { drawPeeker(p, h.headCenter(), unit, h.hitTime) }
                            }
                            drawSnowWall(h.wallRect(), unit, dp)
                        }
                    }
                    state.baubles.forEach { drawFlyingBauble(Offset(it.x, it.y), state.unit, state.time) }

                    drawSlingshot(state, dp)
                    state.snowballs.forEach { drawSnowball(Offset(it.x, it.y), state.ballRadius) }
                    state.puffs.forEach { p ->
                        val k = p.age / PuffLifetime
                        repeat(7) { i ->
                            val a = 2 * PI * i / 7
                            val d = state.ballRadius * (0.6f + k * 2.2f)
                            drawCircle(
                                SnowWhite,
                                radius = state.ballRadius * 0.4f * (1f - k),
                                center = Offset(p.x + d * cos(a).toFloat(), p.y + d * sin(a).toFloat()),
                            )
                        }
                    }

                    state.flakes.forEach { f ->
                        drawCircle(Color.White, radius = f.radiusDp * dp, center = Offset(f.x * size.width, f.y * size.height), alpha = 0.8f)
                    }

                    drawSnowballHud(state, textMeasurer, dp)
                }
            }
    )
}

/** A row of simple triangular pine silhouettes standing on [baseY]. */
private fun pineRow(width: Float, baseY: Float, maxHeight: Float, count: Int, random: Random) = Path().apply {
    for (i in 0 until count) {
        val cx = width * (i + 0.2f + random.nextFloat() * 0.6f) / count
        val h = maxHeight * (0.6f + random.nextFloat() * 0.4f)
        val half = h * 0.32f
        // Two stacked triangles per tree
        moveTo(cx, baseY - h)
        lineTo(cx + half * 0.75f, baseY - h * 0.45f)
        lineTo(cx - half * 0.75f, baseY - h * 0.45f)
        close()
        moveTo(cx, baseY - h * 0.7f)
        lineTo(cx + half, baseY)
        lineTo(cx - half, baseY)
        close()
    }
}

private fun DrawScope.drawLedge(r: Rect, unit: Float) {
    // Icicles hanging underneath
    val icicles = Path().apply {
        var x = r.left + unit * 0.2f
        var k = 0
        while (x < r.right - unit * 0.2f) {
            val len = unit * if (k % 2 == 0) 0.35f else 0.22f
            moveTo(x - unit * 0.07f, r.bottom - 1f)
            lineTo(x, r.bottom + len)
            lineTo(x + unit * 0.07f, r.bottom - 1f)
            close()
            x += unit * 0.28f
            k++
        }
    }
    drawPath(icicles, Color(0xFFDDEBFA))
    drawRoundRect(SnowBlue, topLeft = r.topLeft, size = r.size, cornerRadius = CornerRadius(unit * 0.15f))
    drawRoundRect(
        SnowWhite,
        topLeft = r.topLeft - Offset(0f, unit * 0.05f),
        size = Size(r.width, r.height * 0.6f),
        cornerRadius = CornerRadius(unit * 0.15f),
    )
}

/** A wall of packed snow blocks; drawn after the peeker so it hides their body. */
private fun DrawScope.drawSnowWall(r: Rect, unit: Float, dp: Float) {
    drawRoundRect(SnowWhite, topLeft = r.topLeft, size = r.size, cornerRadius = CornerRadius(unit * 0.12f))
    val rows = 2
    val rowH = r.height / rows
    for (row in 0 until rows) {
        val y = r.top + rowH * row
        if (row > 0) drawLine(SnowLine, Offset(r.left, y), Offset(r.right, y), strokeWidth = 1.5f * dp)
        val blocks = 3
        val offset = if (row % 2 == 0) 0f else r.width / blocks / 2f
        for (b in 1 until blocks + 1) {
            val x = r.left + offset + r.width * b / blocks
            if (x < r.right - 2 * dp) drawLine(SnowLine, Offset(x, y), Offset(x, y + rowH), strokeWidth = 1.5f * dp)
        }
    }
    drawRoundRect(SnowLine, topLeft = r.topLeft, size = r.size, cornerRadius = CornerRadius(unit * 0.12f), style = Stroke(1.5f * dp))
    // Snow cap on top
    drawRoundRect(
        Color.White,
        topLeft = Offset(r.left - unit * 0.06f, r.top - unit * 0.08f),
        size = Size(r.width + unit * 0.12f, unit * 0.18f),
        cornerRadius = CornerRadius(unit * 0.09f),
    )
}

private fun DrawScope.drawPeeker(kind: Peeker, head: Offset, u: Float, hitTime: Float) {
    val knocked = hitTime >= 0f
    val k = if (knocked) (hitTime / HitAnimSeconds).coerceIn(0f, 1f) else 0f
    val tilt = if (knocked) -35f * k else 0f
    rotate(tilt, pivot = head + Offset(0f, u * 0.8f)) {
        when (kind) {
            Peeker.Elf -> drawElf(head, u, knocked)
            Peeker.Reindeer -> drawReindeer(head, u, knocked)
        }
        if (knocked) {
            // Snow splattered on the face
            drawCircle(SnowWhite, radius = u * 0.18f, center = head + Offset(u * 0.1f, 0f))
            drawCircle(SnowWhite, radius = u * 0.1f, center = head + Offset(-u * 0.15f, u * 0.12f))
        }
    }
}

private fun DrawScope.drawElf(c: Offset, u: Float, dizzy: Boolean) {
    // Body (mostly hidden by the wall)
    drawRoundRect(ElfGreen, topLeft = Offset(c.x - u * 0.4f, c.y + u * 0.3f), size = Size(u * 0.8f, u * 1f), cornerRadius = CornerRadius(u * 0.2f))
    // Pointy ears
    listOf(-1f, 1f).forEach { s ->
        val ear = Path().apply {
            moveTo(c.x + s * u * 0.3f, c.y - u * 0.08f)
            lineTo(c.x + s * u * 0.62f, c.y - u * 0.2f)
            lineTo(c.x + s * u * 0.32f, c.y + u * 0.14f)
            close()
        }
        drawPath(ear, Skin)
    }
    drawCircle(Skin, radius = u * 0.38f, center = c)
    // Face
    if (dizzy) {
        listOf(-1f, 1f).forEach { s ->
            val e = c + Offset(s * u * 0.13f, -u * 0.02f)
            drawLine(Ink, e - Offset(u * 0.05f, u * 0.05f), e + Offset(u * 0.05f, u * 0.05f), strokeWidth = u * 0.04f)
            drawLine(Ink, e - Offset(u * 0.05f, -u * 0.05f), e + Offset(u * 0.05f, -u * 0.05f), strokeWidth = u * 0.04f)
        }
    } else {
        drawCircle(Ink, radius = u * 0.045f, center = c + Offset(-u * 0.13f, -u * 0.02f))
        drawCircle(Ink, radius = u * 0.045f, center = c + Offset(u * 0.13f, -u * 0.02f))
        drawArc(Ink, 20f, 140f, false, topLeft = c + Offset(-u * 0.1f, u * 0.02f), size = Size(u * 0.2f, u * 0.14f), style = Stroke(u * 0.035f, cap = StrokeCap.Round))
    }
    drawCircle(Cheek, radius = u * 0.06f, center = c + Offset(-u * 0.22f, u * 0.1f), alpha = 0.7f)
    drawCircle(Cheek, radius = u * 0.06f, center = c + Offset(u * 0.22f, u * 0.1f), alpha = 0.7f)
    // Floppy hat with pompom
    val hat = Path().apply {
        moveTo(c.x - u * 0.4f, c.y - u * 0.18f)
        quadraticTo(c.x - u * 0.1f, c.y - u * 0.9f, c.x + u * 0.45f, c.y - u * 0.75f)
        quadraticTo(c.x + u * 0.15f, c.y - u * 0.55f, c.x + u * 0.4f, c.y - u * 0.18f)
        close()
    }
    drawPath(hat, ElfHatRed)
    drawRoundRect(Color.White, topLeft = Offset(c.x - u * 0.44f, c.y - u * 0.26f), size = Size(u * 0.88f, u * 0.14f), cornerRadius = CornerRadius(u * 0.07f))
    drawCircle(Color.White, radius = u * 0.1f, center = Offset(c.x + u * 0.47f, c.y - u * 0.74f))
}

private fun DrawScope.drawReindeer(c: Offset, u: Float, dizzy: Boolean) {
    // Antlers
    listOf(-1f, 1f).forEach { s ->
        val antler = Path().apply {
            moveTo(c.x + s * u * 0.18f, c.y - u * 0.3f)
            lineTo(c.x + s * u * 0.35f, c.y - u * 0.85f)
            moveTo(c.x + s * u * 0.27f, c.y - u * 0.58f)
            lineTo(c.x + s * u * 0.55f, c.y - u * 0.7f)
            moveTo(c.x + s * u * 0.32f, c.y - u * 0.75f)
            lineTo(c.x + s * u * 0.2f, c.y - u * 0.95f)
        }
        drawPath(antler, Antler, style = Stroke(u * 0.09f, cap = StrokeCap.Round))
        // Ears
        drawOval(Fur, topLeft = Offset(c.x + s * u * 0.32f - u * 0.15f, c.y - u * 0.32f), size = Size(u * 0.3f, u * 0.16f))
    }
    // Body (mostly hidden)
    drawRoundRect(Fur, topLeft = Offset(c.x - u * 0.38f, c.y + u * 0.3f), size = Size(u * 0.76f, u * 1f), cornerRadius = CornerRadius(u * 0.2f))
    // Head and muzzle
    drawOval(Fur, topLeft = Offset(c.x - u * 0.33f, c.y - u * 0.38f), size = Size(u * 0.66f, u * 0.8f))
    drawOval(FurLight, topLeft = Offset(c.x - u * 0.22f, c.y + u * 0.05f), size = Size(u * 0.44f, u * 0.32f))
    drawCircle(Ink, radius = u * 0.08f, center = Offset(c.x, c.y + u * 0.12f)) // nose
    if (dizzy) {
        listOf(-1f, 1f).forEach { s ->
            val e = c + Offset(s * u * 0.14f, -u * 0.1f)
            drawLine(Ink, e - Offset(u * 0.05f, u * 0.05f), e + Offset(u * 0.05f, u * 0.05f), strokeWidth = u * 0.04f)
            drawLine(Ink, e - Offset(u * 0.05f, -u * 0.05f), e + Offset(u * 0.05f, -u * 0.05f), strokeWidth = u * 0.04f)
        }
    } else {
        drawCircle(Ink, radius = u * 0.05f, center = c + Offset(-u * 0.14f, -u * 0.1f))
        drawCircle(Ink, radius = u * 0.05f, center = c + Offset(u * 0.14f, -u * 0.1f))
    }
}

private fun DrawScope.drawFlyingBauble(c: Offset, u: Float, time: Float) {
    val r = u * 0.38f
    drawCircle(
        Brush.radialGradient(listOf(BaubleGold.copy(alpha = 0.45f), Color.Transparent), c, r * 2.4f),
        radius = r * 2.4f,
        center = c,
    )
    drawLine(Color(0xFF9E9E9E), c - Offset(0f, r * 1.6f), c - Offset(0f, r * 1.1f), strokeWidth = r * 0.12f)
    drawRect(Color(0xFFBDB38A), topLeft = c - Offset(r * 0.25f, r * 1.2f), size = Size(r * 0.5f, r * 0.3f))
    drawCircle(
        Brush.radialGradient(listOf(Color(0xFFFFF3C4), BaubleGold, Color(0xFFB8860B)), c - Offset(r * 0.35f, r * 0.35f), r * 1.5f),
        radius = r,
        center = c,
    )
    // Twinkle
    val t = (sin(time * 6f) + 1f) / 2f
    drawCircle(Color.White, radius = r * (0.12f + t * 0.1f), center = c + Offset(-r * 0.35f, -r * 0.35f))
}

private fun DrawScope.drawSnowball(c: Offset, r: Float) {
    drawCircle(
        Brush.radialGradient(listOf(Color.White, SnowWhite, SnowLine), c - Offset(r * 0.3f, r * 0.3f), r * 1.4f),
        radius = r,
        center = c,
    )
}

private fun DrawScope.drawSlingshot(state: SnowballGameState, dp: Float) {
    val u = state.unit
    val s = state.sling
    val left = s + Offset(-u * 0.55f, 0f)
    val right = s + Offset(u * 0.55f, 0f)
    val fork = Offset(s.x, s.y + u * 0.9f)
    val base = Offset(s.x, state.groundY)
    val ball = state.loadedBall

    // Spare snowballs piled at the base
    listOf(Offset(-1.1f, -0.2f), Offset(-0.75f, -0.2f), Offset(-0.93f, -0.5f)).forEach { o ->
        drawSnowball(Offset(s.x + o.x * u, state.groundY + o.y * u), state.ballRadius)
    }

    // Back band, ball, then front band so the ball sits in the pouch
    drawLine(Band, left, ball, strokeWidth = 3f * dp, cap = StrokeCap.Round)

    // Trajectory preview while aiming
    state.aimVelocity?.let { v ->
        val g = state.gravity
        for (i in 1..14) {
            val t = i * 0.05f
            val p = Offset(state.sling.x + v.x * t, state.sling.y + v.y * t + 0.5f * g * t * t)
            val alpha = 1f - i / 15f
            drawCircle(Color.White, radius = state.ballRadius * 0.42f, center = p, alpha = alpha)
            drawCircle(Ink, radius = state.ballRadius * 0.42f, center = p, alpha = 0.6f * alpha, style = Stroke(1.5f * dp))
        }
    }

    // Candy-cane fork: white stroke, then red dashes for stripes
    val cane = Path().apply {
        moveTo(base.x, base.y)
        lineTo(fork.x, fork.y)
        moveTo(left.x, left.y)
        quadraticTo(left.x, fork.y, fork.x, fork.y)
        quadraticTo(right.x, fork.y, right.x, right.y)
    }
    val w = u * 0.22f
    drawPath(cane, Color.White, style = Stroke(w, cap = StrokeCap.Round))
    drawPath(cane, CaneRed, style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(w * 0.8f, w * 0.8f))))

    if (state.phase == Phase.Playing) drawSnowball(ball, state.ballRadius)
    drawLine(Band, right, ball, strokeWidth = 3f * dp, cap = StrokeCap.Round)
}

private fun DrawScope.drawSnowballHud(state: SnowballGameState, textMeasurer: TextMeasurer, dp: Float) {
    val margin = 16f * dp
    val top = state.topInset + margin

    if (state.phase != Phase.Ready) {
        drawText(textMeasurer, "${state.score}", Offset(margin, top), TextStyle(color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold))
        val secs = kotlin.math.ceil(state.timeLeft).toInt()
        val timeLayout = textMeasurer.measure(
            "0:%02d".format(secs.coerceAtMost(59)).let { if (secs >= 60) "1:00" else it },
            TextStyle(color = if (secs <= 10) Accent else Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold),
        )
        drawText(timeLayout, topLeft = Offset(size.width - margin - timeLayout.size.width, top + 2f * dp))
        // Time bar under the HUD
        val barTop = top + timeLayout.size.height + 8f * dp
        val barWidth = size.width - margin * 2
        drawRoundRect(Color.White.copy(alpha = 0.5f), Offset(margin, barTop), Size(barWidth, 6f * dp), CornerRadius(3f * dp))
        drawRoundRect(
            if (secs <= 10) Accent else Ink,
            Offset(margin, barTop),
            Size(barWidth * state.timeLeft / RoundSeconds, 6f * dp),
            CornerRadius(3f * dp),
        )
    }

    state.scoreTexts.forEach { t ->
        val layout = textMeasurer.measure(
            t.text,
            TextStyle(color = if (t.good) GoodText else BadText, fontSize = 20.sp, fontWeight = FontWeight.Bold),
        )
        drawText(
            layout,
            topLeft = Offset(t.x - layout.size.width / 2f, t.y - layout.size.height),
            alpha = (1f - t.age / ScoreTextLifetime).coerceIn(0f, 1f),
        )
    }

    val lines = when (state.phase) {
        Phase.Ready -> listOf(
            "Snowball Toss" to TextStyle(color = Ink, fontSize = 34.sp, fontWeight = FontWeight.Bold),
            "Pull back anywhere and let go to throw" to TextStyle(color = Ink.copy(alpha = 0.8f), fontSize = 15.sp),
            "Elves +1 · baubles +5 · reindeer −2" to TextStyle(color = Ink.copy(alpha = 0.8f), fontSize = 15.sp),
            "Tap to start" to TextStyle(color = Accent, fontSize = 20.sp, fontWeight = FontWeight.Bold),
        )
        Phase.GameOver -> listOf(
            "Time's up!" to TextStyle(color = Ink, fontSize = 34.sp, fontWeight = FontWeight.Bold),
            "Score ${state.score}  ·  Best ${state.best}" to TextStyle(color = Ink.copy(alpha = 0.8f), fontSize = 18.sp),
            "Tap to play again" to TextStyle(color = Accent, fontSize = 20.sp, fontWeight = FontWeight.Bold),
        )
        Phase.Playing -> return
    }
    // Soft panel behind the text so it reads over the scenery
    val maxWidth = (size.width * 0.82f).toInt()
    val layouts = lines.map { (text, style) ->
        textMeasurer.measure(text, style.copy(textAlign = TextAlign.Center), constraints = Constraints(maxWidth = maxWidth))
    }
    val gap = 12f * dp
    val total = layouts.sumOf { it.size.height } + gap * (layouts.size - 1)
    var y = size.height * 0.3f - total / 2f
    val panelPad = 20f * dp
    drawRoundRect(
        Color.White.copy(alpha = 0.75f),
        topLeft = Offset(size.width * 0.05f, y - panelPad),
        size = Size(size.width * 0.9f, total + panelPad * 2),
        cornerRadius = CornerRadius(20f * dp),
    )
    layouts.forEach { layout ->
        drawText(layout, topLeft = Offset((size.width - layout.size.width) / 2f, y))
        y += layout.size.height + gap
    }
}

@Preview(widthDp = 360, heightDp = 720)
@Composable
private fun SnowballGamePreview() {
    SnowballGame()
}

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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.positionChange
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
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

private val SkyTop = Color(0xFF0B1026)
private val SkyBottom = Color(0xFF2B3A67)
private val FarHills = Color(0xFF1A2747)
private val NearHills = Color(0xFF223358)
private val Snow = Color(0xFFF4F8FF)
private val SnowShadow = Color(0xFFC9D6EA)
private val Gold = Color(0xFFFFD54F)
private val WindowLight = Color(0xFFFFE08A)
private val Brick = Color(0xFF8D3B2F)
private val SleighRed = Color(0xFFD32F2F)
private val SleighDark = Color(0xFF8E1B1B)
private val Runner = Color(0xFFE0B040)
private val Sack = Color(0xFF8D6E4A)
private val StormCloud = Color(0xFF454B63)
private val Pine = Color(0xFF2E7D4F)
private val WallColors = listOf(Color(0xFF6D4C41), Color(0xFF455A64), Color(0xFF7B5E57), Color(0xFF4E5D6C))
private val GiftColors = listOf(
    Color(0xFFE53935) to Gold,
    Color(0xFF1E88E5) to Snow,
    Color(0xFF43A047) to Color(0xFFE53935),
    Color(0xFF8E24AA) to Gold,
)

@Composable
fun SleighGame(modifier: Modifier = Modifier) {
    val state = remember { SleighGameState() }
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val insets = WindowInsets.safeDrawing
    val topInset = insets.getTop(density).toFloat()
    val bottomInset = insets.getBottom(density).toFloat()

    SideEffect {
        state.topInset = topInset
        state.bottomInset = bottomInset
    }

    // Game loop: one update per display frame.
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
                // Drag = steer altitude, quick tap = drop a present.
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (state.pressWhenIdle()) return@awaitEachGesture
                    var moved = 0f
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            val quick = change.uptimeMillis - down.uptimeMillis < 300
                            if (moved < viewConfiguration.touchSlop && quick) state.dropGift()
                            break
                        }
                        val dy = change.positionChange().y
                        moved += abs(dy) + abs(change.positionChange().x)
                        state.dragBy(dy)
                        change.consume()
                    }
                }
            }
            .drawWithCache {
                val skyBrush = Brush.verticalGradient(listOf(SkyTop, SkyBottom))
                val random = Random(5)
                val stars = List(50) {
                    Offset(random.nextFloat() * size.width, random.nextFloat() * size.height * 0.5f) to
                        (0.6f + random.nextFloat()) * density.density
                }
                val moonCenter = Offset(size.width * 0.82f, size.height * 0.12f)
                val moonRadius = minOf(size.width, size.height) * 0.06f
                val moonGlow = Brush.radialGradient(
                    listOf(Color.White.copy(alpha = 0.22f), Color.Transparent),
                    center = moonCenter,
                    radius = moonRadius * 3f,
                )
                val dp = 1.dp.toPx()

                onDrawBehind {
                    state.tick // read every frame so this redraws

                    drawRect(skyBrush)
                    stars.forEach { (p, r) -> drawCircle(Color.White, radius = r, center = p, alpha = 0.75f) }
                    drawCircle(moonGlow, radius = moonRadius * 3f, center = moonCenter)
                    drawCircle(Color(0xFFFFF8E1), radius = moonRadius, center = moonCenter)

                    // Parallax hills: further layers scroll slower
                    drawHills(state.groundY - size.height * 0.10f, size.height * 0.04f, size.width * 0.8f, state.distance * 0.15f, FarHills)
                    drawHills(state.groundY - size.height * 0.05f, size.height * 0.03f, size.width * 0.5f, state.distance * 0.35f, NearHills)

                    drawRect(
                        Brush.verticalGradient(listOf(Snow, SnowShadow), startY = state.groundY, endY = size.height),
                        topLeft = Offset(0f, state.groundY),
                        size = Size(size.width, size.height - state.groundY),
                    )

                    state.houses.forEach { drawHouse(state, it, dp) }
                    state.clouds.forEach { drawStormCloud(it) }
                    state.gifts.forEach { g ->
                        val (box, ribbon) = GiftColors[g.colorIndex % GiftColors.size]
                        drawGift(Offset(g.x, g.y), state.giftSize, g.rotation, box, ribbon)
                    }
                    state.splats.forEach { s ->
                        val k = s.age / SplatLifetime
                        repeat(5) { i ->
                            val angle = PI + PI * i / 4
                            val d = state.giftSize * (0.4f + k)
                            drawCircle(
                                Snow,
                                radius = state.giftSize * 0.15f * (1f - k),
                                center = Offset(s.x + d * kotlin.math.cos(angle).toFloat(), s.y + d * sin(angle).toFloat()),
                            )
                        }
                    }

                    drawSleigh(state, dp)

                    state.flakes.forEach { f ->
                        drawCircle(Snow, radius = f.radiusDp * dp, center = Offset(f.x * size.width, f.y * size.height), alpha = 0.6f)
                    }

                    drawHud(state, textMeasurer, dp)
                }
            }
    )
}

private fun DrawScope.drawHills(baseY: Float, amplitude: Float, wavelength: Float, offset: Float, color: Color) {
    val path = Path().apply {
        moveTo(0f, size.height)
        val steps = 32
        for (i in 0..steps) {
            val x = size.width * i / steps
            val phase = (x + offset) / wavelength * 2f * PI.toFloat()
            val y = baseY - amplitude * (sin(phase) * 0.7f + sin(phase * 2.3f) * 0.3f)
            lineTo(x, y)
        }
        lineTo(size.width, size.height)
        close()
    }
    drawPath(path, color)
}

private fun DrawScope.drawHouse(state: SleighGameState, h: House, dp: Float) = with(state) {
    val wallTop = h.wallTop()
    val wall = WallColors[h.colorIndex % WallColors.size]

    // Chimney first so the roof covers its base, plus a few drifting smoke puffs.
    val cx = h.chimneyCenterX()
    val cTop = h.chimneyTop()
    val cw = chimneyWidth
    repeat(3) { k ->
        val p = ((state.time * 0.5f + k / 3f) % 1f)
        drawCircle(
            Color(0xFFB0B8C8),
            radius = cw * (0.25f + p * 0.35f),
            center = Offset(cx - p * cw * 1.5f, cTop - cw * 0.3f - p * chimneyHeight * 1.6f),
            alpha = (1f - p) * 0.35f,
        )
    }
    drawRect(Brick, topLeft = Offset(cx - cw / 2f, cTop), size = Size(cw, h.roofY(cx) - cTop + chimneyHeight * 0.5f))
    drawRoundRect(
        Snow,
        topLeft = Offset(cx - cw * 0.6f, cTop - cw * 0.12f),
        size = Size(cw * 1.2f, cw * 0.28f),
        cornerRadius = CornerRadius(cw * 0.14f),
    )

    // Walls
    drawRect(wall, topLeft = Offset(h.x, wallTop), size = Size(h.width, h.wallHeight))

    // Windows (lit) and door
    val random = Random(h.windowSeed)
    val winSize = h.width * 0.16f
    val winY = wallTop + h.wallHeight * 0.25f
    listOf(0.15f, 0.65f).forEach { fx ->
        if (winY + winSize < groundY) {
            val topLeft = Offset(h.x + h.width * fx, winY)
            drawRect(
                Brush.radialGradient(
                    listOf(WindowLight.copy(alpha = 0.35f), Color.Transparent),
                    center = topLeft + Offset(winSize / 2f, winSize / 2f),
                    radius = winSize * 1.3f,
                ),
                topLeft = topLeft - Offset(winSize * 0.8f, winSize * 0.8f),
                size = Size(winSize * 2.6f, winSize * 2.6f),
            )
            drawRect(
                if (random.nextFloat() < 0.8f || h.delivered) WindowLight else Color(0xFF3A3F55),
                topLeft = topLeft,
                size = Size(winSize, winSize),
            )
            drawLine(wall, topLeft + Offset(winSize / 2f, 0f), topLeft + Offset(winSize / 2f, winSize), strokeWidth = 1.5f * dp)
            drawLine(wall, topLeft + Offset(0f, winSize / 2f), topLeft + Offset(winSize, winSize / 2f), strokeWidth = 1.5f * dp)
        }
    }
    val doorW = h.width * 0.14f
    val doorH = (h.wallHeight * 0.45f).coerceAtMost(doorW * 1.8f)
    val doorLeft = h.x + h.width * 0.43f
    drawRect(Color(0xFF3E2723), topLeft = Offset(doorLeft, groundY - doorH), size = Size(doorW, doorH))
    if (h.delivered) {
        // A wreath appears on houses that got their present
        val c = Offset(doorLeft + doorW / 2f, groundY - doorH * 0.65f)
        drawCircle(Pine, radius = doorW * 0.32f, center = c, style = Stroke(width = doorW * 0.16f))
        drawCircle(Color(0xFFE53935), radius = doorW * 0.08f, center = c + Offset(0f, doorW * 0.3f))
    }

    // Snowy roof with a shadowed underside
    val overhang = h.width * 0.06f
    val roof = Path().apply {
        moveTo(h.x - overhang, wallTop + overhang * 0.4f)
        lineTo(h.x + h.width / 2f, wallTop - h.roofHeight)
        lineTo(h.right() + overhang, wallTop + overhang * 0.4f)
        close()
    }
    drawPath(roof, Snow)
    drawLine(
        SnowShadow,
        Offset(h.x - overhang, wallTop + overhang * 0.4f),
        Offset(h.right() + overhang, wallTop + overhang * 0.4f),
        strokeWidth = 3f * dp,
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.drawStormCloud(c: Cloud) {
    val r = c.radius
    val puffs = listOf(Offset(-0.55f, 0.15f) to 0.55f, Offset(0f, -0.1f) to 0.75f, Offset(0.6f, 0.15f) to 0.5f)
    puffs.forEach { (o, s) -> drawCircle(StormCloud, radius = r * s, center = Offset(c.x + o.x * r, c.y + o.y * r)) }
    drawCircle(Color(0xFF5D6480), radius = r * 0.45f, center = Offset(c.x - r * 0.1f, c.y - r * 0.3f))
    // Little lightning bolt so it reads as "danger"
    val bolt = Path().apply {
        moveTo(c.x + r * 0.05f, c.y + r * 0.35f)
        lineTo(c.x - r * 0.15f, c.y + r * 0.75f)
        lineTo(c.x + r * 0.05f, c.y + r * 0.7f)
        lineTo(c.x - r * 0.1f, c.y + r * 1.05f)
    }
    drawPath(bolt, Gold, style = Stroke(width = r * 0.08f, cap = StrokeCap.Round))
}

private fun DrawScope.drawGift(center: Offset, s: Float, rotation: Float, box: Color, ribbon: Color) {
    rotate(rotation, pivot = center) {
        val topLeft = center - Offset(s / 2f, s / 2f)
        val band = s * 0.18f
        drawRoundRect(box, topLeft, Size(s, s), CornerRadius(s * 0.1f))
        drawRect(ribbon, Offset(center.x - band / 2f, topLeft.y), Size(band, s))
        drawRect(ribbon, Offset(topLeft.x, center.y - band / 2f), Size(s, band))
        drawCircle(ribbon, radius = band * 0.9f, center = Offset(center.x - band * 0.8f, topLeft.y - band * 0.3f))
        drawCircle(ribbon, radius = band * 0.9f, center = Offset(center.x + band * 0.8f, topLeft.y - band * 0.3f))
    }
}

private fun DrawScope.drawSleigh(state: SleighGameState, dp: Float) {
    val w = state.sleighWidth
    val h = state.sleighHeight
    val tilt = (state.sleighVy / state.height * 25f).coerceIn(-18f, 18f)

    translate(state.sleighX, state.sleighY) {
        rotate(tilt, pivot = Offset.Zero) {
            // Magic sparkle trail
            repeat(6) { k ->
                val p = ((state.time * 2f + k / 6f) % 1f)
                drawCircle(
                    Gold,
                    radius = h * 0.06f * (1f - p),
                    center = Offset(-w * 0.5f - p * w * 0.8f, h * 0.4f + sin((p + k) * 9f) * h * 0.12f),
                    alpha = 1f - p,
                )
            }
            // Sack of presents peeking out the back
            drawCircle(Sack, radius = h * 0.32f, center = Offset(-w * 0.2f, -h * 0.25f))
            drawGift(Offset(-w * 0.02f, -h * 0.22f), h * 0.3f, 12f, GiftColors[2].first, GiftColors[2].second)

            // Body
            val body = Path().apply {
                moveTo(-w * 0.46f, -h * 0.45f)
                quadraticTo(-w * 0.36f, -h * 0.5f, -w * 0.32f, -h * 0.2f)
                lineTo(w * 0.22f, -h * 0.05f)
                quadraticTo(w * 0.42f, -h * 0.1f, w * 0.44f, -h * 0.35f)
                quadraticTo(w * 0.52f, h * 0.1f, w * 0.38f, h * 0.25f)
                lineTo(-w * 0.4f, h * 0.25f)
                close()
            }
            drawPath(body, SleighRed)
            drawLine(Gold, Offset(-w * 0.36f, h * 0.08f), Offset(w * 0.36f, h * 0.08f), strokeWidth = 2f * dp, cap = StrokeCap.Round)
            drawPath(body, SleighDark, style = Stroke(width = 1.5f * dp))

            // Runners and struts
            val runner = Path().apply {
                moveTo(-w * 0.45f, h * 0.45f)
                lineTo(w * 0.36f, h * 0.45f)
                quadraticTo(w * 0.56f, h * 0.45f, w * 0.5f, h * 0.22f)
            }
            drawPath(runner, Runner, style = Stroke(width = 3f * dp, cap = StrokeCap.Round))
            listOf(-0.28f, 0.22f).forEach { fx ->
                drawLine(Runner, Offset(w * fx, h * 0.25f), Offset(w * fx, h * 0.45f), strokeWidth = 2.5f * dp)
            }
        }
    }
}

private fun DrawScope.drawHud(state: SleighGameState, textMeasurer: TextMeasurer, dp: Float) {
    val margin = 16f * dp
    val top = state.topInset + margin

    if (state.phase != Phase.Ready) {
        drawGift(Offset(margin + 10f * dp, top + 14f * dp), 18f * dp, 0f, GiftColors[0].first, GiftColors[0].second)
        drawText(
            textMeasurer,
            "${state.score}",
            Offset(margin + 28f * dp, top),
            TextStyle(color = Snow, fontSize = 22.sp, fontWeight = FontWeight.Bold),
        )
        if (state.best > 0) {
            val bestLayout = textMeasurer.measure("Best ${state.best}", TextStyle(color = SnowShadow, fontSize = 16.sp))
            drawText(bestLayout, topLeft = Offset(size.width - margin - bestLayout.size.width, top + 4f * dp))
        }
    }

    val popupStyle = TextStyle(color = Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    state.popups.forEach { p ->
        val layout = textMeasurer.measure(p.text, popupStyle)
        drawText(
            layout,
            topLeft = Offset(p.x - layout.size.width / 2f, p.y - layout.size.height),
            alpha = (1f - p.age / PopupLifetime).coerceIn(0f, 1f),
        )
    }

    when (state.phase) {
        Phase.Ready -> drawCenteredLines(
            textMeasurer,
            listOf(
                "Sleigh Flyer" to TextStyle(color = Snow, fontSize = 34.sp, fontWeight = FontWeight.Bold),
                "Drag up and down to fly · tap to drop a present" to TextStyle(color = SnowShadow, fontSize = 15.sp),
                "Land presents in chimneys, avoid roofs and storm clouds" to TextStyle(color = SnowShadow, fontSize = 15.sp),
                "Tap to start" to TextStyle(color = Gold, fontSize = 20.sp, fontWeight = FontWeight.Bold),
            ),
        )
        Phase.GameOver -> drawCenteredLines(
            textMeasurer,
            listOf(
                "Crashed!" to TextStyle(color = Snow, fontSize = 34.sp, fontWeight = FontWeight.Bold),
                "Delivered ${state.score}  ·  Best ${state.best}" to TextStyle(color = SnowShadow, fontSize = 18.sp),
                "Tap to fly again" to TextStyle(color = Gold, fontSize = 20.sp, fontWeight = FontWeight.Bold),
            ),
        )
        Phase.Playing -> Unit
    }
}

private fun DrawScope.drawCenteredLines(textMeasurer: TextMeasurer, lines: List<Pair<String, TextStyle>>) {
    val maxWidth = (size.width * 0.86f).toInt()
    val layouts = lines.map { (text, style) ->
        textMeasurer.measure(text, style.copy(textAlign = TextAlign.Center), constraints = Constraints(maxWidth = maxWidth))
    }
    val gap = 12.dp.toPx()
    val total = layouts.sumOf { it.size.height } + gap * (layouts.size - 1)
    var y = size.height * 0.62f - total / 2f
    layouts.forEach { layout ->
        drawText(layout, topLeft = Offset((size.width - layout.size.width) / 2f, y))
        y += layout.size.height + gap
    }
}

@Preview(widthDp = 360, heightDp = 720)
@Composable
private fun SleighGamePreview() {
    SleighGame()
}

package com.klaudjoshkurta.snowdrop.game

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

enum class Phase { Ready, Playing, GameOver }

/** A house scrolling past. [x] is its left wall; the roof is a simple pitched triangle. */
class House(
    var x: Float,
    val width: Float,
    val wallHeight: Float,
    val roofHeight: Float,
    /** Chimney centre as a fraction of the width. */
    val chimneyAt: Float,
    val colorIndex: Int,
    val windowSeed: Int,
) {
    var delivered = false
}

class Cloud(var x: Float, val y: Float, val radius: Float)

class Gift(var x: Float, var y: Float, var vy: Float, val colorIndex: Int) {
    var rotation = 0f
}

class Popup(val text: String, val x: Float, var y: Float) {
    var age = 0f
}

class Splat(val x: Float, val y: Float) {
    var age = 0f
}

/** Background snowflake; x/y are fractions of the screen. */
class Flake(var x: Float, var y: Float, val radiusDp: Float, val speed: Float)

internal const val PopupLifetime = 0.9f
internal const val SplatLifetime = 0.5f
private const val GiftCooldown = 0.35f

/**
 * Sleigh Flyer game logic. World objects are plain fields; [tick] changes every frame so the
 * canvas redraws without recomposition.
 */
class SleighGameState(private val random: Random = Random.Default) {
    var phase by mutableStateOf(Phase.Ready)
        private set
    var score by mutableIntStateOf(0)
        private set
    var best by mutableIntStateOf(0)
        private set
    var tick by mutableLongStateOf(0L)
        private set

    // --- Layout (pixels) ---
    var width = 0f
        private set
    var height = 0f
        private set
    var topInset = 0f
    var bottomInset = 0f

    val groundY get() = height - bottomInset - height * 0.06f
    val sleighX get() = width * 0.25f
    val sleighWidth get() = min(width, height) * 0.17f
    val sleighHeight get() = sleighWidth * 0.5f
    val giftSize get() = sleighWidth * 0.18f
    val chimneyWidth get() = sleighWidth * 0.3f
    val chimneyHeight get() = height * 0.05f
    private val topLimit get() = topInset + sleighHeight

    // --- Sleigh ---
    var sleighY = 0f
        private set
    var sleighVy = 0f
        private set
    private var targetY = 0f

    // --- World ---
    /** Total distance flown, for parallax backgrounds. */
    var distance = 0f
        private set
    var time = 0f
        private set
    val houses = mutableListOf<House>()
    val clouds = mutableListOf<Cloud>()
    val gifts = mutableListOf<Gift>()
    val popups = mutableListOf<Popup>()
    val splats = mutableListOf<Splat>()
    val flakes = List(80) {
        Flake(
            x = random.nextFloat(),
            y = random.nextFloat(),
            radiusDp = 0.8f + random.nextFloat() * 1.6f,
            speed = 0.03f + random.nextFloat() * 0.05f,
        )
    }

    private var elapsed = 0f
    private var speed = 0f
    private var cloudIn = 0f
    private var giftCooldown = 0f
    private var sinceGameOver = 0f

    // --- House geometry helpers ---
    fun House.wallTop() = groundY - wallHeight
    fun House.right() = x + width

    /** Height of the roof surface at screen x (only meaningful inside the house). */
    fun House.roofY(at: Float): Float {
        val half = width / 2f
        val fromCentre = abs(at - (x + half)) / half
        return wallTop() - roofHeight * (1f - fromCentre).coerceIn(0f, 1f)
    }

    fun House.chimneyCenterX() = x + width * chimneyAt
    fun House.chimneyTop() = roofY(chimneyCenterX()) - chimneyHeight

    fun resize(width: Float, height: Float) {
        val first = this.width == 0f
        this.width = width
        this.height = height
        if (first) {
            sleighY = height * 0.35f
            targetY = sleighY
        }
    }

    /** Finger down while not playing: start or restart. Returns true if it was consumed. */
    fun pressWhenIdle(): Boolean = when (phase) {
        Phase.Ready -> { start(); true }
        Phase.GameOver -> { if (sinceGameOver > 0.8f) start(); true }
        Phase.Playing -> false
    }

    fun dragBy(dy: Float) {
        if (phase != Phase.Playing) return
        targetY = (targetY + dy * 1.3f).coerceIn(topLimit, groundY)
    }

    fun dropGift() {
        if (phase != Phase.Playing || giftCooldown > 0f) return
        giftCooldown = GiftCooldown
        gifts += Gift(
            x = sleighX - sleighWidth * 0.1f,
            y = sleighY + sleighHeight * 0.2f,
            vy = sleighVy * 0.5f,
            colorIndex = random.nextInt(4),
        )
    }

    private fun start() {
        houses.clear(); clouds.clear(); gifts.clear(); popups.clear(); splats.clear()
        score = 0
        elapsed = 0f
        cloudIn = 4f
        giftCooldown = 0f
        sleighY = height * 0.35f
        targetY = sleighY
        sleighVy = 0f
        addHouse(width * 0.9f)
        phase = Phase.Playing
    }

    fun update(dt: Float) {
        if (width == 0f) return
        time += dt

        flakes.forEach { f ->
            f.y += f.speed * dt
            f.x -= (if (phase == Phase.Playing) 0.04f else 0.01f) * dt
            if (f.y > 1.02f || f.x < -0.02f) {
                f.y = if (f.y > 1.02f) -0.02f else random.nextFloat()
                f.x = if (f.x < -0.02f) 1.02f else random.nextFloat()
            }
        }
        popups.forEach { it.age += dt; it.y -= height * 0.06f * dt }
        popups.removeAll { it.age > PopupLifetime }
        splats.forEach { it.age += dt }
        splats.removeAll { it.age > SplatLifetime }

        when (phase) {
            Phase.Ready -> sleighY = height * 0.35f + sin(time * 2f) * height * 0.01f
            Phase.Playing -> step(dt)
            Phase.GameOver -> sinceGameOver += dt
        }
        tick++
    }

    private fun step(dt: Float) {
        elapsed += dt
        giftCooldown = max(0f, giftCooldown - dt)
        speed = width * (0.32f + min(elapsed / 60f, 1f) * 0.28f)
        val dx = speed * dt
        distance += dx

        // Scroll the world
        houses.forEach { it.x -= dx }
        houses.removeAll { it.right() < 0f }
        while (houses.last().right() < width * 1.3f) {
            addHouse(houses.last().right() + width * (0.08f + random.nextFloat() * 0.25f))
        }
        clouds.forEach { it.x -= dx * 1.15f }
        clouds.removeAll { it.x + it.radius * 2f < 0f }
        cloudIn -= dt
        if (cloudIn <= 0f) {
            val r = width * (0.07f + random.nextFloat() * 0.03f)
            // Anywhere between the top of the screen and just above the tallest rooftops.
            val lowest = groundY - height * 0.4f
            val y = topLimit + r + random.nextFloat() * (lowest - topLimit - r).coerceAtLeast(0f)
            clouds += Cloud(width + r * 2f, y, r)
            cloudIn = max(1.6f, 4.5f - elapsed / 30f) * (0.7f + random.nextFloat() * 0.6f)
        }

        // Sleigh eases towards the dragged altitude
        val newY = sleighY + (targetY - sleighY) * min(1f, dt * 6f)
        sleighVy = if (dt > 0f) (newY - sleighY) / dt else 0f
        sleighY = newY

        updateGifts(dt, dx)
        if (sleighCrashed()) gameOver()
    }

    private fun updateGifts(dt: Float, dx: Float) {
        val gravity = height * 1.6f
        val iterator = gifts.iterator()
        while (iterator.hasNext()) {
            val g = iterator.next()
            val prevY = g.y
            g.vy += gravity * dt
            g.y += g.vy * dt
            g.x -= dx * 0.12f // a little air drag: lags slightly behind the sleigh
            g.rotation += 140f * dt

            val chimney = houses.firstOrNull { h ->
                abs(g.x - h.chimneyCenterX()) <= chimneyWidth / 2f + giftSize * 0.15f &&
                    prevY <= h.chimneyTop() && g.y >= h.chimneyTop()
            }
            if (chimney != null) {
                iterator.remove()
                if (!chimney.delivered) {
                    chimney.delivered = true
                    score += 1
                    popups += Popup("+1", chimney.chimneyCenterX(), chimney.chimneyTop())
                }
                continue
            }

            val hitHouse = houses.firstOrNull { g.x in it.x..it.right() && g.y >= it.roofY(g.x) }
            if (hitHouse != null || g.y >= groundY) {
                iterator.remove()
                splats += Splat(g.x, hitHouse?.roofY(g.x) ?: groundY)
            }
        }
    }

    private fun sleighCrashed(): Boolean {
        val bottom = sleighY + sleighHeight * 0.45f
        if (bottom >= groundY) return true

        val left = sleighX - sleighWidth * 0.4f
        val right = sleighX + sleighWidth * 0.4f
        val top = sleighY - sleighHeight * 0.4f
        for (h in houses) {
            if (right < h.x || left > h.right()) continue
            // Roof: test three points along the runners
            if (listOf(left, sleighX, right).any { it in h.x..h.right() && bottom >= h.roofY(it) }) return true
            // Chimney: rectangle overlap
            val cl = h.chimneyCenterX() - chimneyWidth / 2f
            val cr = cl + chimneyWidth
            if (right > cl && left < cr && bottom > h.chimneyTop()) return true
        }
        return clouds.any { c ->
            hypot(c.x - sleighX, c.y - sleighY) < c.radius * 0.85f + sleighHeight * 0.4f
        }
    }

    private fun addHouse(x: Float) {
        val grow = min(elapsed / 60f, 1f) // houses get taller as you go
        val w = width * (0.26f + random.nextFloat() * 0.16f)
        houses += House(
            x = x,
            width = w,
            wallHeight = height * (0.07f + random.nextFloat() * (0.07f + grow * 0.07f)),
            roofHeight = w * (0.25f + random.nextFloat() * 0.15f),
            chimneyAt = 0.25f + random.nextFloat() * 0.5f,
            colorIndex = random.nextInt(4),
            windowSeed = random.nextInt(),
        )
    }

    private fun gameOver() {
        best = max(best, score)
        sinceGameOver = 0f
        phase = Phase.GameOver
    }
}

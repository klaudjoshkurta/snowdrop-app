package com.klaudjoshkurta.snowdrop.game

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

enum class Peeker { Elf, Reindeer }

/**
 * A snow fort something can pop up from. [fx] is its x as a fraction of the width,
 * [level] its height above the ground as a fraction of the height (0 = on the ground).
 */
class Hideout(val fx: Float, val level: Float) {
    var peeker: Peeker? = null
    /** 0 = hidden behind the wall, 1 = fully popped up. */
    var rise = 0f
    var stayLeft = 0f
    /** Seconds since it was hit, or -1 if not hit. */
    var hitTime = -1f
    val hittable get() = peeker != null && rise > 0.35f && hitTime < 0f
}

class Snowball(var x: Float, var y: Float, var vx: Float, var vy: Float)

class FlyingBauble(var x: Float, val baseY: Float, val speed: Float) {
    var age = 0f
    val y get() = baseY + sin(age * 3f) * 0.04f * baseY
}

class Puff(val x: Float, val y: Float) {
    var age = 0f
}

class ScoreText(val text: String, val x: Float, var y: Float, val good: Boolean) {
    var age = 0f
}

internal const val RoundSeconds = 60f
internal const val PuffLifetime = 0.45f
internal const val ScoreTextLifetime = 0.9f
internal const val HitAnimSeconds = 0.5f
private const val ThrowCooldown = 0.25f

/**
 * Snowball Toss game logic: slingshot aiming, snowball physics, pop-up targets and a timed round.
 * [tick] changes every frame so the canvas redraws without recomposition.
 */
class SnowballGameState(private val random: Random = Random.Default) {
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

    val groundY get() = height - bottomInset - height * 0.08f
    /** Base size everything is scaled from (roughly one elf). */
    val unit get() = min(width, height) * 0.09f
    val ballRadius get() = unit * 0.2f
    val gravity get() = height * 1.4f

    val sling get() = Offset(width * 0.16f, groundY - unit * 2.6f)
    private val maxPull get() = unit * 2.4f
    private val maxSpeed get() = height * 1.6f

    val wallWidth get() = unit * 1.6f
    val wallHeight get() = unit * 0.75f

    // --- World ---
    var time = 0f
        private set
    var timeLeft = RoundSeconds
        private set
    val hideouts = listOf(
        Hideout(0.45f, 0f),
        Hideout(0.80f, 0f),
        Hideout(0.62f, 0.22f),
        Hideout(0.86f, 0.40f),
        Hideout(0.48f, 0.52f),
    )
    val snowballs = mutableListOf<Snowball>()
    val baubles = mutableListOf<FlyingBauble>()
    val puffs = mutableListOf<Puff>()
    val scoreTexts = mutableListOf<ScoreText>()
    val flakes = List(60) {
        Flake(
            x = random.nextFloat(),
            y = random.nextFloat(),
            radiusDp = 0.8f + random.nextFloat() * 1.6f,
            speed = 0.03f + random.nextFloat() * 0.04f,
        )
    }

    // --- Aiming ---
    private var aimStart: Offset? = null
    private var aimCurrent = Offset.Zero
    val isAiming get() = aimStart != null

    /** Where the loaded snowball sits: pulled back from the sling while aiming. */
    val loadedBall: Offset
        get() {
            val start = aimStart ?: return sling
            val drag = aimCurrent - start
            val len = drag.getDistance()
            return if (len <= maxPull) sling + drag else sling + drag * (maxPull / len)
        }

    /** Velocity a throw would have right now, or null if not aiming far enough. */
    val aimVelocity: Offset?
        get() {
            val start = aimStart ?: return null
            val pull = start - aimCurrent
            val len = pull.getDistance()
            if (len < unit * 0.3f) return null
            val strength = min(len, maxPull) / maxPull
            return pull / len * (strength * maxSpeed)
        }

    private var elapsed = 0f
    private var spawnIn = 0f
    private var baubleIn = 0f
    private var cooldown = 0f
    private var sinceGameOver = 0f

    // --- Geometry ---
    fun Hideout.surfaceY() = groundY - level * height
    fun Hideout.x() = fx * width
    fun Hideout.wallRect() = Rect(x() - wallWidth / 2f, surfaceY() - wallHeight, x() + wallWidth / 2f, surfaceY())

    /** Snowy ledge under raised hideouts. */
    fun Hideout.ledgeRect(): Rect? = if (level == 0f) null else
        Rect(x() - wallWidth * 0.95f, surfaceY(), x() + wallWidth * 0.95f, surfaceY() + unit * 0.3f)

    /** Centre of the peeker's head for the current pop-up amount. */
    fun Hideout.headCenter(): Offset {
        val wallTop = surfaceY() - wallHeight
        val hidden = wallTop + unit * 0.7f
        val up = wallTop - unit * 0.45f
        return Offset(x(), hidden + (up - hidden) * rise)
    }

    fun resize(width: Float, height: Float) {
        this.width = width
        this.height = height
    }

    // --- Input ---
    /** Finger down. Returns true if it started/restarted the game (no aiming this gesture). */
    fun press(at: Offset): Boolean = when (phase) {
        Phase.Ready -> { start(); true }
        Phase.GameOver -> { if (sinceGameOver > 0.8f) start(); true }
        Phase.Playing -> {
            if (cooldown <= 0f) {
                aimStart = at
                aimCurrent = at
            }
            false
        }
    }

    fun aimAt(at: Offset) {
        if (aimStart != null) aimCurrent = at
    }

    fun release() {
        val v = aimVelocity
        aimStart = null
        if (phase != Phase.Playing || v == null) return
        snowballs += Snowball(sling.x, sling.y, v.x, v.y)
        cooldown = ThrowCooldown
    }

    private fun start() {
        snowballs.clear(); baubles.clear(); puffs.clear(); scoreTexts.clear()
        hideouts.forEach { it.peeker = null; it.rise = 0f; it.hitTime = -1f }
        score = 0
        elapsed = 0f
        timeLeft = RoundSeconds
        spawnIn = 0.5f
        baubleIn = 6f
        cooldown = 0f
        aimStart = null
        phase = Phase.Playing
    }

    // --- Update ---
    fun update(dt: Float) {
        if (width == 0f) return
        time += dt

        flakes.forEach { f ->
            f.y += f.speed * dt
            f.x += sin(time + f.radiusDp * 3f) * 0.008f * dt
            if (f.y > 1.02f) { f.y = -0.02f; f.x = random.nextFloat() }
        }
        puffs.forEach { it.age += dt }
        puffs.removeAll { it.age > PuffLifetime }
        scoreTexts.forEach { it.age += dt; it.y -= height * 0.06f * dt }
        scoreTexts.removeAll { it.age > ScoreTextLifetime }

        updateHideouts(dt)
        updateSnowballs(dt)

        when (phase) {
            Phase.Playing -> step(dt)
            Phase.GameOver -> sinceGameOver += dt
            Phase.Ready -> Unit
        }
        tick++
    }

    private fun step(dt: Float) {
        elapsed += dt
        cooldown = max(0f, cooldown - dt)
        timeLeft = max(0f, RoundSeconds - elapsed)

        spawnIn -= dt
        if (spawnIn <= 0f) {
            val free = hideouts.filter { it.peeker == null }
            if (free.isNotEmpty()) {
                val h = free[random.nextInt(free.size)]
                h.peeker = if (random.nextFloat() < 0.22f) Peeker.Reindeer else Peeker.Elf
                h.rise = 0f
                h.hitTime = -1f
                h.stayLeft = max(0.7f, 1.9f - elapsed / 50f) * (0.8f + random.nextFloat() * 0.4f)
            }
            spawnIn = max(0.45f, 1.1f - elapsed / 80f) * (0.7f + random.nextFloat() * 0.6f)
        }

        baubleIn -= dt
        if (baubleIn <= 0f) {
            baubles += FlyingBauble(
                x = width + unit,
                baseY = topInset + height * (0.15f + random.nextFloat() * 0.15f),
                speed = width * (0.22f + random.nextFloat() * 0.1f),
            )
            baubleIn = 7f + random.nextFloat() * 5f
        }
        baubles.forEach { it.x -= it.speed * dt; it.age += dt }
        baubles.removeAll { it.x < -unit }

        if (timeLeft <= 0f) {
            best = max(best, score)
            sinceGameOver = 0f
            aimStart = null
            phase = Phase.GameOver
        }
    }

    private fun updateHideouts(dt: Float) {
        hideouts.forEach { h ->
            if (h.peeker == null) return@forEach
            when {
                h.hitTime >= 0f -> {
                    h.hitTime += dt
                    if (h.hitTime > HitAnimSeconds) { h.peeker = null; h.rise = 0f; h.hitTime = -1f }
                }
                h.stayLeft > 0f -> {
                    h.rise = min(1f, h.rise + dt * 5f)
                    if (h.rise >= 1f && phase == Phase.Playing) h.stayLeft -= dt
                }
                else -> {
                    h.rise -= dt * 5f
                    if (h.rise <= 0f) { h.peeker = null; h.rise = 0f }
                }
            }
            if (phase != Phase.Playing && h.hitTime < 0f) h.stayLeft = 0f
        }
    }

    private fun updateSnowballs(dt: Float) {
        val r = ballRadius
        val iterator = snowballs.iterator()
        while (iterator.hasNext()) {
            val b = iterator.next()
            b.vy += gravity * dt
            b.x += b.vx * dt
            b.y += b.vy * dt

            // Golden bauble: +5
            val bauble = baubles.firstOrNull { hypot(it.x - b.x, it.y - b.y) < unit * 0.4f + r }
            if (bauble != null) {
                baubles.remove(bauble)
                iterator.remove()
                addScore(5, bauble.x, bauble.y)
                puffs += Puff(b.x, b.y)
                continue
            }

            // Elves (+1) and reindeer (-2)
            val target = hideouts.firstOrNull { h ->
                h.hittable && h.headCenter().let { hypot(it.x - b.x, it.y - b.y) < unit * 0.5f + r }
            }
            if (target != null) {
                iterator.remove()
                target.hitTime = 0f
                val c = target.headCenter()
                if (target.peeker == Peeker.Elf) addScore(1, c.x, c.y - unit * 0.6f)
                else addScore(-2, c.x, c.y - unit * 0.6f)
                puffs += Puff(b.x, b.y)
                continue
            }

            // Walls, ledges and ground stop snowballs
            val blocked = hideouts.any { h ->
                h.wallRect().contains(Offset(b.x, b.y)) || h.ledgeRect()?.contains(Offset(b.x, b.y)) == true
            }
            if (blocked || b.y + r >= groundY) {
                iterator.remove()
                puffs += Puff(b.x, min(b.y, groundY))
                continue
            }
            if (b.x > width + r || b.x < -r || b.y > height + r) iterator.remove()
        }
    }

    private fun addScore(points: Int, x: Float, y: Float) {
        if (phase == Phase.Playing) score = max(0, score + points)
        scoreTexts += ScoreText(if (points > 0) "+$points" else "$points", x, y, good = points > 0)
    }
}

package com.maek0s.saveideas.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import com.maek0s.saveideas.application.Delivery
import com.maek0s.saveideas.domain.DevelopmentStage
import com.maek0s.saveideas.domain.Idea
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** What Doblez, the mascot of the app, is doing. */
internal enum class MascotMood {
    /** Nothing has happened yet. */
    Resting,
    /** It throws the idea as a paper plane. */
    Sending,
    /** The idea is being developed. */
    Working,
    /** The changes are looked at with a magnifying glass. */
    Checking,
    /** It waits for the user to try the changes. */
    Waiting,
    /** Something is wrong or missing. */
    Worried,
    /** The idea is completed. */
    Celebrating,
}

internal fun mascotMood(idea: Idea, delivery: Delivery?): MascotMood = when {
    idea.completion != null -> MascotMood.Celebrating
    delivery == Delivery.Sending -> MascotMood.Sending
    visibleFailure(idea.unconfirmedSendAt != null, delivery) != null -> MascotMood.Worried
    idea.progress?.stage == DevelopmentStage.Checking -> MascotMood.Checking
    idea.progress?.stage == DevelopmentStage.Testing -> MascotMood.Waiting
    idea.progress != null -> MascotMood.Worried
    idea.submission != null -> MascotMood.Working
    else -> MascotMood.Resting
}

/**
 * Doblez, a note with a folded corner, acting out [mood]. It only decorates: what happens is always written next to
 * it. It stands still where the system turns animations off.
 */
@Composable
internal fun Mascot(mood: MascotMood, modifier: Modifier = Modifier) {
    val loop = rememberInfiniteTransition()
    val phase by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(2_400, easing = LinearEasing)))
    MascotFrame(mood, modifier) { phase }
}

/** Doblez without moving, for screens that are otherwise at rest: they are not drawn again and again. */
@Composable
internal fun StillMascot(modifier: Modifier = Modifier) = MascotFrame(MascotMood.Resting, modifier) { 0f }

/** [phase] is only read while drawing, so the animation does not recompose anything. */
@Composable
private fun MascotFrame(mood: MascotMood, modifier: Modifier, phase: () -> Float) {
    val colors = notebookColors
    Canvas(modifier) {
        // Drawn on a square of 100 units, centered.
        val unit = size.minDimension / 100f
        translate((size.width - 100 * unit) / 2, (size.height - 100 * unit) / 2) {
            scale(unit, unit, Offset.Zero) { doblez(mood, phase(), colors) }
        }
    }
}

/** One frame: [t] goes from 0 to 1 and starts again. */
private fun DrawScope.doblez(mood: MascotMood, t: Float, colors: NotebookColors) {
    val ink = colors.unfinished.text
    val paper = colors.unfinished.surface
    val blue = colors.development.text
    val wave = sin(t * 2 * PI).toFloat()
    val fast = sin(t * 8 * PI).toFloat()
    val hop = if (mood == MascotMood.Celebrating) -abs(sin(t * 4 * PI).toFloat()) * 9 else wave * 1.2f
    val tilt = when (mood) {
        MascotMood.Worried -> fast * 2f
        MascotMood.Checking -> wave * 4f
        else -> 0f
    }

    // The shadow stays on the floor and shrinks while it is in the air.
    val shadow = 34f + hop
    drawOval(colors.line, Offset(50 - shadow / 2, 91f), Size(shadow, 5f))

    translate(0f, hop) {
        rotate(tilt, Offset(50f, 85f)) {
            // Legs.
            line(ink, 42f, 76f, 40f, 90f - hop * 0.3f)
            line(ink, 58f, 76f, 60f, 90f - hop * 0.3f)

            // Arms: each mood puts the hands somewhere else.
            val (left, right) = when (mood) {
                MascotMood.Resting -> Offset(19f, 66f) to Offset(81f, 66f)
                MascotMood.Sending -> Offset(19f, 66f) to Offset(84f, 38f + wave * 6)
                MascotMood.Working -> Offset(36f + fast * 2, 68f) to Offset(64f - fast * 2, 68f)
                MascotMood.Checking -> Offset(19f, 66f) to Offset(75f + wave * 4, 60f)
                MascotMood.Waiting -> Offset(19f, 66f) to Offset(84f + fast * 3, 34f)
                MascotMood.Worried -> Offset(30f, 66f) to Offset(70f, 66f)
                MascotMood.Celebrating -> Offset(15f, 30f) to Offset(85f, 30f)
            }
            line(ink, 27f, 54f, left.x, left.y)
            line(ink, 73f, 54f, right.x, right.y)

            // The note, with its corner folded down.
            val note = Path().apply {
                moveTo(27f, 22f)
                lineTo(60f, 22f)
                lineTo(73f, 35f)
                lineTo(73f, 76f)
                lineTo(27f, 76f)
                close()
            }
            drawPath(note, paper)
            drawPath(note, ink, style = Outline)
            val fold = Path().apply {
                moveTo(60f, 22f)
                lineTo(60f, 35f)
                lineTo(73f, 35f)
            }
            drawPath(fold, ink, style = Outline)

            // While it works the face moves up, to be seen over the laptop.
            translate(0f, if (mood == MascotMood.Working) -8f else 0f) { face(mood, t, ink) }

            if (mood == MascotMood.Working) {
                // A laptop it types on.
                drawRoundRect(colors.panel, Offset(33f, 62f), Size(34f, 19f), CornerRadius(3f, 3f))
                drawRoundRect(ink, Offset(33f, 62f), Size(34f, 19f), CornerRadius(3f, 3f), style = Outline)
                drawCircle(blue, 2.5f, Offset(50f, 71.5f))
                line(ink, 28f, 82f, 72f, 82f)
                drawCircle(ink, 2.6f, left)
                drawCircle(ink, 2.6f, right)
            }
            if (mood == MascotMood.Checking) {
                val glass = Offset(right.x + 6, right.y - 10)
                line(blue, right.x, right.y, glass.x - 3, glass.y + 5)
                drawCircle(blue, 8f, glass, style = Outline)
            }
        }
    }

    when (mood) {
        MascotMood.Resting, MascotMood.Checking -> Unit
        MascotMood.Sending -> {
            // The plane leaves the hand and flies up and away, over and over.
            val x = 80f + t * 18
            val y = 34f - t * 26
            val plane = Path().apply {
                moveTo(x + 9, y - 6)
                lineTo(x - 7, y - 3)
                lineTo(x - 1, y)
                lineTo(x + 1, y + 6)
                close()
            }
            drawPath(plane, blue.copy(alpha = 1f - t * t))
        }
        MascotMood.Working -> for (dot in 0..2) {
            val lit = (t * 6).toInt() % 3 == dot
            drawCircle(if (lit) blue else colors.line, 2.6f, Offset(42f + dot * 8, 10f))
        }
        MascotMood.Waiting -> {
            // The box the user still has to tick.
            drawRoundRect(ink, Offset(79f, 12f + wave * 2), Size(14f, 14f), CornerRadius(3f, 3f), style = Outline)
            line(blue, 82f, 19f + wave * 2, 85f, 22f + wave * 2)
            line(blue, 85f, 22f + wave * 2, 91f, 14f + wave * 2)
        }
        MascotMood.Worried -> {
            line(colors.danger, 84f, 14f, 84f, 28f)
            drawCircle(colors.danger, 2.4f, Offset(84f, 36f))
        }
        MascotMood.Celebrating -> {
            val confetti = listOf(blue, colors.danger, ink, blue, colors.danger, ink)
            val from = listOf(12f, 26f, 40f, 62f, 76f, 90f)
            for ((index, color) in confetti.withIndex()) {
                val fall = (t * 2 + index * 0.37f) % 1f
                rotate(fall * 360, Offset(from[index], 4f + fall * 46)) {
                    drawRect(color.copy(alpha = 1f - fall), Offset(from[index] - 2, 3f + fall * 46), Size(4f, 2.5f))
                }
            }
        }
    }
}

private fun DrawScope.face(mood: MascotMood, t: Float, ink: Color) {
    val eyeY = 49f
    // It blinks once in each loop.
    val closed = t > 0.92f && t < 0.97f
    for (x in listOf(40f, 58f)) {
        when {
            mood == MascotMood.Celebrating -> {
                line(ink, x - 4, eyeY + 2, x, eyeY - 2)
                line(ink, x, eyeY - 2, x + 4, eyeY + 2)
            }
            closed -> line(ink, x - 3, eyeY, x + 3, eyeY)
            else -> drawCircle(ink, 3.4f, Offset(x, eyeY))
        }
    }
    when (mood) {
        MascotMood.Sending, MascotMood.Checking -> drawCircle(ink, 3f, Offset(49f, 60f), style = Outline)
        MascotMood.Worried -> {
            line(ink, 43f, 62f, 49f, 59f)
            line(ink, 49f, 59f, 55f, 62f)
        }
        else -> {
            val depth = if (mood == MascotMood.Celebrating) 68f else 64f
            val smile = Path().apply {
                moveTo(43f, 58f)
                quadraticTo(49f, depth, 55f, 58f)
            }
            drawPath(smile, ink, style = Outline)
        }
    }
}

private val Outline = Stroke(width = 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)

private fun DrawScope.line(color: Color, fromX: Float, fromY: Float, toX: Float, toY: Float) =
    drawLine(color, Offset(fromX, fromY), Offset(toX, toY), strokeWidth = 2.6f, cap = StrokeCap.Round)

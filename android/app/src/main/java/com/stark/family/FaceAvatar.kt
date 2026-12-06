package com.stark.family

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * M22i: a still FACE portrait (assets/faces/<id>.png, drawn from the same .glb) used wherever a live 3D view is not used
 * (lists, the floating bubble, chat header, or when auto-quality lowered the look, e.g. low battery). Costs almost nothing.
 */
object FaceArt {
    private val cache = HashMap<String, ImageBitmap?>()

    fun load(ctx: Context, id: String): ImageBitmap? = cache.getOrPut(id) {
        try {
            ctx.applicationContext.assets.open("faces/$id.png").use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
        } catch (_: Throwable) {
            null
        }
    }
}

@Composable
fun FaceAvatar(c: Character, avatarSize: Dp, active: Boolean, bmp: ImageBitmap) {
    val still = LocalStarkTheme.current.reduceMotion
    val tr = rememberInfiniteTransition(label = "face")
    val pulse by tr.animateFloat(
        initialValue = 1f, targetValue = if (active) 1.06f else 1.015f,
        animationSpec = infiniteRepeatable(tween(if (active) 450 else 2200), RepeatMode.Reverse), label = "pulse",
    )
    Image(
        bitmap = bmp, contentDescription = c.name, contentScale = ContentScale.Crop,
        modifier = Modifier.size(avatarSize).scale(if (still) 1f else pulse).clip(CircleShape).border(2.dp, c.accent, CircleShape),
    )
}

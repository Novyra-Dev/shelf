package dev.shelf.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SplashBackground = Color(0xFF0B1220)

/** Opening animation, shown once per launch on top of the app, then faded out. */
@Composable
fun SplashOverlay() {
    var show by rememberSaveable { mutableStateOf(true) }
    AnimatedVisibility(visible = show, enter = EnterTransition.None, exit = fadeOut(tween(350))) {
        SplashContent { show = false }
    }
}

@Composable
private fun SplashContent(onDone: () -> Unit) {
    val doneCb by rememberUpdatedState(onDone)
    val scale = remember { Animatable(0.7f) }
    val fade = remember { Animatable(0f) }
    val title = remember { Animatable(0f) }
    val bars = remember { List(3) { Animatable(0f) } }

    LaunchedEffect(Unit) {
        launch { fade.animateTo(1f, tween(300)) }
        launch { scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy)) }
        bars.forEachIndexed { i, a ->
            launch {
                delay(60L + 110L * i)
                a.animateTo(1f, tween(320))
            }
        }
        launch {
            delay(450)
            title.animateTo(1f, tween(300))
        }
        delay(1100)
        doneCb()
    }

    Box(
        Modifier.fillMaxSize()
            .background(SplashBackground)
            // A tap skips the animation. It also keeps the library below from receiving the tap.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { doneCb() },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(
                Modifier.size(140.dp).graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    alpha = fade.value
                },
            ) {
                // Same drawing as the launcher icon: three books on a shelf (56 x 46 units).
                val u = size.width / 56f
                val base = 42f
                val xs = listOf(4f, 20f, 36f)
                val heights = listOf(32f, 42f, 34f)
                val colors = listOf(Color(0xFF3B82F6), Color(0xFF10B981), Color(0xFFF59E0B))
                for (i in 0 until 3) {
                    val hh = heights[i] * bars[i].value
                    drawRoundRect(
                        color = colors[i],
                        topLeft = Offset(xs[i] * u, (base - hh) * u),
                        size = Size(12f * u, hh * u),
                        cornerRadius = CornerRadius(1.5f * u, 1.5f * u),
                    )
                }
                drawRoundRect(
                    color = Color(0xFFE5E7EB),
                    topLeft = Offset(0f, base * u),
                    size = Size(56f * u, 4f * u),
                    cornerRadius = CornerRadius(1.5f * u, 1.5f * u),
                )
            }
            Text(
                stringResource(R.string.app_name),
                color = Color.White,
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 24.dp).graphicsLayer { alpha = title.value },
            )
        }
        FromNovyra(
            color = Color(0xFF9CA3AF),
            strong = Color.White,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 32.dp)
                .graphicsLayer { alpha = title.value },
        )
    }
}

/** The small "From Novyra" credit used on the opening screen and at the bottom of Settings. */
@Composable
fun FromNovyra(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    strong: Color = MaterialTheme.colorScheme.onSurface,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.from_label), color = color, fontSize = 12.sp)
        Text(
            stringResource(R.string.company),
            color = strong,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 2.sp,
        )
    }
}

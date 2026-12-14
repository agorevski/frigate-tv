package com.frigatetv.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import com.frigatetv.app.R
import kotlinx.coroutines.delay

/**
 * TV-only launch artwork. The live screen connects behind the overlay during the hold and fade.
 * Phones go straight from the system splash to the interactive app.
 */
@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val alpha = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        delay(Motion.SplashHoldMs.toLong())
        alpha.animateTo(0f, tween(Motion.ExitMs))
        onFinished()
    }
    Image(
        painter = painterResource(R.drawable.splash),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        // Alpha is read in the draw phase only, so the fade never recomposes.
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha.value }
            .background(colorResource(R.color.splash_backdrop)),
    )
}

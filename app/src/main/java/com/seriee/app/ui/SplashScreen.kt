package com.seriee.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import com.seriee.app.R
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Full-screen splash shown once per cold start. The logo animation is Egi's
 * own Lottie file (assets/splash_logo.json, 1.5 s, plays once); Aya's part is
 * the layout and the "Seriee" wordmark, whose letters spring in one by one
 * under the logo. The lockup is one centred column so logo and text always
 * line up. Not clickable (no button semantics), but it does consume
 * touches so the covered UI cannot be activated blind during the splash
 * minimum (#345); the whole lockup is one "Seriee" semantics node.
 */
@Composable
fun SerieeSplash(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    // False while the library is still being read. The deliberate
    // 1.8 s minimum is untouched; only a load that outlasts the
    // safety threshold earns a visible indicator, so a slow storage
    // read never looks like a frozen splash.
    dataLoaded: Boolean = true
) {
    val p = LocalPalette.current
    val reduceMotion = LocalReduceMotion.current

    val composition by rememberLottieComposition(LottieCompositionSpec.Asset("splash_logo.json"))
    val lottieState = animateLottieCompositionAsState(
        composition = composition,
        iterations = 1,
        // Reduce Motion (#183): Egi's logo rests on its final frame instead
        // of playing; the artwork itself is untouched.
        isPlaying = !reduceMotion
    )

    val letters = remember { "Seriee".map { Animatable(0f) } }
    // The logo gets its full moment. Two guards: Lottie's state reports
    // isAtEnd before its composition has even loaded (initial iteration ==
    // iterations and progress == endProgress == 0), and on a fast first
    // install the library load finishes in a few ms — without both guards
    // the splash handed over instantly and the logo flashed past unseen.
    var minTimeElapsed by remember { mutableStateOf(false) }
    var showLoading by remember { mutableStateOf(false) }
    LaunchedEffect(dataLoaded) {
        if (dataLoaded) {
            showLoading = false
        } else {
            delay(2800)
            if (!dataLoaded) showLoading = true
        }
    }
    val loadingText = stringResource(R.string.startup_loading_library)
    LaunchedEffect(Unit) {
        launch {
            delay(500)
            if (reduceMotion) {
                letters.forEach { it.snapTo(1f) }
            } else {
                letters.forEachIndexed { i, anim ->
                    launch {
                        delay(i * 55L)
                        anim.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 420f))
                    }
                }
            }
        }
        launch {
            delay(1800)
            minTimeElapsed = true
        }
        // Safety net: never trap the user (or a test) on the splash if the
        // Lottie composition fails to load or finish.
        launch {
            delay(2800)
            onFinished()
        }
    }
    LaunchedEffect(lottieState.isAtEnd, composition, minTimeElapsed, reduceMotion) {
        if (composition != null && (lottieState.isAtEnd || reduceMotion) && minTimeElapsed) onFinished()
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Same themed backdrop as the app shell (gradient, Cyber,
        // custom background photo) so startup does not flash a
        // different surface before the first tab.
        SerieeBackground(p)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { } }
            .clearAndSetSemantics { contentDescription = if (showLoading) "Seriee. $loadingText" else "Seriee" },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        LottieAnimation(
            composition = composition,
            progress = { if (reduceMotion) 1f else lottieState.progress },
            modifier = Modifier.size(272.dp)
        )
        Spacer(Modifier.height(10.dp))
        Row {
            "Seriee".forEachIndexed { i, c ->
                val a = letters[i].value
                Text(
                    c.toString(),
                    style = TextStyle(
                        color = p.text,
                        fontSize = 40.sp,
                        fontWeight = FontWeight.ExtraBold
                    ),
                    modifier = Modifier.graphicsLayer {
                        alpha = a.coerceIn(0f, 1f)
                        scaleX = 0.5f + 0.5f * a
                        scaleY = 0.5f + 0.5f * a
                        translationY = (1f - a) * 26f
                    }
                )
            }
        }
        if (showLoading) {
            Spacer(Modifier.height(28.dp))
            SerieeLoadingRow(
                text = loadingText,
                modifier = Modifier.padding(horizontal = 32.dp)
            )
        }
    }
    }
}

/**
 * Startup load failure: shown instead of an endless splash when the
 * initial library read throws. Retry re-runs the same load; the
 * stored data is untouched either way.
 */
@Composable
fun StartupLoadError(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Box(modifier = modifier.fillMaxSize()) {
        SerieeBackground(p)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .themedLoadingSurface(p)
                    .padding(horizontal = 24.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    stringResource(R.string.startup_load_failed_title),
                    style = TextStyle(
                        color = themedLoadingForeground(p),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.startup_load_failed_desc),
                    style = TextStyle(color = themedLoadingMuted(p), fontSize = 14.sp)
                )
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = onRetry,
                    shape = themedLoadingShape(p),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (p.isMetro) p.bg else p.accent,
                        contentColor = if (p.isMetro) p.text else p.onAccent
                    )
                ) {
                    Text(stringResource(R.string.retry))
                }
            }
        }
    }
}

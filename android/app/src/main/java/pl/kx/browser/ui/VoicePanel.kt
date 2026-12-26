package pl.kx.browser.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.kx.browser.Browser
import pl.kx.browser.R
import pl.kx.browser.voice.VoiceState

const val VOICE_LABEL = "Szukaj głosem"

/** Słuchanie: kula z mikrofonem rośnie z głosem, a pod nią od razu widać rozpoznany tekst. */
@Composable
fun VoicePanel(browser: Browser, onClose: () -> Unit) {
    val state = browser.voice.session?.state ?: VoiceState.Starting
    val title = when (state) {
        VoiceState.Starting -> "Włączam mikrofon…"
        is VoiceState.Listening -> "Mów teraz"
        is VoiceState.Failed -> VOICE_LABEL
    }
    KxPanel(title, browser.isTv, onClose) { _ ->
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Orb(browser.voice.level, isActive = state is VoiceState.Listening)
            val text = when (state) {
                VoiceState.Starting -> ""
                is VoiceState.Listening -> state.text.ifEmpty { "Na przykład: pogoda na jutro albo youtube.com" }
                is VoiceState.Failed -> state.message
            }
            val isHeard = state is VoiceState.Listening && state.text.isNotEmpty()
            Text(
                text, Modifier.heightIn(min = 84.dp),
                color = if (isHeard) Kx.Text else Kx.TextMuted,
                fontSize = if (isHeard) 24.sp else 17.sp, lineHeight = if (isHeard) 31.sp else 24.sp,
                fontWeight = if (isHeard) FontWeight.SemiBold else FontWeight.Normal,
                textAlign = TextAlign.Center, maxLines = 5, overflow = TextOverflow.Ellipsis,
            )
            val hasFailed = state is VoiceState.Failed
            val focus = rememberInitialFocus(key = hasFailed)
            if (hasFailed) KxButton("Spróbuj jeszcze raz", { browser.voice.start(browser::submit) }, focus, isPrimary = true)
            else KxButton("Anuluj", onClose, focus)
        }
    }
}

@Composable
private fun Orb(level: Float, isActive: Boolean) {
    val pulse by animateFloatAsState(if (isActive) level else 0f, label = "pulse")
    Box(Modifier.padding(top = 18.dp).size(132.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(132.dp)
                .graphicsLayer {
                    val scale = 0.76f + 0.24f * pulse
                    scaleX = scale
                    scaleY = scale
                    alpha = if (isActive) 0.4f + 0.6f * pulse else 0.25f
                }
                .background(Brush.radialGradient(listOf(Kx.PurpleLight, Color(0x337C3AED))), CircleShape),
        )
        Box(
            Modifier.size(84.dp).background(Brush.verticalGradient(listOf(Color(0xFF9F67FF), Kx.Purple)), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(ImageVector.vectorResource(R.drawable.ic_mic), null, Modifier.size(38.dp), tint = Color.White)
        }
    }
}

package pl.kx.browser.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.kx.browser.R
import pl.kx.browser.engine.TorState

@Composable
fun torIcon() = ImageVector.vectorResource(R.drawable.ic_tor)

/** Krótki stan Tora, np. do wiersza w menu. */
val TorState.label: String
    get() = when (this) {
        TorState.Off, TorState.Leaving -> "Wyłączony"
        is TorState.Connecting -> "Łączę… $percent%"
        TorState.Connected -> "Włączony"
        TorState.Failed -> "Brak połączenia"
    }

private val TorState.isOn get() = this != TorState.Off && this != TorState.Leaving

@Composable
fun TorSwitch(state: TorState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(24.dp)
    FocusBox(
        onClick,
        modifier.glass(shape, GlassTone.Control).semantics { contentDescription = "Tor: ${state.label}" },
        shape = shape,
    ) {
        Row(
            Modifier.height(48.dp).padding(start = 14.dp, end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(torIcon(), null, Modifier.size(20.dp), tint = if (state.isOn) Kx.Tor else Kx.TextMuted)
            Text("Tor", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Kx.Text)
            Toggle(state.isOn)
        }
    }
}

@Composable
private fun Toggle(isOn: Boolean) {
    val track by animateColorAsState(if (isOn) Kx.TorDeep else Color(0x3DFFFFFF), label = "tor")
    val shift by animateDpAsState(if (isOn) 18.dp else 0.dp, label = "tor")
    Box(Modifier.size(44.dp, 26.dp).clip(CircleShape).background(track).padding(3.dp)) {
        Box(Modifier.offset(x = shift).size(20.dp).clip(CircleShape).background(Color.White))
    }
}

/** Co się dzieje z Torem i co z tego wynika. [waitingFor]: strona, która otworzy się po połączeniu. */
@Composable
fun TorStatus(state: TorState, waitingFor: String?, onRetry: () -> Unit) = Column(
    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    val next = if (waitingFor == null) "" else "\nPotem otworzę $waitingFor."
    val text = when (state) {
        TorState.Off -> ""
        TorState.Leaving -> "Wracam do zwykłego połączenia…$next"
        is TorState.Connecting ->
            if (state.isStuck) "Nie mogę połączyć się z siecią Tor. Próbuję dalej, ale sprawdź internet oraz datę i godzinę w urządzeniu."
            else "Łączę z siecią Tor… ${state.percent}%$next"
        TorState.Connected ->
            "Tor działa. Strony nie widzą Twojego adresu, a dostawca internetu nie widzi, co otwierasz. Karty znikną po wyłączeniu Tora."
        TorState.Failed -> "Tor przestał działać. Dopóki jest włączony, strony się nie wczytają."
    }
    Text(
        text, Modifier.widthIn(max = 680.dp), color = Kx.TextMuted, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center,
    )
    if (state is TorState.Connecting) ConnectingLine(state.percent)
    if (state == TorState.Failed) KxButton("Spróbuj ponownie", onRetry, isPrimary = true)
}

@Composable
private fun ConnectingLine(percent: Int) {
    val done by animateFloatAsState(percent.coerceAtLeast(4) / 100f, label = "tor")
    Box(Modifier.widthIn(max = 320.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(Kx.Fill)) {
        Box(Modifier.fillMaxWidth(done).height(4.dp).clip(CircleShape).background(Kx.Tor))
    }
}

package pl.kx.browser.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val RowShape = RoundedCornerShape(14.dp)

/** Klikalny element z wyraźną fioletową ramką, gdy wskazuje go pilot. */
@Composable
fun FocusBox(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    color: Color = Kx.Surface,
    focusedColor: Color = Kx.SurfaceHigh,
    shape: Shape = RowShape,
    focusedScale: Float = 1f,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val isFocused by interactions.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (isFocused) focusedScale else 1f, label = "scale")
    Box(
        modifier
            .scale(scale)
            .clip(shape)
            .background(if (isFocused) focusedColor else color)
            .border(BorderStroke(2.5.dp, if (isFocused) Kx.PurpleLight else Color.Transparent), shape)
            .combinedClickable(
                interactionSource = interactions,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onLongClick = onLongClick,
                onClick = onClick,
            ),
    ) {
        CompositionLocalProvider(LocalContentColor provides if (enabled) Kx.Text else Kx.TextMuted) { content() }
    }
}

@Composable
fun KxIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    enabled: Boolean = true,
) = FocusBox(
    onClick,
    modifier.size(size).semantics { contentDescription = label },
    enabled = enabled,
    color = Color.Transparent,
) {
    Icon(icon, null, Modifier.align(Alignment.Center).size(24.dp), tint = LocalContentColor.current)
}

@Composable
fun KxButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, isPrimary: Boolean = false) = FocusBox(
    onClick, modifier,
    color = if (isPrimary) Kx.Purple else Kx.SurfaceHigh,
    focusedColor = if (isPrimary) Kx.Purple else Kx.SurfaceHigh,
) {
    Text(
        text, Modifier.padding(horizontal = 22.dp, vertical = 13.dp).align(Alignment.Center),
        fontWeight = FontWeight.SemiBold, maxLines = 1,
    )
}

/** Wiersz listy lub menu. [value] to aktualny stan po prawej stronie, np. „Włączone”. */
@Composable
fun KxRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    isSelected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) = FocusBox(
    onClick, modifier.fillMaxWidth(), onLongClick, enabled,
    color = if (isSelected) Kx.SurfaceHigh else Color.Transparent,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(22.dp), tint = Kx.PurpleLight)
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 16.sp)
            if (!subtitle.isNullOrEmpty()) {
                Text(subtitle, color = Kx.TextMuted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (value != null) Text(value, color = Kx.PurpleLight, fontSize = 14.sp, maxLines = 1)
    }
}

/**
 * Panel nad stroną. Na telewizorze wysuwa się z prawej, na telefonie zajmuje cały ekran.
 * [content] dostaje modyfikator dla elementu, który ma być podświetlony na początku.
 */
@Composable
fun KxPanel(
    title: String,
    isTv: Boolean,
    onClose: () -> Unit,
    isWide: Boolean = false,
    actions: @Composable () -> Unit = {},
    content: @Composable (initialFocus: Modifier) -> Unit,
) = KxDialog(onClose) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
        val width = if (isTv) Modifier.widthIn(max = if (isWide) 640.dp else 400.dp) else Modifier
        Column(
            width.fillMaxSize().background(Kx.Background).safeDrawingPadding()
                .padding(horizontal = if (isTv) 20.dp else 12.dp, vertical = if (isTv) 20.dp else 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title, Modifier.weight(1f).padding(start = 8.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold,
                    color = Kx.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                actions()
                // Pilot ma Wstecz, więc krzyżyk byłby tylko dodatkowym przystankiem.
                if (!isTv) KxIconButton(Icons.Default.Close, "Zamknij", onClose)
            }
            content(rememberInitialFocus())
        }
    }
}

@Composable
fun KxDialog(onClose: () -> Unit, content: @Composable () -> Unit) = Dialog(
    onDismissRequest = onClose,
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
) {
    Box(Modifier.fillMaxSize().ignoreHeldOk()) { content() }
}

/** Ustawia podświetlenie na wybranym elemencie zaraz po pokazaniu okna. */
@Composable
fun rememberInitialFocus(key: Any? = Unit): Modifier {
    val requester = remember { FocusRequester() }
    LaunchedEffect(key) {
        // Lista mogła jeszcze nie powstać; bez podświetlenia okno dalej działa.
        runCatching { requester.requestFocus() }
    }
    return Modifier.focusRequester(requester)
}

/**
 * Menu otwiera się, gdy OK jest jeszcze wciśnięte. Bez tego powtórzenia i puszczenie tego samego
 * klawisza od razu kliknęłyby pierwszą pozycję.
 */
private fun Modifier.ignoreHeldOk(): Modifier = composed {
    var isReady by remember { mutableStateOf(false) }
    onPreviewKeyEvent { event ->
        val isOk = event.key == Key.DirectionCenter || event.key == Key.Enter
        when {
            isReady || !isOk -> false
            event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0 -> {
                isReady = true
                false
            }
            else -> {
                if (event.type == KeyEventType.KeyUp) isReady = true
                true
            }
        }
    }
}

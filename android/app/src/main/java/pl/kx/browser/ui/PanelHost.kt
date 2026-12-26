package pl.kx.browser.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

private val PanelShape = RoundedCornerShape(30.dp)
private val Margin = 14.dp

// Bez odbicia: panel otwiera przycisk, więc nic go nie „pchnęło”.
private fun <T> glide() = spring<T>(Spring.DampingRatioNoBouncy, stiffness = 420f)

/**
 * Szklany panel nad stroną. Na telewizorze wjeżdża z prawej, na telefonie wysuwa się od dołu i chodzi za palcem.
 *
 * Zostaje na ekranie, dopóki nie skończy się zamykać, a przejście z panelu do panelu podmienia tylko zawartość.
 * [isLarge] wybiera większy rozmiar, dla list i ustawień.
 */
@Composable
fun <T : Any> PanelHost(
    target: T?,
    isTv: Boolean,
    isLarge: (T) -> Boolean,
    onClose: () -> Unit,
    content: @Composable (T) -> Unit,
) {
    var last by remember { mutableStateOf<T?>(null) }
    SideEffect { if (target != null) last = target }
    val shown = target ?: last
    if (shown != null) {
        val isOpen = target != null
        val body: @Composable () -> Unit = { key(shown::class) { FadeIn { content(shown) } } }
        if (isTv) SidePanel(isOpen, isLarge(shown), onClose, onGone = { last = null }, body)
        else BottomPanel(isOpen, isLarge(shown), onClose, onGone = { last = null }, body)
    }
}

@Composable
private fun FadeIn(content: @Composable () -> Unit) {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) { alpha.animateTo(1f, glide()) }
    Box(Modifier.graphicsLayer { this.alpha = alpha.value }) { content() }
}

@Composable
private fun SidePanel(isOpen: Boolean, isLarge: Boolean, onClose: () -> Unit, onGone: () -> Unit, content: @Composable () -> Unit) =
    KxDialog(onClose) {
        val progress = remember { Animatable(0f) }
        LaunchedEffect(isOpen) {
            progress.animateTo(if (isOpen) 1f else 0f, glide())
            if (!isOpen) onGone()
        }
        val width by animateDpAsState(if (isLarge) 640.dp else 400.dp, glide(), label = "width")
        Box(
            Modifier.fillMaxSize().drawBehind { drawRect(Color.Black.copy(alpha = 0.32f * progress.value)) },
            contentAlignment = Alignment.CenterEnd,
        ) {
            Box(
                Modifier.padding(Margin).width(width).fillMaxHeight()
                    .graphicsLayer { translationX = (1f - progress.value) * (size.width + Margin.toPx()) }
                    .glass(PanelShape, GlassTone.Panel),
            ) { content() }
        }
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BottomPanel(isOpen: Boolean, isLarge: Boolean, onClose: () -> Unit, onGone: () -> Unit, content: @Composable () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(isOpen) {
        if (!isOpen) {
            sheet.hide()
            onGone()
        } else if (sheet.isVisible) {
            // Panel otwarty ponownie, zanim zdążył zjechać.
            sheet.show()
        }
    }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = sheet,
        shape = RectangleShape,
        containerColor = Color.Transparent,
        contentColor = Kx.Text,
        scrimColor = Color.Black.copy(alpha = 0.32f),
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        Column(
            Modifier.fillMaxWidth().then(if (isLarge) Modifier.fillMaxHeight(0.94f) else Modifier)
                .navigationBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp)
                .glass(PanelShape, GlassTone.Panel),
        ) {
            Box(
                Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp)
                    .size(width = 38.dp, height = 5.dp).background(Color(0x66FFFFFF), CircleShape),
            )
            content()
        }
    }
}

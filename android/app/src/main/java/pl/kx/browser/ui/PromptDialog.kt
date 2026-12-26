package pl.kx.browser.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.kx.browser.engine.UiPrompt
import java.time.LocalDate
import java.time.LocalTime

/** Pokazuje jedno okno. [remove] zdejmuje je z kolejki, zanim odpowiedź trafi dalej. */
@Composable
fun PromptDialog(prompt: UiPrompt, remove: () -> Unit) {
    fun answer(action: () -> Unit) {
        remove()
        action()
    }

    val cancel = { answer(prompt.cancel) }
    key(prompt) {
        if (prompt is UiPrompt.DateTime) {
            DateTimePicker(prompt, { answer { prompt.onPicked(it) } }, cancel)
        } else {
            KxDialog(cancel) { PromptCard(prompt, ::answer, cancel) }
        }
    }
}

@Composable
private fun PromptCard(prompt: UiPrompt, answer: (() -> Unit) -> Unit, cancel: () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, spring(Spring.DampingRatioNoBouncy, stiffness = 600f)) }
    Box(
        Modifier.fillMaxSize().drawBehind { drawRect(Color.Black.copy(alpha = 0.45f * progress.value)) }
            .safeDrawingPadding().imePadding().padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 520.dp).fillMaxWidth()
                .graphicsLayer {
                    alpha = progress.value
                    scaleX = 0.94f + 0.06f * progress.value
                    scaleY = scaleX
                }
                .glass(RoundedCornerShape(30.dp), GlassTone.Dialog).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) { PromptContent(prompt, answer, cancel) }
    }
}

@Composable
private fun PromptContent(prompt: UiPrompt, answer: (() -> Unit) -> Unit, cancel: () -> Unit) {
    Text(prompt.title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Kx.Text, maxLines = 2)
    val initialFocus = rememberInitialFocus()
    when (prompt) {
        is UiPrompt.Alert -> {
            Message(prompt.message)
            Buttons { KxButton("OK", cancel, initialFocus, isPrimary = true) }
        }
        is UiPrompt.Confirm -> {
            Message(prompt.message)
            Buttons {
                KxButton(prompt.cancelLabel, cancel)
                KxButton(prompt.confirmLabel, { answer(prompt.onConfirm) }, initialFocus, isPrimary = true)
            }
        }
        is UiPrompt.Text -> TextContent(prompt, initialFocus, { answer { prompt.onText(it) } }, cancel)
        is UiPrompt.Login -> LoginContent(prompt, initialFocus, { u, p -> answer { prompt.onLogin(u, p) } }, cancel)
        is UiPrompt.Choice -> ChoiceContent(prompt, initialFocus) { answer { prompt.onChosen(it) } }
        is UiPrompt.DateTime -> Unit
    }
}

@Composable
private fun Message(text: String) {
    if (text.isEmpty()) return
    Text(
        text, Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
        color = Kx.TextMuted, fontSize = 16.sp, lineHeight = 23.sp,
    )
}

@Composable
private fun Buttons(content: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp, Alignment.End),
) { content() }

@Composable
private fun TextContent(prompt: UiPrompt.Text, focus: Modifier, onDone: (String) -> Unit, onCancel: () -> Unit) {
    var text by remember { mutableStateOf(prompt.initial) }
    Message(prompt.message)
    OutlinedTextField(
        text, { text = it }, focus.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone(text) }),
    )
    Buttons {
        KxButton("Anuluj", onCancel)
        KxButton("OK", { onDone(text) }, isPrimary = true)
    }
}

@Composable
private fun LoginContent(
    prompt: UiPrompt.Login,
    focus: Modifier,
    onDone: (String, String) -> Unit,
    onCancel: () -> Unit,
) {
    var username by remember { mutableStateOf(prompt.username) }
    var password by remember { mutableStateOf("") }
    Message(prompt.message)
    if (!prompt.onlyPassword) {
        OutlinedTextField(
            username, { username = it }, focus.fillMaxWidth(), singleLine = true,
            label = { Text("Nazwa użytkownika") }, shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        )
    }
    OutlinedTextField(
        password, { password = it }, (if (prompt.onlyPassword) focus else Modifier).fillMaxWidth(), singleLine = true,
        label = { Text("Hasło") }, shape = RoundedCornerShape(14.dp),
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone(username, password) }),
    )
    Buttons {
        KxButton("Anuluj", onCancel)
        KxButton("Zaloguj", { onDone(username, password) }, isPrimary = true)
    }
}

@Composable
private fun ChoiceContent(prompt: UiPrompt.Choice, focus: Modifier, onChosen: (List<String>) -> Unit) {
    val selected = remember {
        mutableStateListOf<String>().apply { prompt.options.filter { it.isSelected }.mapTo(this) { it.id } }
    }
    val focusedIndex = prompt.options.indexOfFirst { it.isSelected && !it.isHeader }
        .takeIf { it >= 0 } ?: prompt.options.indexOfFirst { it.isEnabled && !it.isHeader }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState(focusedIndex.coerceAtLeast(0))
    LazyColumn(Modifier.heightIn(max = 360.dp), listState) {
        itemsIndexed(prompt.options) { index, option ->
            if (option.isHeader) {
                Text(option.label, Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp), color = Kx.TextMuted, fontSize = 13.sp)
            } else {
                val isSelected = option.id in selected
                KxRow(
                    option.label,
                    {
                        if (!prompt.isMultiple) onChosen(listOf(option.id))
                        else if (isSelected) selected.remove(option.id)
                        else selected.add(option.id)
                    },
                    if (index == focusedIndex) focus else Modifier,
                    value = if (isSelected) "✓" else null, enabled = option.isEnabled, isSelected = isSelected,
                )
            }
        }
    }
    if (prompt.isMultiple) Buttons { KxButton("Gotowe", { onChosen(selected.toList()) }, isPrimary = true) }
}

/** Systemowe okna daty i godziny: działają też z pilotem. */
@Composable
private fun DateTimePicker(prompt: UiPrompt.DateTime, onPicked: (String) -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    DisposableEffect(prompt) {
        var isDone = false
        val finish: (() -> Unit) -> Unit = { action ->
            if (!isDone) {
                isDone = true
                action()
            }
        }
        val date = runCatching { LocalDate.parse(prompt.initial.substringBefore('T')) }.getOrDefault(LocalDate.now())
        val time = runCatching { LocalTime.parse(prompt.initial.substringAfter('T')) }.getOrDefault(LocalTime.now())

        fun pickTime(prefix: String) = TimePickerDialog(context, { _, hour, minute ->
            finish { onPicked(prefix + "%02d:%02d".format(java.util.Locale.ROOT, hour, minute)) }
        }, time.hour, time.minute, true).apply { setOnDismissListener { finish(onCancel) } }

        val dialog = if (prompt.needsDate) {
            var opensTime = false
            DatePickerDialog(context, { _, year, month, day ->
                val picked = LocalDate.of(year, month + 1, day).toString()
                if (prompt.needsTime) {
                    opensTime = true
                    pickTime("${picked}T").show()
                } else {
                    finish { onPicked(picked) }
                }
            }, date.year, date.monthValue - 1, date.dayOfMonth).apply {
                setOnDismissListener { if (!opensTime) finish(onCancel) }
            }
        } else {
            pickTime("")
        }
        dialog.show()
        onDispose { dialog.dismiss() }
    }
}

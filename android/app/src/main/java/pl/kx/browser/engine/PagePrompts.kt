package pl.kx.browser.engine

import android.content.Context
import android.content.Intent
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PromptDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptResponse
import pl.kx.browser.ActivityHost
import pl.kx.browser.data.UrlInput

/** Zamienia okna, o które prosi strona, na okna aplikacji wygodne także z pilotem. */
class PagePrompts(
    private val context: Context,
    private val tab: Tab,
    private val host: () -> ActivityHost?,
    private val show: (UiPrompt) -> Unit,
    private val hide: (UiPrompt) -> Unit,
) : PromptDelegate {
    private val site get() = UrlInput.displayHost(tab.url)

    override fun onAlertPrompt(session: GeckoSession, prompt: PromptDelegate.AlertPrompt) = ask(prompt) { answer ->
        UiPrompt.Alert(site, prompt.message.orEmpty()) { answer(prompt.dismiss()) }
    }

    override fun onButtonPrompt(session: GeckoSession, prompt: PromptDelegate.ButtonPrompt) = ask(prompt) { answer ->
        UiPrompt.Confirm(
            site, prompt.message.orEmpty(), "OK",
            onConfirm = { answer(prompt.confirm(PromptDelegate.ButtonPrompt.Type.POSITIVE)) },
            cancel = { answer(prompt.confirm(PromptDelegate.ButtonPrompt.Type.NEGATIVE)) },
        )
    }

    override fun onBeforeUnloadPrompt(session: GeckoSession, prompt: PromptDelegate.BeforeUnloadPrompt) =
        ask(prompt) { answer ->
            UiPrompt.Confirm(
                site, "Opuścić tę stronę? Wpisane dane mogą przepaść.", "Opuść", "Zostań",
                onConfirm = { answer(prompt.confirm(AllowOrDeny.ALLOW)) },
                cancel = { answer(prompt.confirm(AllowOrDeny.DENY)) },
            )
        }

    override fun onRepostConfirmPrompt(session: GeckoSession, prompt: PromptDelegate.RepostConfirmPrompt) =
        ask(prompt) { answer ->
            UiPrompt.Confirm(
                site, "Odświeżenie wyśle formularz jeszcze raz (np. ponowi zakup). Wysłać?", "Wyślij ponownie",
                onConfirm = { answer(prompt.confirm(AllowOrDeny.ALLOW)) },
                cancel = { answer(prompt.confirm(AllowOrDeny.DENY)) },
            )
        }

    override fun onPopupPrompt(session: GeckoSession, prompt: PromptDelegate.PopupPrompt) = ask(prompt) { answer ->
        UiPrompt.Confirm(
            site, "Strona chce otworzyć nowe okno:\n${prompt.targetUri.orEmpty().take(200)}", "Otwórz", "Zablokuj",
            onConfirm = { answer(prompt.confirm(AllowOrDeny.ALLOW)) },
            cancel = { answer(prompt.confirm(AllowOrDeny.DENY)) },
        )
    }

    override fun onTextPrompt(session: GeckoSession, prompt: PromptDelegate.TextPrompt) = ask(prompt) { answer ->
        UiPrompt.Text(
            site, prompt.message.orEmpty(), prompt.defaultValue.orEmpty(),
            onText = { answer(prompt.confirm(it)) },
            cancel = { answer(prompt.dismiss()) },
        )
    }

    override fun onAuthPrompt(session: GeckoSession, prompt: PromptDelegate.AuthPrompt) = ask(prompt) { answer ->
        val options = prompt.authOptions
        val onlyPassword =
            options.flags and PromptDelegate.AuthPrompt.AuthOptions.Flags.ONLY_PASSWORD != 0
        UiPrompt.Login(
            // Adres pochodzi z zapytania, a nie z karty: o hasło może prosić osadzona strona.
            title = options.uri?.let(UrlInput::displayHost) ?: site,
            message = prompt.message.orEmpty(),
            username = options.username.orEmpty(),
            onlyPassword = onlyPassword,
            onLogin = { user, password ->
                answer(if (onlyPassword) prompt.confirm(password) else prompt.confirm(user, password))
            },
            cancel = { answer(prompt.dismiss()) },
        )
    }

    override fun onChoicePrompt(session: GeckoSession, prompt: PromptDelegate.ChoicePrompt) = ask(prompt) { answer ->
        UiPrompt.Choice(
            title = prompt.message?.takeIf { it.isNotBlank() } ?: "Wybierz",
            options = flatten(prompt.choices),
            isMultiple = prompt.type == PromptDelegate.ChoicePrompt.Type.MULTIPLE,
            onChosen = { ids -> answer(prompt.confirm(ids.toTypedArray())) },
            cancel = { answer(prompt.dismiss()) },
        )
    }

    private fun flatten(choices: Array<PromptDelegate.ChoicePrompt.Choice>): List<UiPrompt.Choice.Option> =
        choices.filterNot { it.separator }.flatMap { choice ->
            val children = choice.items
            val option = UiPrompt.Choice.Option(
                choice.id, choice.label, choice.selected, !choice.disabled, isHeader = children != null,
            )
            listOf(option) + children?.let(::flatten).orEmpty()
        }

    override fun onDateTimePrompt(session: GeckoSession, prompt: PromptDelegate.DateTimePrompt) =
        ask(prompt) { answer ->
            val type = prompt.type
            val initial = prompt.defaultValue.orEmpty()
            val dismiss = { answer(prompt.dismiss()) }
            when (type) {
                PromptDelegate.DateTimePrompt.Type.MONTH, PromptDelegate.DateTimePrompt.Type.WEEK -> {
                    val example = if (type == PromptDelegate.DateTimePrompt.Type.MONTH) "2027-01" else "2027-W01"
                    UiPrompt.Text(site, "Wpisz w formacie $example", initial, { answer(prompt.confirm(it)) }, dismiss)
                }
                else -> UiPrompt.DateTime(
                    site,
                    needsDate = type != PromptDelegate.DateTimePrompt.Type.TIME,
                    needsTime = type != PromptDelegate.DateTimePrompt.Type.DATE,
                    initial = initial,
                    onPicked = { answer(prompt.confirm(it)) },
                    cancel = dismiss,
                )
            }
        }

    override fun onColorPrompt(session: GeckoSession, prompt: PromptDelegate.ColorPrompt) = ask(prompt) { answer ->
        UiPrompt.Text(
            site, "Kolor w formacie #rrggbb", prompt.defaultValue.orEmpty(),
            onText = { text ->
                val valid = Regex("#[0-9a-fA-F]{6}").matches(text)
                answer(if (valid) prompt.confirm(text) else prompt.dismiss())
            },
            cancel = { answer(prompt.dismiss()) },
        )
    }

    override fun onFilePrompt(
        session: GeckoSession,
        prompt: PromptDelegate.FilePrompt,
    ): GeckoResult<PromptResponse> {
        val result = GeckoResult<PromptResponse>()
        val activity = host()
        if (activity == null || prompt.type == PromptDelegate.FilePrompt.Type.FOLDER) {
            return GeckoResult.fromValue(prompt.dismiss())
        }
        val multiple = prompt.type == PromptDelegate.FilePrompt.Type.MULTIPLE
        activity.pickFiles(prompt.mimeTypes?.toList().orEmpty(), multiple) { uris ->
            result.complete(
                when {
                    prompt.isComplete -> null
                    uris.isEmpty() -> prompt.dismiss()
                    multiple -> prompt.confirm(context, uris.toTypedArray())
                    else -> prompt.confirm(context, uris.first())
                },
            )
        }
        return result
    }

    override fun onSharePrompt(
        session: GeckoSession,
        prompt: PromptDelegate.SharePrompt,
    ): GeckoResult<PromptResponse> {
        val text = listOfNotNull(prompt.title, prompt.text, prompt.uri).joinToString("\n")
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        val started = host()?.startSafely(Intent.createChooser(intent, null)) == true
        return GeckoResult.fromValue(
            if (started) prompt.confirm(PromptDelegate.SharePrompt.Result.SUCCESS) else prompt.dismiss(),
        )
    }

    /** Pokazuje okno i pilnuje, żeby odpowiedź trafiła do strony dokładnie raz. */
    private fun ask(
        prompt: PromptDelegate.BasePrompt,
        build: (answer: (PromptResponse) -> Unit) -> UiPrompt,
    ): GeckoResult<PromptResponse> {
        val result = GeckoResult<PromptResponse>()
        val ui = build { response -> result.complete(response) }
        prompt.setDelegate(object : PromptDelegate.PromptInstanceDelegate {
            override fun onPromptDismiss(prompt: PromptDelegate.BasePrompt) = hide(ui)
        })
        show(ui)
        return result
    }
}

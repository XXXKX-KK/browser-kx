package pl.kx.browser.engine

/** Okno, na które użytkownik musi odpowiedzieć. [cancel] jest wywoływane przy zamknięciu bez odpowiedzi. */
sealed class UiPrompt {
    abstract val title: String
    abstract val cancel: () -> Unit

    data class Alert(override val title: String, val message: String, override val cancel: () -> Unit) : UiPrompt()

    data class Confirm(
        override val title: String,
        val message: String,
        val confirmLabel: String,
        val cancelLabel: String = "Anuluj",
        val onConfirm: () -> Unit,
        override val cancel: () -> Unit = {},
    ) : UiPrompt()

    data class Text(
        override val title: String,
        val message: String,
        val initial: String,
        val onText: (String) -> Unit,
        override val cancel: () -> Unit = {},
    ) : UiPrompt()

    data class Login(
        override val title: String,
        val message: String,
        val username: String,
        val onlyPassword: Boolean,
        val onLogin: (username: String, password: String) -> Unit,
        override val cancel: () -> Unit,
    ) : UiPrompt()

    data class Choice(
        override val title: String,
        val options: List<Option>,
        val isMultiple: Boolean,
        val onChosen: (ids: List<String>) -> Unit,
        override val cancel: () -> Unit,
    ) : UiPrompt() {
        data class Option(
            val id: String,
            val label: String,
            val isSelected: Boolean,
            val isEnabled: Boolean,
            val isHeader: Boolean = false,
        )
    }

    data class DateTime(
        override val title: String,
        val needsDate: Boolean,
        val needsTime: Boolean,
        val initial: String,
        val onPicked: (String) -> Unit,
        override val cancel: () -> Unit,
    ) : UiPrompt()
}

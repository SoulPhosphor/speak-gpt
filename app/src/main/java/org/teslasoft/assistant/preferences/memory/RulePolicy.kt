package org.teslasoft.assistant.preferences.memory

/** A book is a valid home even before its first model has been selected. */
internal object RulePolicy {
    private val token = Regex("""\S+""")

    fun hasThreeWords(text: CharSequence): Boolean =
        token.findAll(text).filter { word -> word.value.any { it.isLetterOrDigit() } }.take(3).count() == 3

    fun empty(hasBook: Boolean, hasModel: Boolean) = !hasBook && !hasModel

    fun matches(
        status: String, empty: Boolean,
        models: Set<String>, tags: Set<String>,
        selectedModels: Set<String>, selectedTags: Set<String>
    ): Boolean {
        if (status == "empty" && !empty || status == "active" && empty) return false
        return (selectedModels.isEmpty() || models.any { it in selectedModels }) &&
            (selectedTags.isEmpty() || tags.any { it in selectedTags })
    }
}

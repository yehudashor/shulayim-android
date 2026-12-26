package io.github.yehudashor.shulayim.model

import java.text.Normalizer
import java.util.Locale

/** Local, deterministic text operations. Captured content is always data, never instructions. */
object ReplyComposer {
    private val clipOrder = compareBy<Clip> { it.position }
        .thenBy { it.createdAt }
        .thenBy { it.id }

    private val searchOrder = compareByDescending<SearchHit> { it.clip.updatedAt }
        .thenByDescending { it.notebook.updatedAt }
        .thenBy { it.notebook.id }
        .thenBy { it.clip.position }
        .thenBy { it.clip.createdAt }
        .thenBy { it.clip.id }

    private val notebookSearchOrder = compareByDescending<Notebook> { it.updatedAt }
        .thenByDescending { it.createdAt }
        .thenBy { it.id }

    private val searchMarks = Regex("[\\p{M}\\u200B\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]")
    private val searchWhitespace = Regex("[\\s\\p{Z}]+")
    private val backtickRuns = Regex("`+")

    /**
     * Builds one reply from included clips belonging to [notebook]. A resolved clip remains
     * eligible when explicitly included. An empty selection produces an empty draft.
     *
     * The only addition inside a quotation is the Markdown blockquote prefix. Original
     * characters, whitespace, direction marks and line endings are retained. Notes and source
     * metadata have their own sections, and the identifier is explicitly a local anchor.
     */
    fun compose(notebook: Notebook, clips: List<Clip>): String {
        val selected = clips.filter { it.notebookId == notebook.id && it.included }
            .sortedWith(clipOrder)
        if (selected.isEmpty()) return ""

        return buildString {
            append("# ").append(notebook.title).append("\n\n")
            if (notebook.draftIntro.isNotBlank()) {
                append(notebook.draftIntro).append("\n\n")
            }
            selected.forEachIndexed { index, clip ->
                if (index > 0) append("\n\n")
                append("## ").append(index + 1).append(". ").append(clip.kind.label).append("\n\n")
                if (clip.sourceTitle.isNotBlank()) {
                    append("מקור: ").append(clip.sourceTitle).append('\n')
                }
                if (clip.sourceUrl.isNotBlank()) {
                    append("קישור מקור: ").append(inlineCode(clip.sourceUrl)).append('\n')
                }
                append("עוגן מקומי: ").append(inlineCode(clip.id)).append("\n\n")
                appendBlockquote(clip.quote)
                append("\n\nהתגובה שלי:\n")
                append(clip.note)
            }
        }
    }

    /**
     * Finds clips using all query terms across the original quotation, note, source, intent,
     * and notebook title/description. Search is case/diacritic insensitive; stored values and
     * returned objects are untouched. Archived, resolved and draft-excluded clips remain
     * searchable. Empty notebooks cannot produce a [SearchHit], which requires a clip.
     *
     * Results use a deterministic most-recently-edited order. This scans local content and
     * should be called off the UI thread for a large library.
     */
    fun search(snapshot: LibrarySnapshot, query: String): List<SearchHit> {
        val terms = searchTerms(query)
        if (terms.isEmpty()) return emptyList()

        val notebooks = snapshot.notebooks.associateBy { it.id }
        val notebookText = notebooks.mapValues { (_, notebook) ->
            normalizeForSearch(notebook.title + "\n" + notebook.description)
        }

        return snapshot.clips.mapNotNull { clip ->
            val notebook = notebooks[clip.notebookId] ?: return@mapNotNull null
            val collectionText = notebookText.getValue(notebook.id)
            val remainingTerms = terms.filterNot { collectionText.contains(it) }
            if (remainingTerms.isEmpty()) {
                SearchHit(clip, notebook)
            } else {
                val fields = listOf(clip.quote, clip.note, clip.sourceTitle, clip.sourceUrl, clip.kind.label)
                    .map(::normalizeForSearch)
                if (remainingTerms.all { term -> fields.any { it.contains(term) } }) {
                    SearchHit(clip, notebook)
                } else {
                    null
                }
            }
        }.sortedWith(searchOrder)
    }

    /** Searches notebook titles/descriptions, including empty and archived collections. */
    fun searchNotebooks(snapshot: LibrarySnapshot, query: String): List<Notebook> {
        val terms = searchTerms(query)
        if (terms.isEmpty()) return emptyList()
        return snapshot.notebooks.filter { notebook ->
            val text = normalizeForSearch(notebook.title + "\n" + notebook.description)
            terms.all { text.contains(it) }
        }.sortedWith(notebookSearchOrder)
    }

    private fun StringBuilder.appendBlockquote(text: String) {
        append("> ")
        var index = 0
        while (index < text.length) {
            val character = text[index]
            append(character)
            if (character == '\r') {
                if (index + 1 < text.length && text[index + 1] == '\n') {
                    append('\n')
                    index++
                }
                append("> ")
            } else if (character == '\n') {
                append("> ")
            }
            index++
        }
    }

    private fun inlineCode(value: String): String {
        val delimiter = "`".repeat((backtickRuns.findAll(value).maxOfOrNull { it.value.length } ?: 0) + 1)
        val padding = if (value.startsWith('`') || value.endsWith('`')) " " else ""
        return delimiter + padding + value + padding + delimiter
    }

    private fun normalizeForSearch(value: String): String = searchMarks
        .replace(Normalizer.normalize(value, Normalizer.Form.NFKD), "")
        .lowercase(Locale.ROOT)

    private fun searchTerms(query: String): List<String> = normalizeForSearch(query)
        .split(searchWhitespace)
        .filter { it.isNotEmpty() }
        .distinct()
}

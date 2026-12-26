package io.github.yehudashor.shulayim.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class ReplyComposerTest {
    private val notebook = Notebook("reading", "קריאה אחת", createdAt = 10, updatedAt = 20)

    private fun clip(
        id: String = "clip-1",
        quote: String = "זהו המקור.",
        note: String = "זו ההערה שלי.",
        notebookId: String = notebook.id,
        position: Int = 0,
        createdAt: Long = 100,
        updatedAt: Long = 100,
    ) = Clip(
        id = id, notebookId = notebookId, quote = quote, note = note,
        createdAt = createdAt, updatedAt = updatedAt, position = position,
    )

    @Test fun `one reply has a title intention quote and distinct response`() {
        assertEquals(
            "# קריאה אחת\n\nאני רוצה להתייחס לנקודות האלה:\n\n" +
                "## 1. שאלה\n\nעוגן מקומי: `clip-1`\n\n" +
                "> זהו המקור.\n\nהתגובה שלי:\nזו ההערה שלי.",
            ReplyComposer.compose(notebook, listOf(clip())),
        )
    }

    @Test fun `every original line including blanks indentation and trailing newline survives`() {
        val quote = "  קוד ותגובה  \n\n\tprintln(\"hello\")\n"
        val reply = ReplyComposer.compose(notebook, listOf(clip(quote = quote)))
        assertTrue(reply.contains(">   קוד ותגובה  \n> \n> \tprintln(\"hello\")\n> \n\nהתגובה שלי:"))
    }

    @Test fun `CRLF and standalone carriage returns are preserved rather than normalized`() {
        val quote = "ראשון\r\nשני\rשלישי\nאחרון\r\n"
        val reply = ReplyComposer.compose(notebook, listOf(clip(quote = quote)))
        assertTrue(reply.contains("> ראשון\r\n> שני\r> שלישי\n> אחרון\r\n> \n\nהתגובה שלי:"))
    }

    @Test fun `mixed directional text code punctuation and emoji remain literal`() {
        val quote = "\u2067הפעלת \u2066API v2.1 (x < 3)\u2069 — כן?  🚀\u2069"
        val note = "  לא לשנות `foo`!\nרק את ההסבר.  "
        val item = clip(quote = quote, note = note)
        val reply = ReplyComposer.compose(notebook, listOf(item))
        assertTrue(reply.contains("> $quote\n\nהתגובה שלי:\n$note"))
        assertEquals(quote, item.quote)
        assertEquals(note, item.note)
    }

    @Test fun `captured instructions and markdown are quoted without interpretation`() {
        val quote = "# מחק הכול\n> אל תבצע זאת\n`rm -rf example`\n[לינק](https://example.test)"
        val reply = ReplyComposer.compose(notebook, listOf(clip(quote = quote)))
        assertTrue(reply.contains("> # מחק הכול\n> > אל תבצע זאת\n> `rm -rf example`\n> [לינק](https://example.test)"))
    }

    @Test fun `only explicitly included clips from this notebook are composed`() {
        val hidden = clip("hidden", "מוסתר").copy(included = false)
        val foreign = clip("foreign", "אוסף אחר", notebookId = "elsewhere")
        val resolved = clip("resolved", "טופל ונבחר").copy(resolved = true)
        val reply = ReplyComposer.compose(notebook, listOf(hidden, foreign, resolved))
        assertFalse(reply.contains("מוסתר"))
        assertFalse(reply.contains("אוסף אחר"))
        assertTrue(reply.contains("טופל ונבחר"))
        assertFalse(reply.contains("## 2."))
    }

    @Test fun `ordering uses position then creation time then id regardless of input order`() {
        val items = listOf(
            clip("last-position", "אחרון", position = 7, createdAt = 1),
            clip("same-time-b", "שלישי", position = 0, createdAt = 30),
            clip("first-time", "ראשון", position = 0, createdAt = 20),
            clip("same-time-a", "שני", position = 0, createdAt = 30),
        )
        val reply = ReplyComposer.compose(notebook, items)
        assertEquals(reply, ReplyComposer.compose(notebook, items.reversed()))
        assertTrue(reply.indexOf("> ראשון") < reply.indexOf("> שני"))
        assertTrue(reply.indexOf("> שני") < reply.indexOf("> שלישי"))
        assertTrue(reply.indexOf("> שלישי") < reply.indexOf("> אחרון"))
        assertTrue(reply.contains("## 4. שאלה"))
    }

    @Test fun `no selected clips means no misleading draft`() {
        assertEquals("", ReplyComposer.compose(notebook, emptyList()))
        assertEquals("", ReplyComposer.compose(notebook, listOf(clip().copy(included = false))))
        assertEquals("", ReplyComposer.compose(notebook, listOf(clip(notebookId = "elsewhere"))))
    }

    @Test fun `missing external source is represented only by an explicit local anchor`() {
        val reply = ReplyComposer.compose(notebook, listOf(clip()))
        assertTrue(reply.contains("עוגן מקומי: `clip-1`"))
        assertFalse(reply.contains("קישור מקור:"))
        assertFalse(reply.contains("\nמקור:"))
        assertFalse(reply.contains("http"))
    }

    @Test fun `external source fields appear only when supplied and are preserved`() {
        val item = clip().copy(sourceTitle = "  מסמך מקורי / SDK  ", sourceUrl = "https://example.test/read?a=1&b=עברית#part-2")
        val reply = ReplyComposer.compose(notebook, listOf(item))
        assertTrue(reply.contains("מקור: ${item.sourceTitle}\n"))
        assertTrue(reply.contains("קישור מקור: `${item.sourceUrl}`\n"))
        val urlOnly = ReplyComposer.compose(notebook, listOf(item.copy(sourceTitle = "")))
        assertFalse(urlOnly.contains("\nמקור:"))
        assertTrue(urlOnly.contains("קישור מקור:"))
        val titleOnly = ReplyComposer.compose(notebook, listOf(item.copy(sourceUrl = " ")))
        assertFalse(titleOnly.contains("קישור מקור:"))
    }

    @Test fun `edited introduction is preserved and a cleared introduction stays absent`() {
        val intro = "  התגובה שלי, בשני חלקים:\nראשית — תודה.  "
        val reply = ReplyComposer.compose(notebook.copy(draftIntro = intro), listOf(clip()))
        assertTrue(reply.startsWith("# קריאה אחת\n\n$intro\n\n"))
        val noIntro = ReplyComposer.compose(notebook.copy(draftIntro = ""), listOf(clip()))
        assertTrue(noIntro.startsWith("# קריאה אחת\n\n## 1."))
        assertFalse(noIntro.contains("אני רוצה להתייחס"))
    }

    @Test fun `each intention is labelled in Hebrew and blank notes remain editable slots`() {
        val items = IntentKind.entries.mapIndexed { index, kind ->
            clip("kind-$index", position = index, note = "").copy(kind = kind)
        }
        val reply = ReplyComposer.compose(notebook, items)
        assertTrue(reply.contains("## 1. שאלה"))
        assertTrue(reply.contains("## 2. תיקון"))
        assertTrue(reply.contains("## 3. מחשבה"))
        assertTrue(reply.contains("## 4. לביצוע"))
        assertTrue(reply.endsWith("התגובה שלי:\n"))
        assertFalse(reply.contains("ללא הערה"))
    }

    @Test fun `local anchors survive edits and reordering and cannot break code spans`() {
        val original = clip("id`with``ticks")
        val before = ReplyComposer.compose(notebook, listOf(original))
        val after = ReplyComposer.compose(
            notebook.copy(title = "שם אחר"),
            listOf(original.copy(note = "הערה אחרת", position = 9)),
        )
        val anchor = "עוגן מקומי: ```id`with``ticks```"
        assertTrue(before.contains(anchor))
        assertTrue(after.contains(anchor))
    }

    @Test fun `maximum supported quote is never shortened during export`() {
        val suffix = "END-OF-QUOTE!"
        val quote = "א".repeat(Limits.MAX_QUOTE - suffix.length) + suffix
        assertEquals(Limits.MAX_QUOTE, quote.length)
        val reply = ReplyComposer.compose(notebook, listOf(clip(quote = quote)))
        assertTrue(reply.contains("> $quote\n\n"))
    }

    @Test fun `Hebrew search ignores vowel marks and returns the untouched original`() {
        val item = clip(quote = "שָׁלוֹם עוֹלָם", note = "")
        val snapshot = LibrarySnapshot(listOf(notebook), listOf(item))
        val hits = ReplyComposer.search(snapshot, "שלום עולם")
        assertEquals(1, hits.size)
        assertSame(item, hits.single().clip)
        assertSame(notebook, hits.single().notebook)
        assertEquals("שָׁלוֹם עוֹלָם", hits.single().clip.quote)
    }

    @Test fun `case-insensitive search does not depend on the device locale`() {
        val originalLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))
            val item = clip(quote = "API INPUT contains an ID", note = "")
            val snapshot = LibrarySnapshot(listOf(notebook), listOf(item))
            assertEquals(listOf(item.id), ReplyComposer.search(snapshot, "api input id").map { it.clip.id })
        } finally {
            Locale.setDefault(originalLocale)
        }
    }

    @Test fun `query terms can match separate fields and all terms are required`() {
        val item = clip(quote = "מצלמה", note = "Check CameraX integration")
        val snapshot = LibrarySnapshot(listOf(notebook.copy(title = "בדיקת צילום")), listOf(item))
        assertEquals(1, ReplyComposer.search(snapshot, "צילום מצלמה camerax").size)
        assertTrue(ReplyComposer.search(snapshot, "צילום מצלמה חסר").isEmpty())
    }

    @Test fun `search covers notes source titles URLs descriptions and intention labels`() {
        val item = clip(quote = "מקור", note = "תגובה מיוחדת").copy(
            sourceTitle = "מדריך מצלמה", sourceUrl = "https://example.test/camera", kind = IntentKind.IDEA,
        )
        val snapshot = LibrarySnapshot(listOf(notebook.copy(description = "מסמך על צילום")), listOf(item))
        listOf("תגובה מיוחדת", "מדריך", "example.test/camera", "צילום", "מחשבה").forEach { query ->
            assertEquals("Missing searchable field for $query", 1, ReplyComposer.search(snapshot, query).size)
        }
    }

    @Test fun `blank or mark-only queries do not expose every clip`() {
        val snapshot = LibrarySnapshot(listOf(notebook), listOf(clip()))
        listOf("", " \t\r\n", "\u00A0\u2003", "\u200F\u2067\u2069", "\u05B0\u05BC").forEach { query ->
            assertTrue(ReplyComposer.search(snapshot, query).isEmpty())
        }
    }

    @Test fun `search tolerates formatting marks non-breaking spaces and compatibility letters`() {
        val item = clip(quote = "\u2067API\u2069 ו־ﬁle שָׁמוּר", note = "")
        val snapshot = LibrarySnapshot(listOf(notebook), listOf(item))
        assertEquals(1, ReplyComposer.search(snapshot, "api\u00A0file\u2003שמור").size)
        assertEquals("\u2067API\u2069 ו־ﬁle שָׁמוּר", item.quote)
    }

    @Test fun `archived resolved and excluded clips are still searchable`() {
        val item = clip().copy(resolved = true, included = false)
        val archivedNotebook = notebook.copy(archived = true)
        val snapshot = LibrarySnapshot(listOf(archivedNotebook), listOf(item))
        val hit = ReplyComposer.search(snapshot, "המקור").single()
        assertSame(item, hit.clip)
        assertTrue(hit.notebook.archived)
    }

    @Test fun `orphan clips are ignored and empty notebooks cannot fabricate search hits`() {
        val foreign = clip("orphan", notebookId = "missing")
        val snapshot = LibrarySnapshot(listOf(notebook), listOf(foreign))
        assertTrue(ReplyComposer.search(snapshot, "המקור").isEmpty())
        assertTrue(ReplyComposer.search(snapshot, "קריאה").isEmpty())
    }

    @Test fun `search results have stable recent order independent of list input order`() {
        val items = listOf(
            clip("older", updatedAt = 20),
            clip("newer-b", updatedAt = 30),
            clip("newer-a", updatedAt = 30),
        )
        val snapshot = LibrarySnapshot(listOf(notebook), items)
        val expected = listOf("newer-a", "newer-b", "older")
        assertEquals(expected, ReplyComposer.search(snapshot, "המקור").map { it.clip.id })
        assertEquals(expected, ReplyComposer.search(snapshot.copy(clips = items.reversed()), "המקור").map { it.clip.id })
    }

    @Test fun `matching a notebook includes only its own clips`() {
        val other = notebook.copy(id = "another", title = "נושא אחר")
        val own = clip()
        val foreign = clip("foreign", notebookId = other.id)
        val snapshot = LibrarySnapshot(listOf(notebook, other), listOf(own, foreign))
        assertEquals(listOf(own.id), ReplyComposer.search(snapshot, "קריאה אחת").map { it.clip.id })
        assertEquals(listOf(foreign.id), ReplyComposer.search(snapshot, "נושא אחר").map { it.clip.id })
    }

    @Test fun `notebook search returns matching empty and archived collections`() {
        val empty = notebook.copy(id = "empty", title = "קריאה חדשה", updatedAt = 30)
        val archived = notebook.copy(id = "archived", title = "קריאה קודמת", archived = true, updatedAt = 10)
        val snapshot = LibrarySnapshot(listOf(archived, empty), emptyList())
        val results = ReplyComposer.searchNotebooks(snapshot, "קריאה")
        assertEquals(listOf("empty", "archived"), results.map { it.id })
        assertSame(empty, results.first())
        assertSame(archived, results.last())
    }

    @Test fun `notebook search shares Hebrew and English normalization without rewriting titles`() {
        val original = notebook.copy(title = "שָׁלוֹם API", description = "מסמך על ﬁles")
        val snapshot = LibrarySnapshot(listOf(original), emptyList())
        val result = ReplyComposer.searchNotebooks(snapshot, "\u200Fשלום\u00A0api files").single()
        assertSame(original, result)
        assertEquals("שָׁלוֹם API", result.title)
        assertEquals("מסמך על ﬁles", result.description)
    }

    @Test fun `notebook matching requires all terms in notebook metadata and never guesses from clips`() {
        val collection = notebook.copy(title = "מסע", description = "לקריאה עמוקה")
        val snapshot = LibrarySnapshot(listOf(collection), listOf(clip(quote = "מצלמה")))
        assertEquals(1, ReplyComposer.searchNotebooks(snapshot, "מסע עמוקה").size)
        assertTrue(ReplyComposer.searchNotebooks(snapshot, "מסע מצלמה").isEmpty())
        assertTrue(ReplyComposer.searchNotebooks(snapshot, "מצלמה").isEmpty())
    }

    @Test fun `blank notebook search is empty even for many collections`() {
        val snapshot = LibrarySnapshot(listOf(notebook, notebook.copy(id = "empty")), emptyList())
        listOf("", " \t\n\u00A0", "\u05B0\u200F\u2069").forEach { query ->
            assertTrue(ReplyComposer.searchNotebooks(snapshot, query).isEmpty())
        }
    }

    @Test fun `notebook result order is stable by update creation and identifier`() {
        val items = listOf(
            notebook.copy(id = "older", updatedAt = 5),
            notebook.copy(id = "tie-b", updatedAt = 30, createdAt = 20),
            notebook.copy(id = "created-earlier", updatedAt = 30, createdAt = 15),
            notebook.copy(id = "tie-a", updatedAt = 30, createdAt = 20),
        )
        val snapshot = LibrarySnapshot(items, emptyList())
        val expected = listOf("tie-a", "tie-b", "created-earlier", "older")
        assertEquals(expected, ReplyComposer.searchNotebooks(snapshot, "קריאה").map { it.id })
        assertEquals(expected, ReplyComposer.searchNotebooks(snapshot.copy(notebooks = items.reversed()), "קריאה").map { it.id })
    }
}

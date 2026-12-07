package com.f1tracker.ui.redesign.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseNotesTest {

    @Test
    fun plainLinesAreParagraphsAndListItemsAreBullets() {
        val notes = releaseNotes(
            """
            BOX BOX BOX 3.0 is a complete redesign of the app.

            - A new design on every screen.
            * Live timing from the official Formula 1 feed.
            1. Rebuilt standings pages.

            Installs over version 2 and keeps your data.
            """.trimIndent(),
        )
        assertEquals(
            listOf(
                ReleaseNote("BOX BOX BOX 3.0 is a complete redesign of the app.", NoteKind.Paragraph),
                ReleaseNote("A new design on every screen.", NoteKind.Bullet),
                ReleaseNote("Live timing from the official Formula 1 feed.", NoteKind.Bullet),
                ReleaseNote("Rebuilt standings pages.", NoteKind.Bullet),
                ReleaseNote("Installs over version 2 and keeps your data.", NoteKind.Paragraph),
            ),
            notes,
        )
    }

    @Test
    fun markdownIsRemovedAndRedundantHeadingsAreDropped() {
        val notes = releaseNotes(
            """
            ### What's New
            - Live timing via **PlanetF1** and [the docs](https://example.com)
            ### Notes
            - Version: `2.0.1`
            ### Empty
            """.trimIndent(),
        )
        assertEquals(
            listOf(
                ReleaseNote("Live timing via PlanetF1 and the docs", NoteKind.Bullet),
                ReleaseNote("Notes", NoteKind.Heading),
                ReleaseNote("Version: 2.0.1", NoteKind.Bullet),
            ),
            notes,
        )
    }

    @Test
    fun hyphenatedWordsAreNotListItems() {
        val notes = releaseNotes("Photo-led cards everywhere.")
        assertEquals(listOf(ReleaseNote("Photo-led cards everywhere.", NoteKind.Paragraph)), notes)
    }
}

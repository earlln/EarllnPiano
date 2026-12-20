package com.earlln.piano.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryTest {

    private val paths = listOf(
        "scores/꿈꾸던-어른이-되었나요/01.jpg",
        "scores/꿈꾸던-어른이-되었나요/10.jpg",
        "scores/꿈꾸던-어른이-되었나요/2.jpg",
        "scores/꿈꾸던-어른이-되었나요/meta.json",
        "scores/Right-Here-Waiting/score.pdf",
        "scores/empty-folder/meta.json",
        "scores/README.md",
    )

    private val metas = mapOf(
        "꿈꾸던-어른이-되었나요" to ScoreMeta(
            title = "꿈꾸던 어른이 되었나요?", artist = "머무르", key = "G",
            chords = listOf("G", "B7", "Em", "G/D", "C", "D6", "Bm7", "Dsus4"), tags = listOf("발라드"),
        ),
    )

    private val library = LibraryIndex.build(paths) { metas[it] }

    @Test
    fun `folders with pages become scores in natural order`() {
        assertEquals(listOf("Right-Here-Waiting", "꿈꾸던-어른이-되었나요"), library.map { it.id })
        val song = library[1]
        assertEquals(
            listOf("01.jpg", "2.jpg", "10.jpg"),
            song.pages.map { it.path.substringAfterLast('/') },
        )
        assertEquals("3쪽", song.pageLabel)
        assertEquals("PDF", library[0].pageLabel)
        assertEquals("Right-Here-Waiting", library[0].title)
    }

    @Test
    fun `search finds by text, key and chord`() {
        fun ids(q: String) = ScoreSearch.search(library, q).map { it.first.id }
        assertEquals(listOf("꿈꾸던-어른이-되었나요"), ids("머무르"))
        assertEquals(listOf("꿈꾸던-어른이-되었나요"), ids("키:G"))
        assertEquals(listOf("꿈꾸던-어른이-되었나요"), ids("B7"))
        assertEquals(listOf("꿈꾸던-어른이-되었나요"), ids("em"))
        assertEquals(emptyList<String>(), ids("키:Em"))
        assertEquals(emptyList<String>(), ids("머무르 F#"))
    }

    @Test
    fun `enharmonic and bass-less queries match`() {
        val song = library[1]
        val hit = ScoreSearch.match(song, ScoreSearch.tokens("코드:G"))
        assertNotNull(hit)
        assertTrue("G/D" in hit!!.chordHits)
        val score = Score("x", ScoreMeta(chords = listOf("Db", "A-7")), listOf(ScorePage.Image("scores/x/1.jpg")))
        assertNotNull(ScoreSearch.match(score, ScoreSearch.tokens("C#")))
        assertNotNull(ScoreSearch.match(score, ScoreSearch.tokens("Am7")))
        assertNull(ScoreSearch.match(score, ScoreSearch.tokens("Am")))
    }

    @Test
    fun `slug matches Earlln Sheet Music`() {
        assertEquals("꿈꾸던-어른이-되었나요", LibraryIndex.slug("꿈꾸던 어른이 되었나요?"))
        assertEquals(listOf("G", "Em", "C"), LibraryIndex.splitList("G, Em  C"))
    }

    @Test
    fun `chord list transposes with the key's spelling`() {
        val song = library[1]
        val down = ScoreTranspose.lines(song, -1).map { it.moved }
        assertEquals(listOf("F#", "A#7", "D#m", "F#/C#", "B", "C#6", "A#m7", "C#sus4"), down)
        assertEquals("Ab", ScoreTranspose.move("G", 1, song.keyOrNull))
        assertEquals("기타: 원래 코드 모양 그대로 카포 2프렛", ScoreTranspose.capoHint(2))
        assertNull(ScoreTranspose.capoHint(0))
    }

    @Test
    fun `keyboard chords skip what is not a chord and repeat nothing`() {
        val song = Score(
            "x",
            ScoreMeta(key = "G", chords = listOf("G", "Em7", "후렴", "G", "Am7")),
            listOf(ScorePage.Image("scores/x/1.jpg")),
        )
        assertEquals(listOf("G", "Em7", "Am7"), ScoreTranspose.keyboardChords(song, 0).map { it.moved })
        val up = ScoreTranspose.keyboardChords(song, 2)
        assertEquals(listOf("A", "F#m7", "Bm7"), up.map { it.moved })
        assertEquals("Em7", up[1].original)
        assertEquals(6, up[1].chord.root.pitchClass)
    }

    @Test
    fun `a converted score keeps its originals apart from its pages`() {
        val converted = LibraryIndex.build(
            listOf(
                "scores/song/01.jpg",
                "scores/song/02.jpg",
                "scores/song/meta.json",
                "scores/song/original/01.jpg",
                "scores/song/original/02.jpg",
                "scores/song/original/meta.json",
            ),
        ) { ScoreMeta(title = "Song", key = "F#") }
        val song = converted.single()
        assertEquals(2, song.pages.size)
        assertTrue(song.hasOriginal)
        assertEquals(listOf("scores/song/original/01.jpg", "scores/song/original/02.jpg"), song.originals.map { it.path })
        assertTrue(!library[1].hasOriginal)
    }

    @Test
    fun `a score's notes file is found beside its pages`() {
        val scores = LibraryIndex.build(
            listOf(
                "scores/a/01.jpg", "scores/a/score.musicxml", "scores/a/other.mxl",
                "scores/b/01.jpg", "scores/b/read.mxl",
                "scores/c/01.jpg", "scores/c/original/score.musicxml",
            ),
        ) { null }
        assertEquals("scores/a/score.musicxml", scores[0].notation)
        assertEquals("scores/b/read.mxl", scores[1].notation)
        assertEquals(null, scores[2].notation)
        assertTrue(!scores[2].hasNotation)
    }
}

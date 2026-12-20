package com.earlln.piano.library

/**
 * Turns the file list of a repository's `scores/` folder into the library.
 *
 * Every folder directly under `scores/` holding at least one image or PDF is a score; its
 * pages are those files in natural order (`2.jpg` before `10.jpg`), and `meta.json` beside
 * them, when present, describes it. This mirrors Earlln Sheet Music exactly so both apps
 * list the same repository the same way.
 */
object LibraryIndex {

    private val SCORE_FILE = Regex("^scores/([^/]+)/([^/]+)$")
    private val ORIGINAL_FILE = Regex("^scores/([^/]+)/original/([^/]+)$")

    /** Where a converted score keeps its pages as they were. */
    const val ORIGINAL_DIR = "original"
    private val IMAGE = Regex("\\.(jpe?g|png|webp|gif|avif)$", RegexOption.IGNORE_CASE)
    private val PDF = Regex("\\.pdf$", RegexOption.IGNORE_CASE)
    private val NOTATION = Regex("\\.(musicxml|mxl)$", RegexOption.IGNORE_CASE)

    /** The file name a score's notes are saved under, beside its pages. */
    const val NOTATION_FILE = "score.musicxml"

    fun isPage(path: String): Boolean = IMAGE.containsMatchIn(path) || PDF.containsMatchIn(path)

    fun isMeta(path: String): Boolean = path.endsWith("/meta.json") && SCORE_FILE.matches(path)

    /**
     * Builds the score list from [paths]. [metaOf] reads a folder's meta.json and returns
     * null when it has none or it cannot be read; the folder name then stands in as title.
     */
    fun build(paths: Collection<String>, metaOf: (folder: String) -> ScoreMeta?): List<Score> {
        val folders = linkedMapOf<String, MutableList<String>>()
        val originals = hashMapOf<String, MutableList<String>>()
        for (path in paths) {
            val kept = ORIGINAL_FILE.matchEntire(path)
            if (kept != null) {
                originals.getOrPut(kept.groupValues[1]) { mutableListOf() } += kept.groupValues[2]
                continue
            }
            val match = SCORE_FILE.matchEntire(path) ?: continue
            folders.getOrPut(match.groupValues[1]) { mutableListOf() } += match.groupValues[2]
        }
        return folders.keys.sortedWith(NaturalOrder).mapNotNull { folder ->
            val files = folders.getValue(folder).sortedWith(NaturalOrder)
            val pages = files.mapNotNull { name ->
                val path = "scores/$folder/$name"
                when {
                    PDF.containsMatchIn(name) -> ScorePage.Pdf(path)
                    IMAGE.containsMatchIn(name) -> ScorePage.Image(path)
                    else -> null
                }
            }
            if (pages.isEmpty()) return@mapNotNull null
            val meta = if ("meta.json" in files) metaOf(folder) else null
            val kept = originals[folder].orEmpty().sortedWith(NaturalOrder).mapNotNull { name ->
                val path = "scores/$folder/$ORIGINAL_DIR/$name"
                when {
                    PDF.containsMatchIn(name) -> ScorePage.Pdf(path)
                    IMAGE.containsMatchIn(name) -> ScorePage.Image(path)
                    else -> null
                }
            }
            val notation = (files.firstOrNull { it == NOTATION_FILE } ?: files.firstOrNull { NOTATION.containsMatchIn(it) })
                ?.let { "scores/$folder/$it" }
            Score(folder, meta ?: ScoreMeta(), pages, kept, notation)
        }
    }

    /**
     * A folder name from a title, the way Earlln Sheet Music makes one: characters a path
     * cannot hold are dropped, spaces become `-`, and it is kept to 60 characters.
     */
    fun slug(title: String): String =
        title.trim()
            .replace(Regex("[\\\\/:*?\"<>|#%]+"), "")
            .replace(Regex("\\s+"), "-")
            .take(60)

    /** Splits a typed list on spaces and commas, the way both apps read chords and tags. */
    fun splitList(text: String): List<String> =
        text.split(Regex("[\\s,]+")).map { it.trim() }.filter { it.isNotEmpty() }
}

/** Korean-aware ordering that reads runs of digits as numbers: `2` sorts before `10`. */
object NaturalOrder : Comparator<String> {
    private val collator = java.text.Collator.getInstance(java.util.Locale.KOREAN).apply {
        strength = java.text.Collator.SECONDARY
    }
    private val CHUNK = Regex("\\d+|\\D+")

    override fun compare(a: String, b: String): Int {
        val left = CHUNK.findAll(a).map { it.value }.toList()
        val right = CHUNK.findAll(b).map { it.value }.toList()
        for (i in 0 until minOf(left.size, right.size)) {
            val x = left[i]
            val y = right[i]
            val result = if (x[0].isDigit() && y[0].isDigit()) {
                val byValue = x.trimStart('0').length.compareTo(y.trimStart('0').length)
                    .takeIf { it != 0 } ?: x.trimStart('0').compareTo(y.trimStart('0'))
                byValue
            } else {
                collator.compare(x, y)
            }
            if (result != 0) return result
        }
        return left.size.compareTo(right.size)
    }
}

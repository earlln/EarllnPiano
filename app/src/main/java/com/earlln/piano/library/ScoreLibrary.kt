package com.earlln.piano.library

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** What the library screens show: the scores, and how fresh the list is. */
data class LibraryState(
    val scores: List<Score> = emptyList(),
    val connected: Boolean = false,
    val syncing: Boolean = false,
    val syncedAt: Long = 0,
    val message: String? = null,
    val isError: Boolean = false,
)

/** A file of the repository as the last sync saw it. */
private data class Entry(val sha: String, val size: Long)

/**
 * The score library: a private GitHub repository's `scores/` folder, mirrored on the device.
 *
 * Works the way Earlln Sheet Music does, on the same repository layout:
 * - a sync fetches the file tree and every `meta.json`, and drops files the remote no longer
 *   has or has changed;
 * - pages are downloaded the first time they are opened and kept, so a score once seen opens
 *   without a connection (or all of them, with [prefetchAll]);
 * - adding, editing and deleting a score are each one commit.
 *
 * Cached files are named by their git blob hash, so a changed page can never be served stale.
 */
object ScoreLibrary {

    private lateinit var appContext: Context
    private val prefs: SharedPreferences by lazy {
        appContext.getSharedPreferences("library", Context.MODE_PRIVATE)
    }
    private val root: File by lazy { File(appContext.filesDir, "library").apply { mkdirs() } }
    private val filesDir: File by lazy { File(root, "files").apply { mkdirs() } }
    private val treeFile: File by lazy { File(root, "tree.json") }

    private val lock = Mutex()
    private val _state = MutableStateFlow(LibraryState())
    val state: StateFlow<LibraryState> = _state.asStateFlow()

    /** The last tree seen: commit and every file under scores/. */
    private var commit: String? = null
    private var branch: String? = null
    private var entries: Map<String, Entry> = emptyMap()

    fun init(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        loadTree()
        _state.update { it.copy(connected = config()?.isComplete == true) }
        rebuild()
    }

    // --- settings ------------------------------------------------------------

    fun config(): RepoConfig? {
        val repo = prefs.getString("repo", null) ?: return null
        val token = prefs.getString("token", null) ?: return null
        return RepoConfig(repo, token, prefs.getString("branch", "").orEmpty())
    }

    private fun requireConfig(): RepoConfig =
        config()?.takeIf { it.isComplete }
            ?: throw SyncException(SyncException.Kind.CONFIG, "먼저 설정에서 악보 저장소를 연결해 주세요.")

    data class ConnectResult(val branch: String, val canWrite: Boolean, val isPrivate: Boolean, val initialized: Boolean)

    /**
     * Checks [config] against GitHub and saves it when it works. An empty new repository is
     * started with a README so it has a branch to commit to, as the web app does.
     */
    suspend fun connect(config: RepoConfig): ConnectResult = withContext(Dispatchers.IO) { guard {
        val cleaned = config.copy(
            // A pasted address works too: https://github.com/kim/my-sheets(.git)
            repo = invisible(config.repo)
                .removePrefix("https://").removePrefix("http://").removePrefix("www.")
                .removePrefix("github.com/").removeSuffix(".git").trim('/')
                .split('/').take(2).joinToString("/"),
            token = invisible(config.token),
            branch = config.branch.trim(),
        )
        if (!Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$").matches(cleaned.repo)) {
            throw SyncException(SyncException.Kind.CONFIG, "저장소는 \"소유자/이름\" 형식으로 넣어 주세요. (예: kim/my-sheets)")
        }
        if (!cleaned.token.all { it.code in 0x21..0x7E }) {
            throw SyncException(SyncException.Kind.CONFIG, "토큰에 영문·숫자 외의 글자가 섞여 있습니다. GitHub에서 토큰을 다시 복사해 주세요.")
        }
        val api = GitHubApi(cleaned)
        val info = api.json("/repos/${cleaned.repo}")
        val branchName = cleaned.branch.ifBlank { info.getString("default_branch") }
        val canWrite = info.optJSONObject("permissions")?.optBoolean("push") == true
        var initialized = false
        try {
            api.json("/repos/${cleaned.repo}/branches/${enc(branchName)}")
        } catch (error: SyncException) {
            val empty = info.optLong("size") == 0L
            if (!(error.kind == SyncException.Kind.ACCESS && empty && canWrite && cleaned.branch.isBlank())) throw error
            val readme = "# 내 악보\n\nEarllnPiano 앱의 악보 저장소입니다. 악보는 scores/ 폴더에 저장됩니다.\n"
            api.json(
                "/repos/${cleaned.repo}/contents/README.md",
                "PUT",
                JSONObject().put("message", "악보 저장소 시작").put("content", base64(readme.toByteArray())),
            )
            initialized = true
        }
        val previous = config()
        if (previous == null || previous.repo != cleaned.repo || previous.branch != cleaned.branch) {
            clearCache()
        }
        prefs.edit()
            .putString("repo", cleaned.repo)
            .putString("token", cleaned.token)
            .putString("branch", cleaned.branch)
            .apply()
        _state.update { it.copy(connected = true) }
        ConnectResult(branchName, canWrite, info.optBoolean("private"), initialized)
    } }

    /** Spaces, line breaks and invisible characters a paste can bring along, removed. */
    private fun invisible(text: String): String =
        text.filterNot { it.isWhitespace() || it in "\u200B\u200C\u200D\u2060\uFEFF" }

    /**
     * Runs [block], turning any failure into a [SyncException] the screens show as a message.
     * Before, an unexpected error type (a bad reply, a file error) escaped and closed the app.
     */
    private inline fun <T> guard(block: () -> T): T = try {
        block()
    } catch (error: SyncException) {
        throw error
    } catch (error: kotlinx.coroutines.CancellationException) {
        throw error
    } catch (error: java.io.IOException) {
        throw SyncException(SyncException.Kind.NETWORK, "인터넷에 연결할 수 없거나 파일을 저장하지 못했습니다.")
    } catch (error: Exception) {
        throw SyncException(
            SyncException.Kind.HTTP,
            "처리 중 오류가 났습니다 (${error.javaClass.simpleName}${error.message?.let { ": $it" }.orEmpty()})",
        )
    }

    /** Forgets the repository and every page kept on the device. */
    suspend fun disconnect() = withContext(Dispatchers.IO) {
        lock.withLock {
            prefs.edit().remove("repo").remove("token").remove("branch").apply()
            clearCache()
        }
        _state.value = LibraryState()
    }

    private fun clearCache() {
        File(appContext.filesDir, "live").deleteRecursively()
        commit = null
        branch = null
        entries = emptyMap()
        root.deleteRecursively()
        filesDir.mkdirs()
        rebuild()
    }

    // --- notes being read ----------------------------------------------------

    /**
     * Whether the score repository's note reading (its omr.yml workflow, run when pages are
     * pushed) is at work on the score [id] now: a run waiting or running for a push that
     * names it, or one started by hand. Null when it cannot be told (no repository, a token
     * without access to Actions, no network).
     */
    suspend fun readingNotes(id: String): Boolean? = withContext(Dispatchers.IO) {
        val config = config()?.takeIf { it.isComplete } ?: return@withContext null
        runCatching {
            val runs = GitHubApi(config).json("/repos/${config.repo}/actions/workflows/omr.yml/runs?per_page=10")
                .optJSONArray("workflow_runs") ?: return@runCatching false
            (0 until runs.length()).map { runs.getJSONObject(it) }.any { run ->
                run.optString("status") in setOf("queued", "in_progress", "waiting", "pending", "requested") &&
                    (
                        run.optString("event") == "workflow_dispatch" ||
                            run.optJSONObject("head_commit")?.optString("message").orEmpty().contains(id)
                        )
            }
        }.getOrNull()
    }

    // --- sync ----------------------------------------------------------------

    /** Fetches the latest list. Errors land in [state] rather than being thrown. */
    suspend fun sync(): Boolean {
        if (config()?.isComplete != true) {
            _state.update { it.copy(connected = false) }
            return false
        }
        _state.update { it.copy(syncing = true, message = null, isError = false) }
        return try {
            pull()
            _state.update { it.copy(syncing = false, message = null) }
            true
        } catch (error: SyncException) {
            _state.update { it.copy(syncing = false, message = error.message, isError = true) }
            false
        }
    }

    private suspend fun pull() = withContext(Dispatchers.IO) {
        lock.withLock { guard { pullLocked() } }
    }

    private fun pullLocked() {
        val config = requireConfig()
        val api = GitHubApi(config)
        val branchName = config.branch.ifBlank { api.json("/repos/${config.repo}").getString("default_branch") }
        val head = api.json("/repos/${config.repo}/branches/${enc(branchName)}").getJSONObject("commit")
        val headSha = head.getString("sha")
        if (headSha == commit && branchName == branch) return

        val rootTree = head.getJSONObject("commit").getJSONObject("tree").getString("sha")
        val top = api.json("/repos/${config.repo}/git/trees/$rootTree").getJSONArray("tree")
        val scoresSha = (0 until top.length()).map { top.getJSONObject(it) }
            .firstOrNull { it.getString("path") == "scores" && it.getString("type") == "tree" }
            ?.getString("sha")

        val fresh = linkedMapOf<String, Entry>()
        if (scoresSha != null) {
            val tree = api.json("/repos/${config.repo}/git/trees/$scoresSha?recursive=1").getJSONArray("tree")
            for (i in 0 until tree.length()) {
                val node = tree.getJSONObject(i)
                if (node.getString("type") != "blob") continue
                fresh["scores/" + node.getString("path")] = Entry(node.getString("sha"), node.optLong("size"))
            }
        }
        commit = headSha
        branch = branchName
        entries = fresh

        // meta.json is needed to list the scores, so it comes down with the list.
        for (path in fresh.keys.filter { LibraryIndex.isMeta(it) }) fetch(api, path)

        // Anything cached that the remote no longer has, at that version, goes.
        val keep = fresh.values.map { it.sha }.toSet()
        filesDir.listFiles()?.forEach { file -> if (file.name.substringBefore('.') !in keep) file.delete() }

        saveTree(System.currentTimeMillis())
        rebuild()
    }

    // --- files ---------------------------------------------------------------

    /** The file at [path], downloading it the first time. */
    suspend fun file(path: String): File = withContext(Dispatchers.IO) {
        cachedFile(path)?.let { return@withContext it }
        guard { fetch(GitHubApi(requireConfig()), path) }
    }

    /** The file at [path] if it is already on the device. */
    fun cachedFile(path: String): File? {
        val entry = entries[path] ?: return null
        return fileFor(path, entry).takeIf { it.exists() }
    }

    private fun fetch(api: GitHubApi, path: String): File {
        val entry = entries[path] ?: throw SyncException(SyncException.Kind.MISSING, "파일이 없습니다: $path")
        val target = fileFor(path, entry)
        if (target.exists()) return target
        val bytes = api.blob(entry.sha)
        val temp = File(target.parentFile, target.name + ".part")
        temp.writeBytes(bytes)
        temp.renameTo(target)
        return target
    }

    private fun fileFor(path: String, entry: Entry): File {
        val extension = path.substringAfterLast('.', "").lowercase().takeIf { it.length in 1..5 }
        return File(filesDir, if (extension != null) "${entry.sha}.$extension" else entry.sha)
    }

    /** Downloads every page so the whole library opens offline. */
    suspend fun prefetchAll(onProgress: (done: Int, total: Int) -> Unit): Int = withContext(Dispatchers.IO) {
        pull()
        val api = GitHubApi(requireConfig())
        val pages = entries.keys.filter { LibraryIndex.isPage(it) }
        pages.forEachIndexed { index, path ->
            guard { fetch(api, path) }
            withContext(Dispatchers.Main) { onProgress(index + 1, pages.size) }
        }
        pages.size
    }

    /** Files and bytes kept on the device. */
    fun cacheSize(): Pair<Int, Long> {
        val files = filesDir.listFiles().orEmpty().filter { !it.name.endsWith(".part") }
        return files.size to files.sumOf { it.length() }
    }

    fun hasFolder(folder: String): Boolean = entries.keys.any { it.startsWith("scores/$folder/") }

    // --- writing -------------------------------------------------------------

    /** A file to put in a score's folder. */
    class NewFile(val name: String, val bytes: ByteArray)

    /** Adds a new score. Fails when the folder already exists. */
    suspend fun addScore(folder: String, files: List<NewFile>, onProgress: (Int, Int) -> Unit): Score? =
        withContext(Dispatchers.IO) {
            lock.withLock { guard {
                pullLocked()
                if (hasFolder(folder)) {
                    throw SyncException(SyncException.Kind.EXISTS, "\"$folder\" 폴더가 이미 있습니다. 폴더 이름을 바꿔 주세요.")
                }
                writeFiles(folder, files, "악보 추가: $folder", onProgress)
            } }
            _state.value.scores.firstOrNull { it.id == folder }
        }

    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Keeps [bpm] as the tempo [folder] is played at (null: the score's own), for every
     * device, in the background: a screen that is closing need not wait. Left as it was if
     * it cannot be saved now.
     */
    fun savePlayTempo(folder: String, bpm: Int?) {
        background.launch {
            runCatching {
                val meta = _state.value.scores.firstOrNull { it.id == folder }?.meta ?: return@runCatching
                if (meta.playBpm != bpm) updateMeta(folder, meta.copy(playBpm = bpm))
            }
        }
    }

    /** Rewrites a score's meta.json. */
    suspend fun updateMeta(folder: String, meta: ScoreMeta): Score? = withContext(Dispatchers.IO) {
        lock.withLock { guard {
            pullLocked()
            if (!hasFolder(folder)) {
                throw SyncException(SyncException.Kind.MISSING, "저장소에 없는 악보입니다. (다른 기기에서 삭제되었을 수 있음)")
            }
            writeFiles(folder, listOf(NewFile("meta.json", metaJson(meta))), "악보 정보 수정: $folder", onProgress = { _, _ -> })
        } }
        _state.value.scores.firstOrNull { it.id == folder }
    }

    /**
     * Rewrites the meta.json of several scores in one commit — the save of a batch reading.
     * Scores deleted meanwhile on another device are skipped. Returns how many were saved.
     */
    suspend fun updateMetas(metas: Map<String, ScoreMeta>, onProgress: (Int, Int) -> Unit): Int =
        withContext(Dispatchers.IO) {
            lock.withLock { guard {
                pullLocked()
                val api = GitHubApi(requireConfig())
                val items = mutableListOf<JSONObject>()
                val written = mutableListOf<Pair<String, ByteArray>>()
                val wanted = metas.filterKeys { hasFolder(it) }
                wanted.entries.forEachIndexed { index, (folder, meta) ->
                    onProgress(index + 1, wanted.size)
                    val bytes = metaJson(meta)
                    val sha = api.json(
                        "/repos/${requireConfig().repo}/git/blobs",
                        "POST",
                        JSONObject().put("content", base64(bytes)).put("encoding", "base64"),
                    ).getString("sha")
                    items += blobItem("scores/$folder/meta.json", sha)
                    written += sha to bytes
                }
                if (items.isEmpty()) return@guard 0
                commitTree(api, items, "악보 정보 일괄 수정: ${items.size}곡")
                for ((sha, bytes) in written) File(filesDir, "$sha.json").writeBytes(bytes)
                pullLocked()
                items.size
            } }
        }

    /** Deletes a score from the repository: gone on every device, kept in git history. */
    suspend fun deleteScore(folder: String) = withContext(Dispatchers.IO) {
        lock.withLock { guard {
            pullLocked()
            val items = entries.keys.filter { it.startsWith("scores/$folder/") }.map { path ->
                JSONObject().put("path", path).put("mode", "100644").put("type", "blob").put("sha", JSONObject.NULL)
            }
            if (items.isEmpty()) throw SyncException(SyncException.Kind.MISSING, "이미 삭제된 악보입니다.")
            commitTree(GitHubApi(requireConfig()), items, "악보 삭제: $folder")
            pullLocked()
        } }
    }

    /**
     * Replaces a score's pages with converted ones, in one commit.
     *
     * The first time, the current pages and meta.json move into `original/` — by pointing
     * new paths at the same git blobs, so nothing is uploaded twice. Later conversions start
     * from those originals and leave them as they are, so a page is never painted over twice.
     */
    suspend fun replaceWithConverted(folder: String, pages: List<NewFile>, meta: ScoreMeta, onProgress: (Int, Int) -> Unit) =
        withContext(Dispatchers.IO) {
            lock.withLock { guard {
                pullLocked()
                if (!hasFolder(folder)) {
                    throw SyncException(SyncException.Kind.MISSING, "저장소에 없는 악보입니다. (다른 기기에서 삭제되었을 수 있음)")
                }
                val top = topLevel(folder)
                val hasOriginal = entries.keys.any { it.startsWith(originalPrefix(folder)) }
                val items = mutableListOf<JSONObject>()
                if (!hasOriginal) {
                    for (path in top) {
                        val name = path.substringAfterLast('/')
                        if (!LibraryIndex.isPage(path) && name != "meta.json") continue
                        items += blobItem(originalPrefix(folder) + name, entries.getValue(path).sha)
                    }
                }
                // Old page files go; the converted ones are written as 01.jpg, 02.jpg…
                val newNames = pages.map { "scores/$folder/${it.name}" }.toSet()
                for (path in top) {
                    if (LibraryIndex.isPage(path) && path !in newNames) items += deleteItem(path)
                }
                writeFiles(
                    folder,
                    pages + NewFile("meta.json", metaJson(meta)),
                    "악보 코드 변환: $folder (${meta.key})",
                    onProgress,
                    extra = items,
                )
            } }
        }

    /**
     * Saves a score's notes as `score.musicxml` beside its pages. Another notes file the
     * folder had (an imported `.mxl`, say) goes, so the score has one set of notes.
     */
    suspend fun saveNotation(folder: String, xml: String, message: String) = withContext(Dispatchers.IO) {
        lock.withLock { guard {
            pullLocked()
            if (!hasFolder(folder)) {
                throw SyncException(SyncException.Kind.MISSING, "저장소에 없는 악보입니다. (다른 기기에서 삭제되었을 수 있음)")
            }
            val target = "scores/$folder/${LibraryIndex.NOTATION_FILE}"
            val others = topLevel(folder).filter { it != target && isNotationFile(it) }.map { deleteItem(it) }
            writeFiles(
                folder,
                listOf(NewFile(LibraryIndex.NOTATION_FILE, xml.toByteArray(Charsets.UTF_8))),
                "$message: $folder",
                onProgress = { _, _ -> },
                extra = others,
            )
        } }
    }

    /** Takes a score's notes file away; its pages stay. */
    suspend fun deleteNotation(folder: String) = withContext(Dispatchers.IO) {
        lock.withLock { guard {
            pullLocked()
            val items = topLevel(folder).filter { isNotationFile(it) }.map { deleteItem(it) }
            if (items.isEmpty()) return@guard
            commitTree(GitHubApi(requireConfig()), items, "음표 악보 삭제: $folder")
            pullLocked()
        } }
    }

    private fun isNotationFile(path: String): Boolean =
        path.endsWith(".musicxml", ignoreCase = true) || path.endsWith(".mxl", ignoreCase = true)

    /** Puts a converted score back as it was before its first conversion. */
    suspend fun restoreOriginal(folder: String) = withContext(Dispatchers.IO) {
        lock.withLock { guard {
            pullLocked()
            val kept = entries.keys.filter { it.startsWith(originalPrefix(folder)) }
            if (kept.isEmpty()) throw SyncException(SyncException.Kind.MISSING, "보관된 원본이 없습니다.")
            val items = mutableListOf<JSONObject>()
            val restored = kept.map { "scores/$folder/" + it.removePrefix(originalPrefix(folder)) }.toSet()
            for (path in topLevel(folder)) {
                if (path !in restored && (LibraryIndex.isPage(path) || path.endsWith("/meta.json"))) items += deleteItem(path)
            }
            for (path in kept) {
                items += blobItem("scores/$folder/" + path.removePrefix(originalPrefix(folder)), entries.getValue(path).sha)
                items += deleteItem(path)
            }
            commitTree(GitHubApi(requireConfig()), items, "악보 원본으로 되돌리기: $folder")
            pullLocked()
        } }
    }

    /** What meta.json said before the score was first converted, or null if never converted. */
    suspend fun originalMeta(folder: String): ScoreMeta? {
        val path = originalPrefix(folder) + "meta.json"
        if (path !in entries) return null
        return withContext(Dispatchers.IO) {
            runCatching { parseMeta(JSONObject(file(path).readText())) }.getOrNull()
        }
    }

    /** The git blob of [path] as of the last sync; changes whenever the file does. */
    fun shaOf(path: String): String? = entries[path]?.sha

    private fun originalPrefix(folder: String) = "scores/$folder/${LibraryIndex.ORIGINAL_DIR}/"

    private fun topLevel(folder: String): List<String> =
        entries.keys.filter { it.startsWith("scores/$folder/") && it.count { c -> c == '/' } == 2 }

    private fun blobItem(path: String, sha: String) =
        JSONObject().put("path", path).put("mode", "100644").put("type", "blob").put("sha", sha)

    private fun deleteItem(path: String) =
        JSONObject().put("path", path).put("mode", "100644").put("type", "blob").put("sha", JSONObject.NULL)

    private fun writeFiles(
        folder: String,
        files: List<NewFile>,
        message: String,
        onProgress: (Int, Int) -> Unit,
        extra: List<JSONObject> = emptyList(),
    ) {
        val config = requireConfig()
        val api = GitHubApi(config)
        val items = extra.toMutableList()
        val written = mutableListOf<Pair<String, NewFile>>()
        files.forEachIndexed { index, file ->
            onProgress(index + 1, files.size)
            val blob = api.json(
                "/repos/${config.repo}/git/blobs",
                "POST",
                JSONObject().put("content", base64(file.bytes)).put("encoding", "base64"),
            )
            val path = "scores/$folder/${file.name}"
            val sha = blob.getString("sha")
            items += JSONObject().put("path", path).put("mode", "100644").put("type", "blob").put("sha", sha)
            written += sha to file
        }
        commitTree(api, items, message)
        // What was just uploaded is kept, so it is not downloaded straight back.
        for ((sha, file) in written) {
            val extension = file.name.substringAfterLast('.', "").lowercase()
            File(filesDir, if (extension.isNotEmpty()) "$sha.$extension" else sha).writeBytes(file.bytes)
        }
        pullLocked()
    }

    /** One commit on top of the branch; retried once if another device moved it meanwhile. */
    private fun commitTree(api: GitHubApi, items: List<JSONObject>, message: String) {
        val config = requireConfig()
        val branchName = branch ?: config.branch.ifBlank {
            api.json("/repos/${config.repo}").getString("default_branch")
        }
        repeat(2) { attempt ->
            val parent = api.json("/repos/${config.repo}/git/ref/heads/${enc(branchName)}")
                .getJSONObject("object").getString("sha")
            val parentTree = api.json("/repos/${config.repo}/git/commits/$parent")
                .getJSONObject("tree").getString("sha")
            val tree = api.json(
                "/repos/${config.repo}/git/trees",
                "POST",
                JSONObject().put("base_tree", parentTree).put("tree", JSONArray(items)),
            )
            val created = api.json(
                "/repos/${config.repo}/git/commits",
                "POST",
                JSONObject().put("message", message).put("tree", tree.getString("sha"))
                    .put("parents", JSONArray().put(parent)),
            )
            try {
                api.json(
                    "/repos/${config.repo}/git/refs/heads/${enc(branchName)}",
                    "PATCH",
                    JSONObject().put("sha", created.getString("sha")).put("force", false),
                )
                return
            } catch (error: SyncException) {
                if (error.status == 422 && attempt == 0) return@repeat
                throw error
            }
        }
    }

    // --- building the list ----------------------------------------------------

    private fun rebuild() {
        val scores = LibraryIndex.build(entries.keys) { folder -> readMeta("scores/$folder/meta.json") }
        _state.update {
            it.copy(
                scores = scores,
                syncedAt = prefs.getLong("syncedAt", 0),
                connected = config()?.isComplete == true,
            )
        }
    }

    private fun readMeta(path: String): ScoreMeta? {
        val file = cachedFile(path) ?: return null
        return try {
            parseMeta(JSONObject(file.readText()))
        } catch (_: Exception) {
            null
        }
    }

    fun parseMeta(json: JSONObject): ScoreMeta {
        fun list(name: String): List<String> = when (val value = json.opt(name)) {
            is JSONArray -> (0 until value.length()).map { value.optString(it) }.filter { it.isNotBlank() }
            is String -> LibraryIndex.splitList(value)
            else -> emptyList()
        }
        return ScoreMeta(
            title = json.optString("title"),
            artist = json.optString("artist"),
            key = json.optString("key"),
            chords = list("chords"),
            tags = list("tags"),
            notes = json.optString("notes"),
            playBpm = json.optInt("playBpm", 0).takeIf { it > 0 },
        )
    }

    /** meta.json exactly as the web app writes it: two-space indent, trailing newline. */
    fun metaJson(meta: ScoreMeta): ByteArray {
        val json = JSONObject()
            .put("title", meta.title)
            .put("artist", meta.artist)
            .put("key", meta.key)
            .put("chords", JSONArray(meta.chords))
            .put("tags", JSONArray(meta.tags))
            .put("notes", meta.notes)
        meta.playBpm?.let { json.put("playBpm", it) }
        return (json.toString(2) + "\n").toByteArray(Charsets.UTF_8)
    }

    // --- per-device memory -------------------------------------------------------

    private val _recent = MutableStateFlow<List<String>>(emptyList())

    /** The last five scores opened, newest first. */
    val recent: StateFlow<List<String>> get() {
        if (_recent.value.isEmpty()) _recent.value = readRecent()
        return _recent.asStateFlow()
    }

    private fun readRecent(): List<String> =
        prefs.getString("recent", null)?.let { text ->
            runCatching { JSONArray(text).let { a -> (0 until a.length()).map { a.getString(it) } } }.getOrNull()
        }.orEmpty()

    fun pushRecent(id: String) {
        val list = (listOf(id) + readRecent().filter { it != id }).take(5)
        prefs.edit().putString("recent", JSONArray(list).toString()).apply()
        _recent.value = list
    }

    /** The transposition last chosen for a score, kept per device like the web app. */
    fun shiftFor(id: String): Int = prefs.getInt("tp:$id", 0)

    fun setShift(id: String, shift: Int) {
        val normalized = Math.floorMod(shift, 12)
        prefs.edit().apply { if (normalized == 0) remove("tp:$id") else putInt("tp:$id", normalized) }.apply()
    }

    /** Whether the viewer redraws the page's chords in the transposed key. */
    var liveTranspose: Boolean
        get() = prefs.getBoolean("liveTranspose", true)
        set(value) = prefs.edit().putBoolean("liveTranspose", value).apply()

    // --- persistence ------------------------------------------------------------

    private fun saveTree(syncedAt: Long) {
        val json = JSONObject()
            .put("repo", config()?.repo)
            .put("branch", branch)
            .put("commit", commit)
        val list = JSONArray()
        for ((path, entry) in entries) {
            list.put(JSONObject().put("p", path).put("s", entry.sha).put("n", entry.size))
        }
        json.put("entries", list)
        treeFile.writeText(json.toString())
        prefs.edit().putLong("syncedAt", syncedAt).apply()
    }

    private fun loadTree() {
        val config = config() ?: return
        if (!treeFile.exists()) return
        try {
            val json = JSONObject(treeFile.readText())
            if (json.optString("repo") != config.repo) return
            commit = json.optString("commit").ifEmpty { null }
            branch = json.optString("branch").ifEmpty { null }
            val list = json.getJSONArray("entries")
            entries = (0 until list.length()).associate { index ->
                val item = list.getJSONObject(index)
                item.getString("p") to Entry(item.getString("s"), item.optLong("n"))
            }
        } catch (_: Exception) {
            entries = emptyMap()
        }
    }

    private fun base64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun enc(text: String): String = URLEncoder.encode(text, "UTF-8").replace("+", "%20")
}

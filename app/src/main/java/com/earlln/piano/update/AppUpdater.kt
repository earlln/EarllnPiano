package com.earlln.piano.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.core.content.edit
import com.earlln.piano.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Where the update stands, for the dialog and the 정보 screen. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: AppRelease) : UpdateState
    data class Downloading(val release: AppRelease, val read: Long, val total: Long) : UpdateState
    data class Ready(val release: AppRelease, val file: File) : UpdateState
    data class Failed(val message: String, val release: AppRelease?) : UpdateState
}

/**
 * Finds a newer release on GitHub, downloads its APK and hands it to the system installer.
 *
 * The releases are public, so no token is needed: the check is one unauthenticated call,
 * well inside GitHub's allowance of 60 an hour. Android never lets an app install another
 * APK silently, so the last step is always the system's own "설치" screen.
 *
 * One object for the whole app, like [com.earlln.piano.settings.KeyboardSettings]: a
 * download keeps running while the user moves between screens.
 */
object AppUpdater {

    private const val LATEST_URL = "https://api.github.com/repos/earlln/EarllnPiano/releases/latest"
    private const val PREFS = "app_update"
    private const val DIR = "updates"

    var state: UpdateState by mutableStateOf(UpdateState.Idle)
        private set

    /** Whether the update dialog is up. The state can move on while it is hidden. */
    var dialogOpen: Boolean by mutableStateOf(false)
        private set

    private lateinit var appContext: Context
    private val store: SharedPreferences
        get() = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    /** Set when the installer was blocked on "이 출처 허용"; coming back retries it. */
    private var waitingForPermission = false

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    /** Call once at startup. Clears APKs left over from updates that are now installed. */
    fun init(context: Context) {
        appContext = context.applicationContext
        val installed = AppVersion.parse(BuildConfig.VERSION_NAME) ?: return
        updatesDir().listFiles()?.forEach { file ->
            val version = AppVersion.parse(file.name.removePrefix("EarllnPiano-").substringBefore(".apk"))
            if (file.name.endsWith(".part") || version == null || version <= installed) file.delete()
        }
    }

    /** The quiet check on launch: at most every few hours, and silent when nothing is found. */
    fun checkOnLaunch() {
        if (!UpdateCheck.isDue(System.currentTimeMillis(), store.getLong("lastCheck", 0))) return
        check(manual = false)
    }

    /** Asks GitHub for the latest release. [manual] is the 정보 screen's button. */
    fun check(manual: Boolean) {
        if (job?.isActive == true) return
        if (manual) state = UpdateState.Checking
        job = scope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { fetchLatest() } }
            result.onSuccess { release ->
                store.edit { putLong("lastCheck", System.currentTimeMillis()) }
                if (release == null) {
                    state = UpdateState.UpToDate
                    return@onSuccess
                }
                val existing = finishedFile(release)
                state = if (existing != null) UpdateState.Ready(release, existing) else UpdateState.Available(release)
                val prompt = manual || UpdateCheck.shouldPrompt(
                    tag = release.tag,
                    snoozedTag = store.getString("snoozedTag", null),
                    snoozedAtMs = store.getLong("snoozedAt", 0),
                    nowMs = System.currentTimeMillis(),
                )
                if (prompt) dialogOpen = true
            }
            result.onFailure { error ->
                if (error is CancellationException) throw error
                // On launch a failed check stays quiet; it is tried again next time.
                state = if (manual) UpdateState.Failed(messageFor(error), null) else UpdateState.Idle
            }
        }
    }

    /** Shows the dialog for what is already known, e.g. from the 정보 screen. */
    fun openDialog() {
        if (state is UpdateState.Available || state is UpdateState.Downloading ||
            state is UpdateState.Ready || state is UpdateState.Failed
        ) {
            dialogOpen = true
        }
    }

    /** "나중에": hides the dialog, and keeps this version from popping up for a day. */
    fun later() {
        dialogOpen = false
        releaseOf(state)?.let { release ->
            store.edit {
                putString("snoozedTag", release.tag)
                putLong("snoozedAt", System.currentTimeMillis())
            }
        }
    }

    /** Hides the dialog while a download carries on behind it. */
    fun hide() {
        dialogOpen = false
    }

    /** Downloads the APK, then opens the installer. */
    fun download(context: Context) {
        // The download outlives the screen that started it, so hold on to the app, not it.
        val app = context.applicationContext
        val release = releaseOf(state) ?: return
        if (job?.isActive == true) return
        dialogOpen = true
        finishedFile(release)?.let { file ->
            state = UpdateState.Ready(release, file)
            install(app)
            return
        }
        state = UpdateState.Downloading(release, 0, release.apk.size)
        job = scope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { fetchApk(release) } }
            result.onSuccess { file ->
                state = UpdateState.Ready(release, file)
                dialogOpen = true
                install(app)
            }
            result.onFailure { error ->
                if (error is CancellationException) {
                    state = UpdateState.Available(release)
                    throw error
                }
                state = UpdateState.Failed(messageFor(error), release)
            }
        }
    }

    fun cancelDownload() {
        job?.cancel()
    }

    /**
     * Opens the system installer for the downloaded APK. The first time, Android asks to
     * allow installs from this app; [onResume] picks up where that left off.
     */
    fun install(context: Context) {
        val ready = state as? UpdateState.Ready ?: return
        if (!ready.file.exists()) {
            state = UpdateState.Available(ready.release)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            waitingForPermission = true
            val settings = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            )
            startSafely(context, settings)
            return
        }
        waitingForPermission = false
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", ready.file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startSafely(context, intent)
    }

    /** Back from the "이 출처 허용" screen: install straight away if it was allowed. */
    fun onResume(context: Context) {
        if (!waitingForPermission) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            return
        }
        install(context)
    }

    private fun startSafely(context: Context, intent: Intent) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (error: ActivityNotFoundException) {
            state = UpdateState.Failed("이 기기에서 설치 화면을 열 수 없습니다.", releaseOf(state))
        }
    }

    private fun fetchLatest(): AppRelease? {
        val request = Request.Builder()
            .url(LATEST_URL)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "EarllnPiano-app")
            .build()
        client.newCall(request).execute().use { response ->
            // No release published yet.
            if (response.code == 404) return null
            if (response.code == 403 || response.code == 429) {
                throw UpdateException("GitHub 요청 한도를 넘었습니다. 잠시 후 다시 시도하세요.")
            }
            if (!response.isSuccessful) throw UpdateException("업데이트 정보를 받지 못했습니다 (오류 ${response.code}).")
            val json = JSONObject(response.body?.string().orEmpty())
            val assets = json.optJSONArray("assets")
            val list = (0 until (assets?.length() ?: 0)).map { i ->
                val asset = assets!!.getJSONObject(i)
                ReleaseAsset(
                    name = asset.optString("name"),
                    url = asset.optString("browser_download_url"),
                    size = asset.optLong("size"),
                )
            }
            return UpdateCheck.pick(
                current = BuildConfig.VERSION_NAME,
                tag = json.optString("tag_name"),
                draft = json.optBoolean("draft"),
                prerelease = json.optBoolean("prerelease"),
                notes = json.optString("body").takeUnless { it == "null" }.orEmpty(),
                assets = list,
            )
        }
    }

    private suspend fun fetchApk(release: AppRelease): File {
        val dir = updatesDir().apply { mkdirs() }
        val target = File(dir, fileName(release))
        val part = File(dir, target.name + ".part")
        val request = Request.Builder()
            .url(release.apk.url)
            .header("User-Agent", "EarllnPiano-app")
            .build()
        val total = release.apk.size
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw UpdateException("파일을 받지 못했습니다 (오류 ${response.code}).")
                val body = response.body ?: throw UpdateException("파일을 받지 못했습니다.")
                body.byteStream().use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var read = 0L
                        var shown = 0L
                        while (true) {
                            kotlin.coroutines.coroutineContext.ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            read += n
                            // Redraw about every 1%, not for every 64 KB.
                            if (read - shown >= total / 100 || read == total) {
                                shown = read
                                val now = read
                                withContext(Dispatchers.Main) {
                                    state = UpdateState.Downloading(release, now, total)
                                }
                            }
                        }
                    }
                }
            }
            if (part.length() != total) throw UpdateException("파일이 덜 받아졌습니다. 다시 시도해 주세요.")
            checkArchive(part, release)
            if (target.exists()) target.delete()
            if (!part.renameTo(target)) throw UpdateException("받은 파일을 저장하지 못했습니다.")
            return target
        } catch (error: Throwable) {
            part.delete()
            throw error
        }
    }

    /** Refuses a file that is not this app at the version that was offered. */
    private fun checkArchive(file: File, release: AppRelease) {
        @Suppress("DEPRECATION")
        val info = appContext.packageManager.getPackageArchiveInfo(file.path, 0)
            ?: throw UpdateException("받은 파일이 올바른 설치 파일이 아닙니다.")
        if (info.packageName != appContext.packageName) {
            throw UpdateException("받은 파일이 이 앱의 설치 파일이 아닙니다.")
        }
        val version = info.versionName?.let { AppVersion.parse(it) }
        if (version != null && version.compareTo(release.version) != 0) {
            throw UpdateException("받은 파일의 버전(${info.versionName})이 ${release.version}과 다릅니다.")
        }
    }

    /** The APK from an earlier, finished download of [release], if it is still there. */
    private fun finishedFile(release: AppRelease): File? =
        File(updatesDir(), fileName(release)).takeIf { it.exists() && it.length() == release.apk.size }

    private fun fileName(release: AppRelease) = "EarllnPiano-${release.version}.apk"

    private fun updatesDir() = File(appContext.cacheDir, DIR)

    private fun releaseOf(state: UpdateState): AppRelease? = when (state) {
        is UpdateState.Available -> state.release
        is UpdateState.Downloading -> state.release
        is UpdateState.Ready -> state.release
        is UpdateState.Failed -> state.release
        else -> null
    }

    private fun messageFor(error: Throwable): String = when (error) {
        is UpdateException -> error.message.orEmpty()
        is IOException -> "인터넷에 연결할 수 없습니다."
        else -> "업데이트 중 오류가 났습니다: ${error.message ?: error.javaClass.simpleName}"
    }

    private class UpdateException(message: String) : Exception(message)
}

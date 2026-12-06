package com.example.mone

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import android.os.Environment
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import dev.ffmpegkit_maintained.ytdlp.YtDlp
import dev.ffmpegkit_maintained.ytdlp.YtDlpRequest
import dev.ffmpegkit_maintained.ytdlp.YtDlpResponse
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** Result of a download attempt. */
sealed class Outcome {
    data class Ok(val file: File, val note: String = "") : Outcome()
    data class Err(val message: String) : Outcome()
    object Cancelled : Outcome()
}

/** What the user chose to download. */
enum class DownloadFormat(@StringRes val label: Int) {
    BEST(R.string.format_best),
    P1080(R.string.format_1080),
    P720(R.string.format_720),
    AUDIO(R.string.format_audio);

    /** Height filter; `<=?` keeps formats whose height the site doesn't report. */
    private val cap: String
        get() = when (this) {
            P1080 -> "[height<=?1080]"
            P720 -> "[height<=?720]"
            else -> ""
        }

    /** yt-dlp single-file selector (video modes). Prefers mp4: some sites rank formats Android can't play (e.g. Theora .ogv) first. */
    val single: String
        get() = if (this == AUDIO) "ba/bestaudio/best" else "b$cap[ext=mp4]/b$cap/bv*$cap"

    /** yt-dlp video selector for the separate-streams path. Prefers H.264, which every phone plays in hardware. */
    val video: String
        get() = "bv*$cap[vcodec^=avc]/bv*$cap[ext=mp4]/bv*$cap"
}

/**
 * Pure download logic (no UI, no notifications) — runs SYNCHRONOUSLY on the caller's
 * thread and returns an [Outcome]. Notifications, history and gallery-scan are the
 * caller's job (see DownloadService). Cancellation is cooperative: [cancelled] is
 * polled between steps and cancels the underlying Future. The library has no hard
 * process-kill, so an in-flight transfer may run to completion in the background,
 * but its files are deleted and never published.
 */
object Downloader {

    fun downloadDir(): File = File(Environment.getExternalStorageDirectory(), "Mone")

    /** Cookies stored in internal (app-private) storage — not readable by other apps. */
    fun cookiesFile(context: Context): File = File(context.filesDir, "cookies.txt")

    /** Android 11+: "All files access". Android 7–10: the runtime write permission (+ legacy storage on 10). */
    fun hasStorageAccess(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }

    private val jobSeq = AtomicInteger()

    fun run(
        context: Context,
        link: String,
        format: DownloadFormat,
        cancelled: AtomicBoolean,
        onProgress: (percent: Int, line: String) -> Unit,
        trimStartSec: Int = -1,
        trimEndSec: Int = -1,
        onTitle: (String) -> Unit = {},
    ): Outcome {
        val appContext = context.applicationContext
        if (!hasStorageAccess(appContext)) {
            return Outcome.Err(
                appContext.getString(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) R.string.err_need_all_files else R.string.err_need_storage,
                ),
            )
        }

        fun str(@StringRes id: Int) = appContext.getString(id)
        val outDir = downloadDir().apply { mkdirs() }
        val url = resolveInstagramShare(link)

        // Direct image links: just fetch them over HTTP (yt-dlp is for video).
        // Android blocks cleartext HTTP from Java, so http:// image links go over https.
        if (looksLikeImage(url) && format != DownloadFormat.AUDIO) {
            return downloadImage(appContext, url.replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://"), outDir, onProgress)
        }

        val cookies = cookiesFile(appContext)
        fun err(r: YtDlpResponse?) = Outcome.Err(errorMessage(appContext, r?.errorOutput.orEmpty(), cookies.exists()))
        var useCookies = cookies.exists()
        fun common(req: YtDlpRequest): YtDlpRequest {
            if (useCookies) req.addOption("--cookies", cookies.absolutePath)
            return req.addOption("--no-playlist")
        }

        // Unique per job: two jobs can start in the same millisecond, and each deletes its own dir when done.
        val jobDir = File(outDir, ".mone_job_${System.currentTimeMillis()}_${jobSeq.incrementAndGet()}").apply { mkdirs() }

        // Each yt-dlp run writes "<prefix>_<title>.<ext>" so runs never pick up each other's files.
        // The title is only known once yt-dlp names its file ("v_<title>.mp4.part"); report it once.
        var titled = false
        fun reportTitle(prefix: String) {
            if (titled) return
            val f = jobDir.listFiles { f -> f.name.startsWith("${prefix}_") }?.firstOrNull() ?: return
            val title = f.name.substringBefore(".part").substringBefore(".ytdl").substringBeforeLast('.').substringAfter('_')
            if (title.isNotBlank()) {
                titled = true
                onTitle(title)
            }
        }

        // [from]..[to]: the slice of the overall progress bar this run fills, so it doesn't restart at 0.
        fun ytdlp(prefix: String, selector: String, from: Int = 0, to: Int = 100): YtDlpResponse? {
            fun once() = runYtdlp(
                common(
                    YtDlpRequest(url)
                        .setOutputTemplate("${jobDir.absolutePath}/${prefix}_%(title).80s.%(ext)s")
                        .addOption("-f", selector),
                ),
                cancelled,
            ) { p, line ->
                reportTitle(prefix)
                onProgress(if (p > 0) from + p * (to - from) / 100 else from, line)
            }
            val r = once()
            // Without impersonation, yt-dlp's logged-in Instagram API call can fail (HTTP 400) on
            // posts the logged-out route serves fine, so retry once without the login (and keep it off).
            if (useCookies && r != null && !cancelled.get() && instagramFailed(r.errorOutput.orEmpty())) {
                useCookies = false
                return once()
            }
            return r
        }

        fun output(prefix: String): File? = jobDir.listFiles { f ->
            f.name.startsWith("${prefix}_") && f.extension !in setOf("part", "ytdl") && f.length() > 0
        }?.maxByOrNull { it.lastModified() }

        // "v_My clip.mp4" -> "My clip"
        fun baseName(f: File) = f.nameWithoutExtension.substringAfter('_').ifBlank { "mone_${System.currentTimeMillis()}" }

        var note = ""

        // Cut the given file to [trimStartSec, trimEndSec] with a stream-copy (no re-encode).
        fun trimmed(file: File): File {
            if (trimStartSec < 0 && trimEndSec < 0) return file
            onProgress(-1, str(R.string.progress_trimming))
            val start = if (trimStartSec > 0) trimStartSec else 0
            val out = File(jobDir, "clip.${file.extension}")
            // Argument array (not a parsed string) so paths with spaces/special chars are safe.
            val args = mutableListOf("-y")
            if (start > 0) { args.add("-ss"); args.add(start.toString()) }
            args.add("-i"); args.add(file.absolutePath)
            if (trimEndSec > start) { args.add("-t"); args.add((trimEndSec - start).toString()) }
            args.add("-c"); args.add("copy"); args.add(out.absolutePath)
            val ok = runCatching { ReturnCode.isSuccess(FFmpegKit.executeWithArguments(args.toTypedArray()).returnCode) }
                .getOrDefault(false)
            if (ok && out.exists() && out.length() > 0) return out
            note = str(R.string.note_trim_failed)
            return file
        }

        fun publish(file: File, base: String): Outcome.Ok {
            var dest = File(outDir, "$base.${file.extension}")
            var i = 1
            while (dest.exists()) {
                dest = File(outDir, "$base ($i).${file.extension}")
                i++
            }
            if (!file.renameTo(dest)) file.copyTo(dest, overwrite = false)
            return Outcome.Ok(dest, note)
        }

        try {
            YtDlp.init(appContext)
            if (cancelled.get()) return Outcome.Cancelled

            // Audio-only: prefer an m4a stream directly (no transcode). If the source only
            // offers Opus/webm, transcode to m4a (AAC) — the free ffmpeg has that encoder.
            if (format == DownloadFormat.AUDIO) {
                onProgress(0, str(R.string.progress_audio))
                val ra = ytdlp("a", "ba[ext=m4a]/ba/bestaudio/best")
                if (cancelled.get()) return Outcome.Cancelled
                val raw = output("a") ?: return err(ra)
                val name = baseName(raw)
                val aFile = trimmed(raw)
                // Already m4a/mp4 (AAC) → publish as-is, no re-encode.
                if (aFile.extension.lowercase() in setOf("m4a", "mp4", "aac")) return publish(aFile, name)
                onProgress(-1, str(R.string.progress_converting))
                val m4a = File(jobDir, "converted.m4a")
                val ok = runCatching {
                    ReturnCode.isSuccess(
                        FFmpegKit.executeWithArguments(
                            arrayOf("-y", "-i", aFile.absolutePath, "-vn", "-c:a", "aac", "-b:a", "192k", m4a.absolutePath),
                        ).returnCode,
                    )
                }.getOrDefault(false)
                // Last resort: keep the raw audio.
                return publish(if (ok && m4a.exists() && m4a.length() > 0) m4a else aFile, name)
            }

            // 1) Best video + best audio as separate streams, muxed. Tried first because the best
            //    *single* file is often far worse (YouTube's is 360p). Audio goes first: it is small
            //    and tells us quickly whether the site has separate streams at all.
            onProgress(0, str(R.string.progress_audio))
            val ra = ytdlp("a", "ba[ext=m4a]/ba", 0, 10) // audio is usually ~10% of the bytes
            if (cancelled.get()) return Outcome.Cancelled
            val aFile = output("a")
            if (aFile == null) {
                // Network, login, private post…: a single-file attempt would fail the same way.
                if (!formatMissing(ra)) return err(ra)
            } else {
                onProgress(10, str(R.string.progress_video))
                val rv = ytdlp("v", format.video, 10, 100)
                if (cancelled.get()) return Outcome.Cancelled
                val vFile = output("v")
                if (vFile != null) {
                    onProgress(-1, str(R.string.progress_merging))
                    val out = File(jobDir, "merged.mp4")
                    // Stream copy (no re-encode). Explicit maps: the "video" may itself carry audio.
                    val ok = runCatching {
                        ReturnCode.isSuccess(
                            FFmpegKit.executeWithArguments(
                                arrayOf(
                                    "-y", "-i", vFile.absolutePath, "-i", aFile.absolutePath,
                                    "-map", "0:v:0", "-map", "1:a:0", "-c", "copy", out.absolutePath,
                                ),
                            ).returnCode,
                        )
                    }.getOrDefault(false) // no ffmpeg for this CPU (x86 emulator): fall back to a single file
                    if (cancelled.get()) return Outcome.Cancelled
                    if (ok && out.exists() && out.length() > 0) return publish(trimmed(out), baseName(vFile))
                } else if (!formatMissing(rv)) {
                    return err(rv)
                }
            }

            // 2) Best single file that already has audio + video (or video only, e.g. silent GIF posts).
            onProgress(0, str(R.string.progress_video))
            val r1 = ytdlp("s", format.single)
            if (cancelled.get()) return Outcome.Cancelled
            val file = output("s") ?: return err(r1)
            return publish(trimmed(file), baseName(file))
        } catch (e: Throwable) { // Throwable: a missing ffmpeg native lib throws an Error, not an Exception
            return if (cancelled.get()) Outcome.Cancelled else Outcome.Err(appContext.getString(R.string.err_unexpected, e.message.orEmpty()))
        } finally {
            jobDir.deleteRecursively()
            // The library can't kill yt-dlp: a cancelled run may recreate the dir and write a few
            // more seconds of data before it notices. Sweep again once it has given up.
            if (cancelled.get()) thread { repeat(3) { Thread.sleep(20_000); jobDir.deleteRecursively() } }
        }
    }

    private fun formatMissing(r: YtDlpResponse?) =
        r?.errorOutput.orEmpty().contains("Requested format is not available", true)

    /**
     * Instagram's Share button gives "instagram.com/share/<code>" links, which yt-dlp doesn't
     * recognise; with a browser user agent Instagram answers them with a login page. A plain
     * client gets a 302 to the real "/reel/<shortcode>/", so ask for that and use it.
     * Any failure keeps the original link.
     */
    private fun resolveInstagramShare(url: String): String {
        if (!Regex("""^https?://(www\.)?instagram\.com/share/""", RegexOption.IGNORE_CASE).containsMatchIn(url)) return url
        return runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15000
                readTimeout = 15000
                setRequestProperty("User-Agent", "curl/8") // must not look like a browser, see above
            }
            try { instagramPostUrl(conn.getHeaderField("Location")) } finally { conn.disconnect() }
        }.getOrNull() ?: url
    }

    /** An extraction error from yt-dlp's Instagram extractor (not "no such format"). */
    internal fun instagramFailed(error: String) =
        "[Instagram]" in error && !error.contains("Requested format is not available", true)

    /** The canonical post URL in an Instagram redirect [location], or null if it isn't one. */
    internal fun instagramPostUrl(location: String?): String? = location?.let {
        Regex("""^https://www\.instagram\.com/(reel|reels|p|tv)/[A-Za-z0-9_-]+/""").find(it)?.value
    }

    private val imageExts = listOf(".jpg", ".jpeg", ".png", ".webp", ".gif", ".bmp")

    private fun looksLikeImage(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return imageExts.any { path.endsWith(it) }
    }

    private fun downloadImage(context: Context, url: String, outDir: File, onProgress: (Int, String) -> Unit): Outcome {
        var partial: File? = null
        return try {
            onProgress(-1, context.getString(R.string.progress_image))
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 30000
                readTimeout = 30000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android) Mone")
            }
            conn.connect()
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return Outcome.Err(context.getString(R.string.err_image_http, conn.responseCode))
            }
            val ext = when {
                conn.contentType?.contains("png", true) == true -> "png"
                conn.contentType?.contains("webp", true) == true -> "webp"
                conn.contentType?.contains("gif", true) == true -> "gif"
                else -> imageExts.map { it.drop(1) }.firstOrNull { url.substringBefore('?').lowercase().endsWith(it) } ?: "jpg"
            }
            var dest = File(outDir, "image_${System.currentTimeMillis()}.$ext")
            var i = 1
            while (dest.exists()) { dest = File(outDir, "image_${System.currentTimeMillis()}_$i.$ext"); i++ }
            partial = dest
            conn.inputStream.use { input -> dest.outputStream().use { input.copyTo(it) } }
            partial = null
            conn.disconnect()
            if (dest.length() > 0) Outcome.Ok(dest) else { dest.delete(); Outcome.Err(context.getString(R.string.err_image)) }
        } catch (e: Exception) {
            partial?.delete() // don't leave a half-written image in the gallery
            Outcome.Err(context.getString(R.string.err_image_detail, e.message.orEmpty()))
        }
    }

    /** Runs one yt-dlp request, polling [cancelled] so a cancel cancels the Future. */
    private fun runYtdlp(
        request: YtDlpRequest,
        cancelled: AtomicBoolean,
        onProgress: (Int, String) -> Unit,
    ): YtDlpResponse? {
        return try {
            val future = YtDlp.executeAsync(request) { p, _, line ->
                onProgress(if (p >= 0f) p.toInt() else 0, line)
            }
            while (!future.isDone) {
                if (cancelled.get()) {
                    future.cancel(true)
                    return null
                }
                Thread.sleep(150)
            }
            future.get()
        } catch (e: Exception) {
            // The library reports yt-dlp failures by throwing (its errorOutput is always empty),
            // so keep the message for humanize().
            YtDlpResponse(1, "", (e.cause ?: e).message.orEmpty())
        }
    }

    /** Turn raw yt-dlp errors into something a person can act on. [loggedIn]: an Instagram session exists. */
    /** A user-facing message for yt-dlp's [raw] error output. */
    fun errorMessage(context: Context, raw: String, loggedIn: Boolean): String {
        val id = humanize(raw, loggedIn)
        return if (id == R.string.err_with_detail) context.getString(id, errorDetail(raw)) else context.getString(id)
    }

    /** First line of an unrecognised error, without yt-dlp's "ERROR:" prefix. */
    internal fun errorDetail(raw: String) =
        raw.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
            .substringAfter("ERROR:").trim().take(200) // the library prefixes "DownloadError: "

    /** String resource for yt-dlp's [raw] error; [R.string.err_with_detail] takes [errorDetail]. */
    @StringRes
    internal fun humanize(raw: String, loggedIn: Boolean): Int {
        fun has(vararg needles: String) = needles.any { raw.contains(it, true) }
        return when {
            // HTTP status checks come before "Unable to download webpage": yt-dlp prefixes 403/404/429 with it too.
            has("HTTP Error 404", "Not Found", "Video unavailable", "no longer available", "has been removed", "deleted") ->
                R.string.err_unavailable
            has("not a bot", "Too Many Requests", "HTTP Error 429", "HTTP Error 403", "rate-limit") ->
                R.string.err_rate_limited
            has("empty media response") || (has("login", "log in") && has("instagram")) ->
                if (loggedIn) {
                    R.string.err_instagram_expired
                } else {
                    R.string.err_instagram_login
                }
            has("Sign in to confirm", "login required", "registered users", "--cookies", "account") ->
                R.string.err_needs_account
            has("impersonat") -> R.string.err_blocked
            has("private") -> R.string.err_private
            has("Unsupported URL") -> R.string.err_unsupported
            has(
                "No address associated", "getaddrinfo", "Errno 7", "Temporary failure in name resolution",
                "Network is unreachable", "timed out", "Connection reset", "Unable to download webpage",
            ) -> R.string.err_network
            has("Requested format is not available") -> R.string.err_no_video
            raw.isBlank() -> R.string.err_generic
            else -> R.string.err_with_detail
        }
    }
}

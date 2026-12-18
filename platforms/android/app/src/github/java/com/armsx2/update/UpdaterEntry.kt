package com.armsx2.update

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.armsx2.AppReleaseSource
import com.armsx2.BuildConfig
import com.armsx2.i18n.str
import com.armsx2.runtime.MainActivityRuntime
import com.armsx2.ui.common.GlassPanel
import com.armsx2.ui.common.SettingSwitchRow
import com.armsx2.ui.settings.controllerFocusable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * In-app updater — GitHub sideload flavor ONLY. Renders a "Check for updates" panel in the About
 * screen: it reads this fork's GitHub releases, compares compatible release tags against the
 * installed build, and offers to download + install the APK. The play flavor gets the no-op stub in
 * src/play, so this code (and REQUEST_INSTALL_PACKAGES / the FileProvider) never enters the AAB —
 * build-play-aab.sh also fails closed if the permission ever leaks in.
 *
 * Channel-aware: the build carries BuildConfig.CHANNEL ("stable" or "nightly"), baked in at build
 * time, and each package follows only its own channel. A nightly package (com.armsx2.nightly) is
 * never offered a stable; a stable package is never offered a nightly, because the nightly is a
 * different package and installing it would add a second app rather than update this one. The
 * installed nightly's build day is its versionCode, which the nightly pipeline sets to YYYYMMDD, so
 * it is compared directly against the nightly-YYYYMMDD tag — no epoch arithmetic.
 */

/** True for a nightly package: it always follows the nightly channel, toggle or not. */
private val IS_NIGHTLY: Boolean = BuildConfig.CHANNEL == "nightly"

private sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val version: String, val notes: String, val apkUrl: String) : UpdateState
    data class Downloading(val pct: Int?) : UpdateState
    data class Error(val msg: String) : UpdateState
}

@Composable
fun UpdaterEntry() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }
    // str() is @Composable, so resolve the strings the background check / onClick handlers need
    // here and capture them (they run outside composition).
    val checkFailedPrefix = str("update.checkFailed")
    val downloadFailedPrefix = str("update.downloadFailed")

    GlassPanel(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                UpdateBubble()
                Column {
                    Text(str("update.title"), style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${str("update.currentVersion")}: ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            when (val s = state) {
                is UpdateState.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(str("update.checking"), style = MaterialTheme.typography.bodySmall)
                }
                is UpdateState.UpToDate -> Text(
                    if (IS_NIGHTLY) str("update.onNightly")
                    else str("update.upToDate"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                is UpdateState.Error -> Text(
                    s.msg, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                is UpdateState.Downloading -> Column {
                    Text(str("update.downloading"), style = MaterialTheme.typography.bodySmall)
                    UpdateDownloadProgress(s.pct)
                }
                else -> {}
            }
            // Extracted so the controller's confirm and the touch onClick share one action, and
            // the button joins the nav registry ("update.check") — the whole updater section was
            // touch-only before.
            val runCheck: () -> Unit = {
                // The controller can still dispatch a queued confirm on a disabled button.
                if (state !is UpdateState.Checking && state !is UpdateState.Downloading) {
                    state = UpdateState.Checking
                    scope.launch { state = checkForUpdate(checkFailedPrefix) }
                }
            }
            Button(
                enabled = state !is UpdateState.Checking && state !is UpdateState.Downloading,
                onClick = runCheck,
                modifier = Modifier.fillMaxWidth().controllerFocusable("update.check", onConfirm = runCheck),
            ) { Text(str("update.check")) }

            HorizontalDivider()

            // Opt-in: silently check GitHub for a newer release on every app launch (default off).
            var checkOnLaunch by remember {
                mutableStateOf(MainActivityRuntime.prefs.getBoolean("update.checkOnLaunch", false))
            }
            SettingSwitchRow(
                title = str("update.checkOnLaunch"),
                description = str("update.checkOnLaunch.desc"),
                checked = checkOnLaunch,
                onCheckedChange = {
                    checkOnLaunch = it
                    MainActivityRuntime.prefs.edit().putBoolean("update.checkOnLaunch", it).apply()
                },
            )

            // No channel switcher here. Each package follows only its own channel: a nightly
            // installs as a second app (com.armsx2.nightly) rather than replacing this one, so an
            // "include nightlies" opt-in would offer that same nightly on every check and never a
            // new stable. People who want nightlies install the nightly app.
        }
    }

    (state as? UpdateState.Available)?.let { avail ->
        AlertDialog(
            onDismissRequest = { state = UpdateState.Idle },
            icon = { UpdateBubble() },
            title = { Text("${str("update.available")} ${avail.version}") },
            text = {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        avail.notes.ifBlank { str("update.notesUnavailable") },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (state != avail) return@TextButton
                    state = UpdateState.Downloading(null)
                    scope.launch {
                        try {
                            downloadAndInstall(context, avail) { pct -> state = UpdateState.Downloading(pct) }
                            state = UpdateState.Idle
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            state = UpdateState.Error("$downloadFailedPrefix: ${e.message}")
                        }
                    }
                }) { Text(str("update.install")) }
            },
            dismissButton = {
                TextButton(onClick = { state = UpdateState.Idle }) { Text(str("action.cancel")) }
            },
        )
    }
}

/**
 * Boot-time auto-check (github flavor only). Mounted once at the app root; when the "check on
 * launch" toggle is on, it runs a single silent GitHub check on start and pops the update prompt
 * ONLY if a newer release exists — no "up to date" popup, no noise on every boot. Reuses the exact
 * check/download/install path as the manual button. Follows this package's own channel.
 */
@Composable
fun AutoUpdateGate() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }
    val checkFailedPrefix = str("update.checkFailed")
    val downloadFailedPrefix = str("update.downloadFailed")

    LaunchedEffect(Unit) {
        if (MainActivityRuntime.prefs.getBoolean("update.checkOnLaunch", false)) {
            val result = checkForUpdate(checkFailedPrefix)
            if (result is UpdateState.Available) state = result  // stay silent on up-to-date / errors
        }
    }

    val s = state
    if (s is UpdateState.Available || s is UpdateState.Downloading || s is UpdateState.Error) {
        val avail = s as? UpdateState.Available
        AlertDialog(
            onDismissRequest = { if (state !is UpdateState.Downloading) state = UpdateState.Idle },
            icon = { UpdateBubble() },
            title = {
                Text(
                    when (state) {
                        is UpdateState.Downloading -> str("update.downloading")
                        is UpdateState.Error -> str("update.title")
                        else -> "${str("update.available")}  ${avail?.version.orEmpty()}"
                    },
                )
            },
            text = {
                when (val cur = state) {
                    is UpdateState.Available -> Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                        Text(cur.notes.ifBlank { str("update.notesUnavailable") }, style = MaterialTheme.typography.bodySmall)
                    }
                    is UpdateState.Downloading -> UpdateDownloadProgress(cur.pct)
                    is UpdateState.Error -> Text(cur.msg, color = MaterialTheme.colorScheme.error)
                    else -> {}
                }
            },
            confirmButton = {
                if (avail != null) {
                    TextButton(onClick = {
                        if (state != avail) return@TextButton
                        state = UpdateState.Downloading(null)
                        scope.launch {
                            try {
                                downloadAndInstall(context, avail) { pct -> state = UpdateState.Downloading(pct) }
                                state = UpdateState.Idle
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                state = UpdateState.Error("$downloadFailedPrefix: ${e.message}")
                            }
                        }
                    }) { Text(str("update.install")) }
                }
            },
            dismissButton = {
                if (state !is UpdateState.Downloading) {
                    TextButton(onClick = { state = UpdateState.Idle }) {
                        Text(str(if (state is UpdateState.Error) "action.cancel" else "update.later"))
                    }
                }
            },
        )
    }
}

@Composable
private fun UpdateBubble() {
    val bubble = MaterialTheme.colorScheme.primaryContainer
    val accent = MaterialTheme.colorScheme.tertiaryContainer
    val ink = MaterialTheme.colorScheme.onPrimaryContainer
    // Decorative only: the adjacent title announces the update action.
    Canvas(Modifier.size(44.dp)) {
        val unit = size.minDimension / 44f
        fun point(x: Float, y: Float) = Offset(x * unit, y * unit)
        drawCircle(bubble, 18.5f * unit, point(20f, 23f))
        drawCircle(accent, 6.5f * unit, point(35.5f, 8.5f))
        val stroke = 2.8f * unit
        drawLine(ink, point(20f, 14f), point(20f, 26f), stroke, StrokeCap.Round)
        drawLine(ink, point(14.5f, 21f), point(20f, 26.5f), stroke, StrokeCap.Round)
        drawLine(ink, point(20f, 26.5f), point(25.5f, 21f), stroke, StrokeCap.Round)
        drawLine(ink, point(14f, 32f), point(26f, 32f), stroke, StrokeCap.Round)
    }
}

@Composable
private fun UpdateDownloadProgress(pct: Int?) {
    Column(Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(6.dp))
        if (pct == null) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(progress = { pct / 100f }, modifier = Modifier.fillMaxWidth())
            Text("$pct%", style = MaterialTheme.typography.bodySmall)
        }
    }
}

private suspend fun checkForUpdate(checkFailedPrefix: String): UpdateState = withContext(Dispatchers.IO) {
    try {
        val offer = AppReleaseSource.findUpdate(
            releases = JSONArray(httpGet(AppReleaseSource.RELEASES_URL)),
            nightly = IS_NIGHTLY,
            installedVersion = BuildConfig.VERSION_NAME,
            installedDay = BuildConfig.VERSION_CODE,
            apkForDevice = ::apkAssetForThisDevice,
        )
        if (offer != null) UpdateState.Available(offer.tag, offer.notes, offer.apkUrl)
        else UpdateState.UpToDate
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        UpdateState.Error("$checkFailedPrefix: ${e.message}")
    }
}

/**
 * Does this CPU implement the ARMv8.2 extensions the a11/a13/a15 builds are compiled against?
 *
 * Read off `/proc/cpuinfo`'s Features line, which exposes the kernel's HWCAP names:
 * `asimdhp` = FEAT_FP16, `asimddp` = FEAT_DotProd. Both are OPTIONAL at ARMv8.2 — a core can
 * be v8.2 and have neither — so the architecture level is not a usable proxy and the flags
 * have to be read directly.
 *
 * **Fails closed.** Anything unexpected — unreadable file, unparseable Features line, a
 * feature missing — returns false and the device gets the baseline build. That asymmetry is
 * deliberate: handing the v8.2 APK to a CPU without these instructions is a SIGILL on the
 * first hot path, and a user whose emulator no longer launches cannot reach the updater to
 * get back off it. A device that merely misses out on the faster build is unharmed.
 */
private fun supportsV82Build(): Boolean = runCatching {
    val features = File("/proc/cpuinfo").useLines { lines ->
        lines.firstOrNull { it.startsWith("Features", ignoreCase = true) }
    } ?: return@runCatching false
    // Match whole tokens: a substring test would accept "asimddp" as evidence of "asimd".
    val tokens = features.substringAfter(':', "").trim().split(Regex("\\s+")).toHashSet()
    "asimdhp" in tokens && "asimddp" in tokens
}.getOrDefault(false)

// CPU features are fixed for this process; don't reread /proc for each release.
private val deviceSupportsV82 by lazy { supportsV82Build() }

private fun apkAssetForThisDevice(release: JSONObject): String? =
    AppReleaseSource.selectApk(release, Build.VERSION.SDK_INT, deviceSupportsV82)

private fun httpGet(url: String): String {
    val conn = URL(url).openConnection() as HttpURLConnection
    return try {
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", AppReleaseSource.USER_AGENT)
        conn.inputStream.bufferedReader().use { it.readText() }
    } finally {
        conn.disconnect()
    }
}

@Suppress("DEPRECATION")
private suspend fun downloadAndInstall(context: Context, info: UpdateState.Available, onProgress: (Int) -> Unit) {
    val apk = withContext(Dispatchers.IO) {
        require(AppReleaseSource.isOwnAsset(info.apkUrl)) { "Expected an ANNUMSX2 release asset" }
        val cache = checkNotNull(context.externalCacheDir) { "Update cache is unavailable" }
        val dir = File(cache, "updates").apply { mkdirs() }
        val expiry = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        dir.listFiles()?.filter { it.lastModified() < expiry }?.forEach { it.delete() }
        val out = File.createTempFile("annumsx2-update-", ".apk", dir)
        val conn = URL(info.apkUrl).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", AppReleaseSource.USER_AGENT)
            val total = conn.contentLengthLong
            var read = 0L
            var lastPct = -1
            conn.inputStream.use { input ->
                out.outputStream().use { sink ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        sink.write(buf, 0, n)
                        read += n
                        if (total > 0) {
                            val pct = ((read * 100) / total).coerceIn(0L, 100L).toInt()
                            if (pct != lastPct) {
                                lastPct = pct
                                withContext(Dispatchers.Main) { onProgress(pct) }
                            }
                        }
                    }
                }
            }
            check(read > 0 && (total <= 0 || read == total)) { "APK download is incomplete" }
            val archive = checkNotNull(context.packageManager.getPackageArchiveInfo(out.path, 0)) {
                "Downloaded file is not a valid APK"
            }
            check(archive.packageName == context.packageName) { "APK belongs to a different update channel" }
            val versionCode = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong()
            check(versionCode > BuildConfig.VERSION_CODE.toLong()) {
                "APK version code is not newer than the installed version"
            }
            out
        } catch (e: Exception) {
            out.delete()
            throw e
        } finally {
            conn.disconnect()
        }
    }
    // Hand the APK to the system package installer (user confirms the install).
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.updateprovider", apk)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}

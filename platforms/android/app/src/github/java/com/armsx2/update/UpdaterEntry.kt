package com.armsx2.update

import android.content.Context
import android.content.Intent
import android.os.Build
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
        Column(Modifier.padding(4.dp)) {
            Text(str("update.title"), style = MaterialTheme.typography.titleMedium)
            Text(
                "${str("update.currentVersion")}: ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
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
            Spacer(Modifier.height(8.dp))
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
                modifier = Modifier.controllerFocusable("update.check", onConfirm = runCheck),
            ) { Text(str("update.check")) }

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
            title = { Text("${str("update.available")}  ${avail.version}") },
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
private fun UpdateDownloadProgress(pct: Int?) {
    Spacer(Modifier.height(6.dp))
    if (pct == null) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    } else {
        LinearProgressIndicator(progress = { pct / 100f }, modifier = Modifier.fillMaxWidth())
        Text("$pct%", style = MaterialTheme.typography.bodySmall)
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

// Release tier markers. A release carries four APKs and their names are the only thing
// distinguishing them, so these are a contract with build-release-targets.sh:
//   -sdk26   legacy — armv8-a + outline atomics. The build every device can run.
//   -sdk30   a11    — armv8.2-a+fp16+dotprod.
//   -sdk33   a13    — same codegen.
//   -sdk35   a15    — same codegen, newest NDK.
// Keyed off the minSdk suffix alone because those four strings are mutually exclusive.
// The previous scheme keyed off "-v82" and "-v82-sdk35", where one marker was a substring
// of the other and only a carefully ordered `when` kept Android 15 devices off the wrong
// build — a hazard that grows with every tier added. Nothing here can overlap.
private const val LEGACY_MARKER = "-sdk26"
private const val A11_MARKER = "-sdk30"
private const val A13_MARKER = "-sdk33"
private const val A15_MARKER = "-sdk35"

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

/**
 * Download URL of the `.apk` asset this device should install, or null if the release has none.
 *
 * A release carries four APKs — one baseline and three ARMv8.2 tiers — so taking the first
 * asset GitHub happened to list would hand out an arbitrary one. Prefer the highest tier this
 * device satisfies on BOTH gates, and fall back down the list from there. If the only APKs
 * present are ones this device cannot run, offer nothing rather than an update that bricks
 * the install.
 *
 * An APK whose name carries no recognised marker counts as legacy. That is what makes older
 * releases — published before tiering, as a single `ARMSX2-<version>.apk` — still resolve.
 */
private fun apkAssetForThisDevice(release: JSONObject): String? {
    val assets = release.optJSONArray("assets") ?: return null
    var legacy: String? = null
    var a11: String? = null
    var a13: String? = null
    var a15: String? = null
    for (i in 0 until assets.length()) {
        val a = assets.optJSONObject(i) ?: continue
        val name = a.optString("name")
        if (!name.endsWith(".apk", ignoreCase = true)) continue
        val url = a.optString("browser_download_url")
        if (!AppReleaseSource.isOwnAsset(url)) continue
        when {
            name.contains(A15_MARKER, ignoreCase = true) -> if (a15 == null) a15 = url
            name.contains(A13_MARKER, ignoreCase = true) -> if (a13 == null) a13 = url
            name.contains(A11_MARKER, ignoreCase = true) -> if (a11 == null) a11 = url
            // -sdk26 and "no marker at all" are the same tier; see the KDoc above.
            else -> if (legacy == null) legacy = url
        }
    }

    // Walk DOWN from the best tier this device qualifies for, so a release that omits a tier
    // degrades to the next one rather than offering nothing. Two independent gates: the CPU
    // must have the instructions the v8.2 builds are compiled against, and the OS must be at
    // least the build's minSdk — installing below it fails at the package manager with an
    // error no user can act on, which is a worse outcome than staying on the current build.
    val cpuOk = deviceSupportsV82
    val sdk = Build.VERSION.SDK_INT
    return when {
        cpuOk && sdk >= 35 -> a15 ?: a13 ?: a11 ?: legacy
        cpuOk && sdk >= 33 -> a13 ?: a11 ?: legacy
        cpuOk && sdk >= 30 -> a11 ?: legacy
        else -> legacy
    }
}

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
            check(versionCode >= BuildConfig.VERSION_CODE.toLong()) { "APK version code is older than the installed version" }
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

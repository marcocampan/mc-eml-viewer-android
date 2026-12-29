package net.marcocampana.emlviewer.updates

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class UpdateResult(
    val manual: Boolean,
    val status: UpdateStatus,
    val currentVersion: String,
    val latestVersion: String?,
    val releaseUrl: String,
    val message: String
)

enum class UpdateStatus {
    UPDATE_AVAILABLE,
    UP_TO_DATE,
    ERROR
}

object AppPrefs {
    private const val PREFS_NAME = "mc_eml_viewer_prefs"
    private const val KEY_AUTO_UPDATE = "check_updates_on_startup"
    private const val KEY_DARK_THEME = "dark_theme_override"

    fun isAutoUpdateEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTO_UPDATE, true)

    fun setAutoUpdateEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_UPDATE, enabled)
            .apply()
    }

    fun getDarkThemeOverride(context: Context): Boolean? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return if (prefs.contains(KEY_DARK_THEME)) prefs.getBoolean(KEY_DARK_THEME, false) else null
    }

    fun setDarkThemeOverride(context: Context, dark: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DARK_THEME, dark)
            .apply()
    }
}

object UpdateChecker {
    const val REPO_OWNER = "marcocampan"
    const val REPO_NAME = "mc-eml-viewer-android"
    val RELEASES_URL = "https://github.com/$REPO_OWNER/$REPO_NAME/releases/latest"
    private val API_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"

    fun parseSemver(raw: String): Triple<Int, Int, Int>? {
        val clean = raw.trim().trimStart('v', 'V').substringBefore('-').substringBefore('+').trim()
        val parts = clean.split('.')
        val major = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val patch = parts.getOrNull(2)?.toIntOrNull() ?: 0
        return Triple(major, minor, patch)
    }

    fun isNewerVersion(latest: String, current: String): Boolean {
        val l = parseSemver(latest) ?: return false
        val c = parseSemver(current) ?: return false
        return when {
            l.first != c.first -> l.first > c.first
            l.second != c.second -> l.second > c.second
            else -> l.third > c.third
        }
    }

    fun check(currentVersion: String, manual: Boolean): UpdateResult {
        return try {
            val conn = (URL(API_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4500
                readTimeout = 5000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "MC-EML-Viewer-Android/$currentVersion")
            }
            val code = conn.responseCode
            if (code == 404) {
                conn.disconnect()
                return UpdateResult(
                    manual = manual,
                    status = UpdateStatus.UP_TO_DATE,
                    currentVersion = currentVersion,
                    latestVersion = currentVersion,
                    releaseUrl = RELEASES_URL,
                    message = "Nessun aggiornamento trovato (versione attuale v$currentVersion)."
                )
            }
            if (code != 200) {
                conn.disconnect()
                return UpdateResult(
                    manual = manual,
                    status = UpdateStatus.ERROR,
                    currentVersion = currentVersion,
                    latestVersion = null,
                    releaseUrl = RELEASES_URL,
                    message = "GitHub ha risposto con codice HTTP $code."
                )
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()

            val json = JSONObject(body)
            val tag = json.optString("tag_name", "").trim()
            val cleanLatest = tag.trimStart('v', 'V')
            val htmlUrl = json.optString("html_url", RELEASES_URL)
                .takeIf { it.startsWith("https://") }
                ?: RELEASES_URL

            if (isNewerVersion(tag, currentVersion)) {
                UpdateResult(
                    manual = manual,
                    status = UpdateStatus.UPDATE_AVAILABLE,
                    currentVersion = currentVersion,
                    latestVersion = cleanLatest,
                    releaseUrl = htmlUrl,
                    message = "È disponibile la nuova versione v$cleanLatest!"
                )
            } else {
                UpdateResult(
                    manual = manual,
                    status = UpdateStatus.UP_TO_DATE,
                    currentVersion = currentVersion,
                    latestVersion = cleanLatest.ifEmpty { currentVersion },
                    releaseUrl = htmlUrl,
                    message = "Stai già usando l'ultima versione (v$currentVersion)."
                )
            }
        } catch (_: Exception) {
            UpdateResult(
                manual = manual,
                status = UpdateStatus.ERROR,
                currentVersion = currentVersion,
                latestVersion = null,
                releaseUrl = RELEASES_URL,
                message = "Impossibile contattare GitHub (verifica la connessione Internet)."
            )
        }
    }
}

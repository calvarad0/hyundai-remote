package dev.calvarado.tvremote

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

/** A button of the Apps section: the app's name and the link that opens it. */
data class TvApp(val name: String, val link: String)

/** How an app of the catalogue looks: a tile of its brand's colour with its icon, or its initial if it has none. */
class CatalogueApp(
    val app: TvApp,
    val color: Long,
    @DrawableRes val icon: Int? = null,
    val darkIcon: Boolean = false,
)

val catalogue = listOf(
    CatalogueApp(TvApp("YouTube", "https://www.youtube.com"), 0xFFFF0000, R.drawable.app_youtube),
    CatalogueApp(TvApp("Netflix", "netflix://"), 0xFFE50914, R.drawable.app_netflix),
    CatalogueApp(TvApp("Prime Video", "https://app.primevideo.com"), 0xFF00A8E1, R.drawable.app_primevideo, true),
    CatalogueApp(TvApp("Disney+", "https://www.disneyplus.com"), 0xFF113CCF),
    CatalogueApp(TvApp("HBO Max", "https://play.max.com"), 0xFF000000, R.drawable.app_hbomax),
    CatalogueApp(TvApp("Spotify", "spotify://"), 0xFF1ED760, R.drawable.app_spotify, true),
    // YouTube answers the usual links too. This one is SmartTube's: a search for nothing, which opens its home page.
    CatalogueApp(TvApp("SmartTube", "youtube://search/.com"), 0xFF37474F, R.drawable.app_smarttube),
    CatalogueApp(TvApp("Plex", "plex://"), 0xFFEBAF00, R.drawable.app_plex, true),
    CatalogueApp(TvApp("Crunchyroll", "crunchyroll://"), 0xFFFF5E00, R.drawable.app_crunchyroll),
    CatalogueApp(TvApp("Apple TV", "https://tv.apple.com"), 0xFF000000, R.drawable.app_appletv),
    CatalogueApp(TvApp("Paramount+", "https://www.paramountplus.com"), 0xFF0064FF, R.drawable.app_paramountplus),
    CatalogueApp(TvApp("Tubi", "https://tubitv.com"), 0xFF7408FF, R.drawable.app_tubi),
    CatalogueApp(TvApp("Twitch", "twitch://home"), 0xFF9146FF, R.drawable.app_twitch),
    CatalogueApp(TvApp("Deezer", "deezer://www.deezer.com"), 0xFFA238FF, R.drawable.app_deezer),
)

/** The apps offered to choose from. The first [DEFAULT_APPS] are shown until the user changes the list. */
val appCatalogue = catalogue.map { it.app }

private const val DEFAULT_APPS = 6

// A dot before a lone colon, or a digit after it, is a host with a port, not a scheme.
private val scheme = Regex("^([a-z][a-z0-9+.-]*://|[a-z][a-z0-9+-]*:(?!\\d))", RegexOption.IGNORE_CASE)

fun appLink(typed: String): String = typed.trim().let { if (scheme.containsMatchIn(it)) it else "https://$it" }

/** The apps the user chose to show, in order. They belong to the phone, whatever the TV. */
class AppStore(context: Context) {
    private val preferences = context.getSharedPreferences("apps", Context.MODE_PRIVATE)

    var apps: List<TvApp>
        get() {
            val saved = preferences.getString("apps", null) ?: return appCatalogue.take(DEFAULT_APPS)
            val array = JSONArray(saved)
            return List(array.length()) {
                val app = array.getJSONObject(it)
                TvApp(app.getString("name"), app.getString("link"))
            }
        }
        set(value) = preferences.edit {
            val array = JSONArray()
            for (app in value) array.put(JSONObject().put("name", app.name).put("link", app.link))
            putString("apps", array.toString())
        }
}

package com.tivimax.player.data.playlist

import com.google.gson.annotations.SerializedName

// JSON anahtarları sabittir (G-048): yazarken gerçek ad kullanılır; v1.5.1 ve öncesinde R8'in
// kısalttığı adlar (a..i) okurken kabul edilir, böylece mevcut kayıtlı listeler kaybolmaz.
data class Playlist(
    @SerializedName(value = "id", alternate = ["a"])
    val id: String,
    @SerializedName(value = "name", alternate = ["b"])
    val name: String,
    @SerializedName(value = "serverUrl", alternate = ["c"])
    val serverUrl: String,
    @SerializedName(value = "username", alternate = ["d"])
    val username: String,
    @SerializedName(value = "password", alternate = ["e"])
    val password: String,
    @SerializedName(value = "dbName", alternate = ["f"])
    val dbName: String,
    @SerializedName(value = "createdAt", alternate = ["g"])
    val createdAt: Long = System.currentTimeMillis(),
    @SerializedName(value = "isSynced", alternate = ["h"])
    val isSynced: Boolean = false,
    @SerializedName(value = "lastSyncAt", alternate = ["i"])
    val lastSyncAt: String = "",
    // G-082: Liste türü ("xtream" ya da "m3u"). Eski kayıtlarda alan yoktur; PlaylistRepository okurken
    // boş değeri "xtream" yapar. M3U listede serverUrl/username/password boş kalır.
    @SerializedName("type")
    val type: String = TYPE_XTREAM,
    /** G-082: M3U liste adresi (yalnız M3U). Arayüzde ve log'da gösterilmez. */
    @SerializedName("m3uUrl")
    val m3uUrl: String = "",
    /** G-082: Harici program rehberi (XMLTV) adresi (yalnız M3U, isteğe bağlı). */
    @SerializedName("epgUrl")
    val epgUrl: String = ""
) {
    /** G-082: Bu liste M3U adresiyle mi eklendi? (Gson alanı değildir, hesaplanır.) */
    val isM3u: Boolean
        get() = type == TYPE_M3U

    companion object {
        const val TYPE_XTREAM = "xtream"
        const val TYPE_M3U = "m3u"
    }
}

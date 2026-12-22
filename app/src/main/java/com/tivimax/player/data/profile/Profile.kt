package com.tivimax.player.data.profile

import com.google.gson.annotations.SerializedName

/** Ana profil kimliği sabittir: eski (profilsiz) kayıtlar bu profilin anahtarlarıyla aynen okunur. */
const val MAIN_PROFILE_ID = "main"
const val MAIN_PROFILE_NAME = "Ana profil"

/** G-075: Aynı hesapta bir kişi. Favoriler, ilerleme, son kanallar vb. profile göre ayrılır. */
// JSON anahtarları sabittir (G-048): v2.4.0 ve öncesinde R8'in kısalttığı adlar (a..d) okurken kabul edilir.
data class Profile(
    @SerializedName(value = "id", alternate = ["a"])
    val id: String,
    @SerializedName(value = "name", alternate = ["b"])
    val name: String,
    @SerializedName(value = "colorIndex", alternate = ["c"])
    val colorIndex: Int = 0,
    @SerializedName(value = "isKids", alternate = ["d"])
    val isKids: Boolean = false
)

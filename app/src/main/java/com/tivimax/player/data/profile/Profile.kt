package com.tivimax.player.data.profile

/** Ana profil kimliği sabittir: eski (profilsiz) kayıtlar bu profilin anahtarlarıyla aynen okunur. */
const val MAIN_PROFILE_ID = "main"
const val MAIN_PROFILE_NAME = "Ana profil"

/** G-075: Aynı hesapta bir kişi. Favoriler, ilerleme, son kanallar vb. profile göre ayrılır. */
data class Profile(
    val id: String,
    val name: String,
    val colorIndex: Int = 0,
    val isKids: Boolean = false
)

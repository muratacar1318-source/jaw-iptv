package com.tivimax.player.data.profile

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.tivimax.player.data.preferences.UserPreferences
import com.tivimax.player.data.preferences.appDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

/** G-075: Profil listesi ve aktif profil. Anahtarlar küreseldir (oynatma listesinden bağımsız). */
class ProfileRepository(private val context: Context) {

    private val gson = Gson()
    private val userPrefs = UserPreferences(context)

    companion object {
        val KEY_PROFILES = stringPreferencesKey("profiles_json")
        val KEY_ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
        val KEY_ASK_PROFILE_ON_START = booleanPreferencesKey("ask_profile_on_start")

        const val MAX_PROFILES = 5
        const val MAX_NAME_LENGTH = 20

        private val gsonForParse = Gson()

        fun defaultProfiles(): List<Profile> = listOf(Profile(MAIN_PROFILE_ID, MAIN_PROFILE_NAME))

        /** Kayıtlı JSON'dan liste; boş, bozuk ya da boş liste ise tek ana profil döner. Ana profil her zaman bulunur. */
        fun parseProfiles(json: String?): List<Profile> {
            if (json.isNullOrBlank()) return defaultProfiles()
            return try {
                val type = object : TypeToken<List<Profile>>() {}.type
                val raw: List<Profile?> = gsonForParse.fromJson(json, type) ?: emptyList()
                // Gson eksik alanı null bırakabilir; güvenli süz.
                val list = raw.filterNotNull().filter { p ->
                    val id: String? = p.id
                    val name: String? = p.name
                    !id.isNullOrBlank() && name != null
                }
                if (list.isEmpty()) defaultProfiles()
                else if (list.none { it.id == MAIN_PROFILE_ID }) defaultProfiles() + list
                else list
            } catch (e: Exception) {
                logSilentFailure("Kayıtlı profil verisi okunamadı", e)
                defaultProfiles()
            }
        }

        fun canAdd(current: List<Profile>): Boolean = current.size < MAX_PROFILES

        fun canRemove(id: String): Boolean = id != MAIN_PROFILE_ID

        /** Ad kırpılır ve 20 karaktere indirilir; boşsa null (kaydedilemez). */
        fun cleanName(name: String): String? = name.trim().take(MAX_NAME_LENGTH).takeIf { it.isNotEmpty() }

        /** Aktif kimlik listede yoksa (silinmiş) ana profile düşer. */
        fun resolveActiveId(profiles: List<Profile>, savedId: String?): String =
            if (savedId != null && profiles.any { it.id == savedId }) savedId else MAIN_PROFILE_ID

        /** Listeye yeni profil ekler; sınır aşılırsa ya da ad geçersizse aynı listeyi döner. */
        fun withAdded(current: List<Profile>, id: String, name: String, colorIndex: Int, isKids: Boolean): List<Profile> {
            val clean = cleanName(name) ?: return current
            if (!canAdd(current)) return current
            return current + Profile(id, clean, colorIndex, isKids)
        }

        /** Ana profil silinemez; aksi halde profil listeden çıkar. */
        fun withRemoved(current: List<Profile>, id: String): List<Profile> =
            if (!canRemove(id)) current else current.filter { it.id != id }
    }

    // Başka bir ayar kaydedilince profil verisi yeniden ayrıştırılmaz
    val profilesFlow: Flow<List<Profile>> = context.appDataStore.data
        .map { it[KEY_PROFILES] }
        .distinctUntilChanged()
        .map { parseProfiles(it) }

    val activeProfileIdFlow: Flow<String> = combine(profilesFlow, context.appDataStore.data.map { it[KEY_ACTIVE_PROFILE_ID] }.distinctUntilChanged()) { list, saved ->
        resolveActiveId(list, saved)
    }

    val activeProfileFlow: Flow<Profile> = combine(profilesFlow, activeProfileIdFlow) { list, id ->
        list.firstOrNull { it.id == id } ?: list.first()
    }

    val askProfileOnStartFlow: Flow<Boolean> = context.appDataStore.data.map { it[KEY_ASK_PROFILE_ON_START] ?: true }

    suspend fun getProfiles(): List<Profile> = profilesFlow.first()

    suspend fun setAskProfileOnStart(ask: Boolean) {
        context.appDataStore.edit { it[KEY_ASK_PROFILE_ON_START] = ask }
    }

    /** Yeni profil ekler ve kimliğini döner; sınır dolu ya da ad geçersizse null. */
    suspend fun add(name: String, colorIndex: Int, isKids: Boolean): String? {
        var newId: String? = null
        context.appDataStore.edit { prefs ->
            val current = parseProfiles(prefs[KEY_PROFILES])
            val id = UUID.randomUUID().toString().take(8)
            val updated = withAdded(current, id, name, colorIndex, isKids)
            if (updated !== current) {
                prefs[KEY_PROFILES] = gson.toJson(updated)
                newId = id
            }
        }
        return newId
    }

    suspend fun update(profile: Profile) {
        val clean = cleanName(profile.name) ?: return
        context.appDataStore.edit { prefs ->
            val current = parseProfiles(prefs[KEY_PROFILES]).toMutableList()
            val index = current.indexOfFirst { it.id == profile.id }
            if (index >= 0) {
                current[index] = profile.copy(name = clean)
                prefs[KEY_PROFILES] = gson.toJson(current)
            }
        }
    }

    /** Profili ve verilerini siler. Ana profil silinemez; aktif olan silinirse ana profil aktif olur. */
    suspend fun remove(id: String) {
        if (!canRemove(id)) return
        context.appDataStore.edit { prefs ->
            val current = parseProfiles(prefs[KEY_PROFILES])
            prefs[KEY_PROFILES] = gson.toJson(withRemoved(current, id))
            if ((prefs[KEY_ACTIVE_PROFILE_ID] ?: MAIN_PROFILE_ID) == id) {
                prefs[KEY_ACTIVE_PROFILE_ID] = MAIN_PROFILE_ID
            }
        }
        // Silinen profilin hatırlatıcı alarmları da kaldırılır
        val removedReminders = userPrefs.storedProgramReminders(profileId = id)
        userPrefs.clearProfileData(id)
        com.tivimax.player.data.reminder.ReminderScheduler.cancelRemoved(
            context, removedReminders, userPrefs.storedProgramReminders()
        )
    }

    suspend fun setActive(id: String) {
        context.appDataStore.edit { it[KEY_ACTIVE_PROFILE_ID] = id }
    }
}

/** G-057: Yutulan hatayı kaydeder. Mesajda kişisel veri olmasın diye yalnızca hata türü yazılır. */
private fun logSilentFailure(what: String, e: Throwable) {
    try {
        android.util.Log.w("ProfileRepository", "$what (${e.javaClass.simpleName})")
    } catch (_: Throwable) {
        // sessiz: JVM birim test ortamında Android Log mock'lu olmayabilir
    }
}

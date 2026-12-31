package com.tivimax.player.data.backup

import com.tivimax.player.data.playlist.PlaylistRepository
import com.tivimax.player.data.profile.MAIN_PROFILE_ID

/**
 * Yedeğe girecek ayarların izin listesi. Listede olmayan ayar ne yazılır ne geri yüklenir: unutulan yeni bir anahtar
 * en kötü ihtimalle yedeklenmez, cihaza özgü bir bilgiyi ya da şifreyi dışarı taşımaz. Unutulanı BackupKeysTest yakalar.
 */
internal object BackupKeys {
    enum class Scope {
        /** Liste ve profil kayıtları ile etkin olanlar; [BackupMerge] ayrıca işler. */
        STRUCTURE,
        /** Uygulama geneli ayar: yedekteki değer geçerli olur. */
        SETTING,
        /** Listeye özel. */
        PLAYLIST,
        /** Listeye ve profile özel. */
        PERSONAL
    }

    enum class ValueType {
        TEXT, NUMBER, LONG, SWITCH, TEXT_SET;

        fun accepts(value: Any): Boolean = when (this) {
            TEXT -> value is String
            NUMBER -> value is Int
            LONG -> value is Long
            SWITCH -> value is Boolean
            TEXT_SET -> value is Set<*>
        }
    }

    /** Aynı kayıt cihazda da varsa ne yapılacağı. */
    enum class Merge { KEEP_DEVICE, UNION, PROGRESS, EPISODES, CHANNELS, SEARCHES, ORDER, GROUPS, NAMES, REMINDERS }

    class Rule(val scope: Scope, val type: ValueType, val merge: Merge = Merge.KEEP_DEVICE)

    const val PLAYLISTS = "playlists_json"
    const val PROFILES = "profiles_json"
    const val ACTIVE_PLAYLIST = "active_playlist_id"
    const val ACTIVE_PROFILE = "active_profile_id"
    val FAVORITES = setOf("fav_live", "fav_vod", "fav_series")

    val RULES: Map<String, Rule> = buildMap {
        for (name in listOf(PLAYLISTS, PROFILES, ACTIVE_PLAYLIST, ACTIVE_PROFILE)) put(name, Rule(Scope.STRUCTURE, ValueType.TEXT))

        for (name in listOf(
            "aspect_ratio", "stream_format", "live_sort", "vod_sort", "series_sort",
            "subtitle_size", "subtitle_color", "default_audio_lang", "default_subtitle_lang",
            "app_theme", "tv_remote_map", "key_sound", "controls_timeout",
            "live_layout_mode", "tv_catalog_layout", "live_view_mode", "portrait_category_nav_style"
        )) put(name, Rule(Scope.SETTING, ValueType.TEXT))
        for (name in listOf(
            "hide_new_categories", "show_new_content", "sort_categories_by_name", "fast_zapping", "auto_sync_live",
            "auto_pip", "auto_next_episode", "auto_start_last_channel", "epg_download_enabled", "ask_profile_on_start"
        )) put(name, Rule(Scope.SETTING, ValueType.SWITCH))
        put("playlist_auto_update_hours", Rule(Scope.SETTING, ValueType.NUMBER))
        put("subtitle_delay_ms", Rule(Scope.SETTING, ValueType.LONG))

        put("locked_categories", Rule(Scope.PLAYLIST, ValueType.TEXT_SET, Merge.UNION))
        // Görülmüş kategoriler gelmezse yedekten sonra eklenen kategoriler "yeni" diye gizlenmez
        put("seen_categories", Rule(Scope.PLAYLIST, ValueType.TEXT_SET))
        put("new_categories", Rule(Scope.PLAYLIST, ValueType.TEXT_SET))
        put("category_names_json", Rule(Scope.PLAYLIST, ValueType.TEXT, Merge.NAMES))

        for (name in FAVORITES + "pinned_categories") put(name, Rule(Scope.PERSONAL, ValueType.TEXT_SET, Merge.UNION))
        put("watch_progress_json", Rule(Scope.PERSONAL, ValueType.TEXT, Merge.PROGRESS))
        put("episode_refs_json", Rule(Scope.PERSONAL, ValueType.TEXT, Merge.EPISODES))
        put("series_follow_json", Rule(Scope.PERSONAL, ValueType.TEXT))
        put("recent_live_channels_json", Rule(Scope.PERSONAL, ValueType.TEXT, Merge.CHANNELS))
        put("recent_searches_json", Rule(Scope.PERSONAL, ValueType.TEXT, Merge.SEARCHES))
        put("favorite_live_order_json", Rule(Scope.PERSONAL, ValueType.TEXT, Merge.ORDER))
        put("live_channel_groups_json", Rule(Scope.PERSONAL, ValueType.TEXT, Merge.GROUPS))
        put("program_reminders_json", Rule(Scope.PERSONAL, ValueType.TEXT, Merge.REMINDERS))
        put("last_played_stream_id", Rule(Scope.PERSONAL, ValueType.NUMBER))
    }

    /** Bilerek yedeklenmeyenler. */
    val EXCLUDED: Set<String> = setOf(
        // Güvenlik: cihazdaki ebeveyn şifresi korunur, dosyaya yazılmaz
        "parental_pin",
        // Donanıma ve cihaz türüne bağlı: başka cihazda oynatmayı ya da düzeni bozabilir
        "device_mode", "device_mode_set", "decoder_mode", "player_engine", "auto_frame_rate", "light_mode",
        "max_video_height", "vod_buffer_seconds", "live_buffer_seconds", "vod_prewarm_disabled",
        // Uygulama güncellemesini erteleme
        "snoozed_update_tag", "snooze_update_until",
        // Eşitleme durumu: içerik yeniden iner, eski zamanlar yanıltır
        "is_playlist_synced", "last_sync_timestamp", "epg_last_sync", "epg_last_failure", "playlist_full_sync",
        "shrunk_sync", "new_content_json",
        // Abonelik bilgisi sunucudan yeniden gelir
        "exp_date", "max_connections", "active_connections", "status", "is_trial", "created_at",
        // Giriş bilgisinin eski kopyası; asıl kayıt listelerin içindedir
        "username", "password", "server_url", "remember_me", "is_logged_in",
        // Bu cihazda bir kez yapılan adres geçişinin işareti
        "https_migrated",
        // Okunamayan eski kaydın ham kopyası
        "playlists_json_unreadable"
    )

    class Parsed(val base: String, val playlistId: String, val profileId: String)

    /** "temel__liste__p_profil" biçimindeki adı ayırır (bkz. UserPreferences.personalKey); tanınmayan biçimde null. */
    fun parse(name: String): Parsed? {
        val parts = name.split("__")
        val profileId = parts.drop(1).lastOrNull()?.takeIf { it.startsWith("p_") }?.removePrefix("p_")
        val middle = parts.subList(1, if (profileId != null) parts.size - 1 else parts.size)
        if (middle.size > 1) return null
        return Parsed(parts.first(), middle.firstOrNull() ?: PlaylistRepository.DEFAULT_PLAYLIST_ID, profileId ?: MAIN_PROFILE_ID)
    }

    /** Ayar yedeğe girer mi? Türü uymayan değer de alınmaz: yanlış türde yazılan ayar okunurken uygulamayı çökertir. */
    fun ruleFor(name: String, value: Any): Rule? {
        val rule = RULES[parse(name)?.base] ?: return null
        val isShared = rule.scope == Scope.STRUCTURE || rule.scope == Scope.SETTING
        if (isShared && name !in RULES) return null
        return rule.takeIf { it.type.accepts(value) }
    }
}

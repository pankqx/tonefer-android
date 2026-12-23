package com.pankqx.tonefer.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

/** Colour themes, each with a light and a dark version (ui/theme/Theme.kt). Same names as the laptop app and the website. */
enum class Palette(val label: String) { MOSS("Moss"), KLEIN("Klein"), DUSK("Dusk") }

enum class TextSize(val label: String, val scale: Float) {
    SMALL("Small", 0.9f), MEDIUM("Medium", 1f), LARGE("Large", 1.15f)
}

enum class Typeface(val label: String) { MONO("Mono"), SANS("Sans") }

enum class Backdrop(val label: String) { PLAIN("Plain"), DOTS("Dotted") }

enum class WindowStyle(val label: String) { FLAT("Flat"), CLASSIC("Classic") }

/** How long Phone to phone keeps messages. 0 = until you delete them. */
enum class KeepFor(val label: String, val days: Int) {
    FOREVER("Forever", 0), DAY("1 day", 1), WEEK("7 days", 7), MONTH("30 days", 30)
}

enum class ImageQuality(val label: String, val maxSide: Int?) {
    ORIGINAL("Original", null), HIGH("High", 2560), BALANCED("Balanced", 1600)
}

/** Everything the user can customise, plus the pairing with their laptop. */
data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val palette: Palette = Palette.MOSS,
    val textSize: TextSize = TextSize.MEDIUM,
    val typeface: Typeface = Typeface.MONO,
    val backdrop: Backdrop = Backdrop.PLAIN,
    val windowStyle: WindowStyle = WindowStyle.FLAT,
    val autoSavePhotos: Boolean = true,
    val autoSaveFiles: Boolean = false,
    val autoCopyText: Boolean = false,
    val imageQuality: ImageQuality = ImageQuality.ORIGINAL,
    val zipMultiple: Boolean = false,
    val askSave: Boolean = false,
    val updateCheck: Boolean = true,
    val notify: Boolean = true,
    val vibrate: Boolean = true,
    val background: Boolean = true,
    /** The name other phones and the laptop see. Blank = this phone's model name. */
    val myName: String = "",
    /** Phone to phone: the room key, kept so phones that scanned once reconnect by themselves. */
    val roomKey: String = "",
    val keepHistory: Boolean = true,
    val keepFor: KeepFor = KeepFor.FOREVER,
    val guestsDelete: Boolean = true,
    /** Deleting a received file in Tonefer also deletes Tonefer's own copy (saved gallery copies stay). */
    val deleteFiles: Boolean = true,
    /** Files from each person go in their own folder (Pictures/Tonefer/Asha, …). */
    val byPerson: Boolean = true,
    /** People nearby can see this phone while Tonefer is open. */
    val visible: Boolean = true,
    /** Random id this phone uses in chats (names feature). */
    val deviceId: String = "",
    val pairing: Pairing? = null,
)

private val Context.store: DataStore<Preferences> by preferencesDataStore(name = "tonefer")

class SettingsStore(context: Context, scope: CoroutineScope) {
    private val ds = context.store

    private object K {
        val theme = stringPreferencesKey("theme")
        val palette = stringPreferencesKey("palette")
        val textSize = stringPreferencesKey("text_size")
        val typeface = stringPreferencesKey("typeface")
        val backdrop = stringPreferencesKey("backdrop")
        val windowStyle = stringPreferencesKey("window_style")
        val autoSavePhotos = booleanPreferencesKey("auto_save_photos")
        val autoSaveFiles = booleanPreferencesKey("auto_save_files")
        val autoCopyText = booleanPreferencesKey("auto_copy_text")
        val imageQuality = stringPreferencesKey("image_quality")
        val zipMultiple = booleanPreferencesKey("zip_multiple")
        val askSave = booleanPreferencesKey("ask_save")
        val updateCheck = booleanPreferencesKey("update_check")
        val notify = booleanPreferencesKey("notify")
        val vibrate = booleanPreferencesKey("vibrate")
        val background = booleanPreferencesKey("background")
        val myName = stringPreferencesKey("my_name")
        val roomKey = stringPreferencesKey("room_key")
        val keepHistory = booleanPreferencesKey("keep_history")
        val keepFor = stringPreferencesKey("keep_for")
        val guestsDelete = booleanPreferencesKey("guests_delete")
        val deleteFiles = booleanPreferencesKey("delete_files")
        val byPerson = booleanPreferencesKey("by_person")
        val visible = booleanPreferencesKey("visible")
        val deviceId = stringPreferencesKey("device_id")
        val key = stringPreferencesKey("pair_key")
        val host = stringPreferencesKey("pair_host")
        val port = intPreferencesKey("pair_port")
        val laptop = stringPreferencesKey("pair_laptop")
    }

    private inline fun <reified E : Enum<E>> Preferences.enum(key: Preferences.Key<String>, default: E): E =
        this[key]?.let { v -> enumValues<E>().firstOrNull { it.name == v } } ?: default

    private fun read(p: Preferences): AppSettings {
        val d = AppSettings()
        val key = p[K.key]
        val host = p[K.host]
        return AppSettings(
            theme = p.enum(K.theme, d.theme),
            palette = p.enum(K.palette, d.palette),
            textSize = p.enum(K.textSize, d.textSize),
            typeface = p.enum(K.typeface, d.typeface),
            backdrop = p.enum(K.backdrop, d.backdrop),
            windowStyle = p.enum(K.windowStyle, d.windowStyle),
            autoSavePhotos = p[K.autoSavePhotos] ?: d.autoSavePhotos,
            autoSaveFiles = p[K.autoSaveFiles] ?: d.autoSaveFiles,
            autoCopyText = p[K.autoCopyText] ?: d.autoCopyText,
            imageQuality = p.enum(K.imageQuality, d.imageQuality),
            zipMultiple = p[K.zipMultiple] ?: d.zipMultiple,
            askSave = p[K.askSave] ?: d.askSave,
            updateCheck = p[K.updateCheck] ?: d.updateCheck,
            notify = p[K.notify] ?: d.notify,
            vibrate = p[K.vibrate] ?: d.vibrate,
            background = p[K.background] ?: d.background,
            myName = p[K.myName] ?: d.myName,
            roomKey = p[K.roomKey] ?: d.roomKey,
            keepHistory = p[K.keepHistory] ?: d.keepHistory,
            keepFor = p.enum(K.keepFor, d.keepFor),
            guestsDelete = p[K.guestsDelete] ?: d.guestsDelete,
            deleteFiles = p[K.deleteFiles] ?: d.deleteFiles,
            byPerson = p[K.byPerson] ?: d.byPerson,
            visible = p[K.visible] ?: d.visible,
            deviceId = p[K.deviceId] ?: d.deviceId,
            pairing = if (key != null && host != null)
                Pairing.fromStored(key, host, p[K.port] ?: Pairing.DEFAULT_PORT, p[K.laptop] ?: "")
            else null,
        )
    }

    /** Loaded synchronously once at start so the first frame already knows the theme and pairing. */
    val state: StateFlow<AppSettings> = ds.data.map(::read).stateIn(
        scope, SharingStarted.Eagerly, runBlocking { read(ds.data.first()) }
    )

    val current: AppSettings get() = state.value

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        ds.edit { p ->
            val s = transform(read(p))
            p[K.theme] = s.theme.name
            p[K.palette] = s.palette.name
            p[K.textSize] = s.textSize.name
            p[K.typeface] = s.typeface.name
            p[K.backdrop] = s.backdrop.name
            p[K.windowStyle] = s.windowStyle.name
            p[K.autoSavePhotos] = s.autoSavePhotos
            p[K.autoSaveFiles] = s.autoSaveFiles
            p[K.autoCopyText] = s.autoCopyText
            p[K.imageQuality] = s.imageQuality.name
            p[K.zipMultiple] = s.zipMultiple
            p[K.askSave] = s.askSave
            p[K.updateCheck] = s.updateCheck
            p[K.notify] = s.notify
            p[K.vibrate] = s.vibrate
            p[K.background] = s.background
            p[K.myName] = s.myName
            p[K.roomKey] = s.roomKey
            p[K.keepHistory] = s.keepHistory
            p[K.keepFor] = s.keepFor.name
            p[K.guestsDelete] = s.guestsDelete
            p[K.deleteFiles] = s.deleteFiles
            p[K.byPerson] = s.byPerson
            p[K.visible] = s.visible
            p[K.deviceId] = s.deviceId
            val pairing = s.pairing
            if (pairing == null) {
                p.remove(K.key); p.remove(K.host); p.remove(K.port); p.remove(K.laptop)
            } else {
                p[K.key] = pairing.keyB64
                p[K.host] = pairing.host
                p[K.port] = pairing.port
                p[K.laptop] = pairing.laptop
            }
        }
    }

    suspend fun resetAppearance() = update {
        val d = AppSettings()
        it.copy(theme = d.theme, palette = d.palette, textSize = d.textSize, typeface = d.typeface,
            backdrop = d.backdrop, windowStyle = d.windowStyle)
    }
}

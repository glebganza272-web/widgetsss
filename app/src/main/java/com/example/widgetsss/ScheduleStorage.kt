package com.example.widgetsss

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.time.LocalDate
import java.util.UUID

data class ScheduleItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val startTime: String,
    val endTime: String,
    val dayOfWeek: Int,
    val isRecurring: Boolean = true,
    val specificDate: String? = null
)

enum class GlassThemePreset(
    val id: String,
    val title: String,
    val mainBgHex: Long,
    val sidebarBgHex: Long,
    val borderHex: Long,
    val accentHex: Long,
    val previewHex: Long
) {
    AMBER("amber", "Янтарь", 0x993B2F23, 0x38FFFFFF, 0x55FFFFFF, 0xFFFFD54F, 0xFFD99B52),
    OCEAN("ocean", "Океан", 0x99162D42, 0x337CC6FE, 0x5589CFF0, 0xFF4FC3F7, 0xFF4FC3F7),
    EMERALD("emerald", "Изумруд", 0x9916382B, 0x336EE7B7, 0x556EE7B7, 0xFF34D399, 0xFF34D399),
    ROSE("rose", "Закат", 0x993D1E2D, 0x33FDA4AF, 0x55FDA4AF, 0xFFFB7185, 0xFFFB7185),
    LAVENDER("lavender", "Лаванда", 0x992C2245, 0x33C4B5FD, 0x55C4B5FD, 0xFFA78BFA, 0xFFA78BFA),
    GRAPHITE("graphite", "Графит", 0xAA1E1E24, 0x2EFFFFFF, 0x4DFFFFFF, 0xFFE2E8F0, 0xFF64748B)
}

object ScheduleRepository {
    private const val PREFS_NAME = "schedule_prefs"
    private const val KEY_ITEMS = "schedule_items"
    private const val KEY_THEME = "widget_glass_theme"
    private val gson = Gson()

    fun getAllItems(context: Context): List<ScheduleItem> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_ITEMS, null) ?: return getSampleData()
        val type = object : TypeToken<List<ScheduleItem>>() {}.type
        return gson.fromJson(json, type)
    }

    fun saveItems(context: Context, items: List<ScheduleItem>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_ITEMS, gson.toJson(items)).apply()
    }

    fun getWidgetTheme(context: Context): GlassThemePreset {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedId = prefs.getString(KEY_THEME, GlassThemePreset.AMBER.id)
        return GlassThemePreset.entries.find { it.id == savedId } ?: GlassThemePreset.AMBER
    }

    fun saveWidgetTheme(context: Context, theme: GlassThemePreset) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_THEME, theme.id).apply()
    }

    fun getItemsForDate(context: Context, date: LocalDate): List<ScheduleItem> {
        val dayOfWeek = date.dayOfWeek.value
        val dateString = date.toString()

        return getAllItems(context)
            .filter { item ->
                if (item.isRecurring) {
                    item.dayOfWeek == dayOfWeek
                } else {
                    item.specificDate == dateString
                }
            }
            .sortedBy { it.startTime }
    }

    private fun getSampleData(): List<ScheduleItem> = listOf(
        ScheduleItem(
            title = "Утренняя рутина",
            startTime = "08:30",
            endTime = "09:15",
            dayOfWeek = LocalDate.now().dayOfWeek.value,
            isRecurring = true
        ),
        ScheduleItem(
            title = "Основные задачи",
            startTime = "10:00",
            endTime = "13:00",
            dayOfWeek = LocalDate.now().dayOfWeek.value,
            isRecurring = true
        ),
        ScheduleItem(
            title = "Встреча (только сегодня)",
            startTime = "15:00",
            endTime = "16:00",
            dayOfWeek = LocalDate.now().dayOfWeek.value,
            isRecurring = false,
            specificDate = LocalDate.now().toString()
        )
    )
}
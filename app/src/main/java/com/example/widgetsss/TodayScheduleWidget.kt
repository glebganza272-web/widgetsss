package com.example.widgetsss

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.*
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class TodayScheduleWidget : GlanceAppWidget() {

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    companion object {
        val PAGE_OFFSET_KEY = intPreferencesKey("page_offset")
        val DELTA_PARAM = ActionParameters.Key<Int>("delta")
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // Планируем следующее точное обновление по таймеру
        WidgetScheduler.scheduleNextUpdate(context)

        val today = LocalDate.now()
        val now = LocalTime.now()
        val items = ScheduleRepository.getItemsForDate(context, today)
        val theme = ScheduleRepository.getWidgetTheme(context)

        provideContent {
            val prefs = currentState<Preferences>()
            val offset = prefs[PAGE_OFFSET_KEY] ?: 0
            val state = calculateScheduleState(items, now, offset)

            GlassScheduleWidgetContent(
                date = today,
                now = now,
                state = state,
                theme = theme
            )
        }
    }

    private data class WidgetScheduleState(
        val mainHeader: String,
        val mainTitle: String,
        val mainSubtitle: String,
        val mainTimeRange: String,
        val countdownText: String,
        val rightNowTitle: String,
        val rightNowSub: String,
        val nextTitle: String,
        val nextTime: String,
        val pageIndicator: String,
        val hasMultipleItems: Boolean,
        val isManualBrowse: Boolean
    )

    private fun parseTimeSafe(timeStr: String): LocalTime? {
        return try {
            val parts = timeStr.trim().split(":")
            LocalTime.of(parts[0].toInt(), parts[1].toInt())
        } catch (e: Exception) {
            null
        }
    }

    private fun calculateScheduleState(
        items: List<ScheduleItem>,
        now: LocalTime,
        offset: Int
    ): WidgetScheduleState {
        if (items.isEmpty()) {
            return WidgetScheduleState(
                mainHeader = "РАСПИСАНИЕ",
                mainTitle = "Свободный день",
                mainSubtitle = "Запланированных дел нет",
                mainTimeRange = "--:--",
                countdownText = "отдыхайте",
                rightNowTitle = "Свободное время",
                rightNowSub = "Весь день",
                nextTitle = "Нет задач",
                nextTime = "",
                pageIndicator = "",
                hasMultipleItems = false,
                isManualBrowse = false
            )
        }

        val parsed = items.mapNotNull { item ->
            val start = parseTimeSafe(item.startTime)
            val end = parseTimeSafe(item.endTime)
            if (start != null && end != null) Triple(item, start, end) else null
        }.sortedBy { it.second }

        if (parsed.isEmpty()) {
            val first = items.first()
            return WidgetScheduleState(
                mainHeader = "ЗАДАЧА",
                mainTitle = first.title,
                mainSubtitle = "На сегодня",
                mainTimeRange = "${first.startTime} — ${first.endTime}",
                countdownText = "",
                rightNowTitle = first.title,
                rightNowSub = "",
                nextTitle = "Конец дня",
                nextTime = "",
                pageIndicator = "1/${items.size}",
                hasMultipleItems = items.size > 1,
                isManualBrowse = false
            )
        }

        // Определяем базовый индекс (что идет сейчас или что будет следующим)
        val currentIdx = parsed.indexOfFirst { (_, start, end) -> !now.isBefore(start) && now.isBefore(end) }
        val nextIdx = parsed.indexOfFirst { (_, start, _) -> now.isBefore(start) }

        val baseIndex = when {
            currentIdx != -1 -> currentIdx
            nextIdx != -1 -> nextIdx
            else -> parsed.lastIndex
        }

        // Применяем смещение от кнопок листания (‹ / ›) по кругу
        val size = parsed.size
        val targetIndex = ((baseIndex + offset) % size + size) % size
        val isManual = (offset % size) != 0

        val (targetItem, targetStart, targetEnd) = parsed[targetIndex]
        val afterTarget = parsed.getOrNull(targetIndex + 1)?.first

        // Статус выбранной карточки относительно текущего времени
        val (headerLabel, countdownLabel) = when {
            !now.isBefore(targetStart) && now.isBefore(targetEnd) -> {
                val minsLeft = Duration.between(now, targetEnd).toMinutes().coerceAtLeast(1)
                "СЕЙЧАС ИДЁТ" to "осталось $minsLeft мин"
            }
            now.isBefore(targetStart) -> {
                val minsToStart = Duration.between(now, targetStart).toMinutes()
                val timeStr = if (minsToStart < 60) "через $minsToStart мин"
                else "через ${minsToStart / 60} ч ${minsToStart % 60} мин"
                (if (isManual) "ПЛАН #${targetIndex + 1}" else "СЛЕДУЮЩЕЕ") to timeStr
            }
            else -> {
                "ЗАВЕРШЕНО" to "прошло"
            }
        }

        // Правая колонка всегда показывает реальное "СЕЙЧАС" и следующее за выбранным событие
        val realNowTitle = if (currentIdx != -1) parsed[currentIdx].first.title else "Свободное время"
        val realNowSub = when {
            currentIdx != -1 -> "до ${parsed[currentIdx].first.endTime}"
            nextIdx != -1 -> "до ${parsed[nextIdx].first.startTime}"
            else -> "Дела завершены"
        }

        return WidgetScheduleState(
            mainHeader = headerLabel,
            mainTitle = targetItem.title,
            mainSubtitle = if (targetItem.isRecurring) "По расписанию недели" else "Разовая задача",
            mainTimeRange = "${targetItem.startTime} — ${targetItem.endTime}",
            countdownText = countdownLabel,
            rightNowTitle = realNowTitle,
            rightNowSub = realNowSub,
            nextTitle = afterTarget?.title ?: "Конец дня",
            nextTime = afterTarget?.let { "${it.startTime} — ${it.endTime}" } ?: "Больше дел нет",
            pageIndicator = "${targetIndex + 1}/$size",
            hasMultipleItems = size > 1,
            isManualBrowse = isManual
        )
    }

    @Composable
    private fun GlassScheduleWidgetContent(
        date: LocalDate,
        now: LocalTime,
        state: WidgetScheduleState,
        theme: GlassThemePreset
    ) {
        val outerBorderColor = ColorProvider(Color(theme.borderHex))
        val glassMainBg = ColorProvider(Color(theme.mainBgHex))
        val glassSidebarBg = ColorProvider(Color(theme.sidebarBgHex))
        val badgeBg = ColorProvider(Color(0x38FFFFFF))
        val navBtnBg = ColorProvider(Color(0x2EFFFFFF))
        val textPrimary = ColorProvider(Color(0xFFFFFFFF))
        val textSecondary = ColorProvider(Color(0xD9FFFFFF))
        val textMuted = ColorProvider(Color(0xA6FFFFFF))
        val accentDot = ColorProvider(Color(theme.accentHex))

        val dateFormatter = DateTimeFormatter.ofPattern("EE, d MMM", Locale("ru"))
        val headerDate = date.format(dateFormatter).replaceFirstChar { it.uppercase() }

        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(outerBorderColor)
                .cornerRadius(26.dp)
                .padding(1.dp)
        ) {
            Row(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(glassMainBg)
                    .cornerRadius(25.dp)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // ЛЕВАЯ КОЛОНКА
                Column(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .fillMaxHeight()
                        .padding(end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Верхняя панель: заголовок + кнопки перелистывания событий
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = state.mainHeader,
                            style = TextStyle(
                                color = accentDot,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            modifier = GlanceModifier.clickable(
                                actionRunCallback<ResetPageAction>()
                            )
                        )
                        Spacer(modifier = GlanceModifier.defaultWeight())

                        if (state.hasMultipleItems) {
                            // Кнопка НАЗАД (‹)
                            Box(
                                modifier = GlanceModifier
                                    .size(22.dp)
                                    .background(navBtnBg)
                                    .cornerRadius(11.dp)
                                    .clickable(
                                        actionRunCallback<ChangePageAction>(
                                            actionParametersOf(DELTA_PARAM to -1)
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "‹",
                                    style = TextStyle(
                                        color = textPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }

                            Spacer(modifier = GlanceModifier.width(4.dp))

                            Text(
                                text = state.pageIndicator,
                                style = TextStyle(
                                    color = if (state.isManualBrowse) accentDot else textMuted,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                modifier = GlanceModifier.clickable(
                                    actionRunCallback<ResetPageAction>()
                                )
                            )

                            Spacer(modifier = GlanceModifier.width(4.dp))

                            // Кнопка ВПЕРЁД (›)
                            Box(
                                modifier = GlanceModifier
                                    .size(22.dp)
                                    .background(navBtnBg)
                                    .cornerRadius(11.dp)
                                    .clickable(
                                        actionRunCallback<ChangePageAction>(
                                            actionParametersOf(DELTA_PARAM to 1)
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "›",
                                    style = TextStyle(
                                        color = textPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }
                        } else {
                            Text(
                                text = headerDate,
                                style = TextStyle(color = textMuted, fontSize = 10.sp)
                            )
                        }
                    }

                    Spacer(modifier = GlanceModifier.height(8.dp))

                    // Контент события (клик открывает приложение)
                    Column(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .clickable(actionStartActivity<MainActivity>())
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = GlanceModifier
                                    .size(28.dp)
                                    .background(badgeBg)
                                    .cornerRadius(14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "✦",
                                    style = TextStyle(color = accentDot, fontSize = 13.sp)
                                )
                            }
                            Spacer(modifier = GlanceModifier.width(8.dp))
                            Column {
                                Text(
                                    text = state.mainTitle,
                                    style = TextStyle(
                                        color = textPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    maxLines = 1
                                )
                                Text(
                                    text = "$headerDate • ${state.mainSubtitle}",
                                    style = TextStyle(
                                        color = textMuted,
                                        fontSize = 10.sp
                                    ),
                                    maxLines = 1
                                )
                            }
                        }

                        Spacer(modifier = GlanceModifier.height(8.dp))

                        Text(
                            text = state.mainTimeRange,
                            style = TextStyle(
                                color = textPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )

                        Spacer(modifier = GlanceModifier.height(2.dp))

                        Text(
                            text = state.countdownText,
                            style = TextStyle(
                                color = textSecondary,
                                fontSize = 12.sp
                            ),
                            maxLines = 1
                        )
                    }
                }

                // ПРАВАЯ КОЛОНКА (Сайдбар)
                Column(
                    modifier = GlanceModifier
                        .width(122.dp)
                        .fillMaxHeight()
                        .background(glassSidebarBg)
                        .cornerRadius(18.dp)
                        .padding(10.dp)
                        .clickable(actionStartActivity<MainActivity>()),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = GlanceModifier
                                .size(6.dp)
                                .background(accentDot)
                                .cornerRadius(3.dp)
                        ) {}
                        Spacer(modifier = GlanceModifier.width(5.dp))
                        Text(
                            text = "СЕЙЧАС",
                            style = TextStyle(
                                color = textSecondary,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                    Spacer(modifier = GlanceModifier.height(3.dp))
                    Text(
                        text = state.rightNowTitle,
                        style = TextStyle(
                            color = textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                    Text(
                        text = state.rightNowSub,
                        style = TextStyle(
                            color = textMuted,
                            fontSize = 10.sp
                        ),
                        maxLines = 1
                    )

                    Spacer(modifier = GlanceModifier.height(8.dp))

                    Box(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(ColorProvider(Color(0x33FFFFFF)))
                    ) {}

                    Spacer(modifier = GlanceModifier.height(8.dp))

                    Text(
                        text = "ДАЛЬШЕ",
                        style = TextStyle(
                            color = textSecondary,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Spacer(modifier = GlanceModifier.height(3.dp))
                    Text(
                        text = state.nextTitle,
                        style = TextStyle(
                            color = textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                    if (state.nextTime.isNotEmpty()) {
                        Text(
                            text = state.nextTime,
                            style = TextStyle(
                                color = textMuted,
                                fontSize = 10.sp
                            ),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

class ChangePageAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val delta = parameters[TodayScheduleWidget.DELTA_PARAM] ?: 1
        updateAppWidgetState(context, glanceId) { prefs ->
            val current = prefs[TodayScheduleWidget.PAGE_OFFSET_KEY] ?: 0
            prefs[TodayScheduleWidget.PAGE_OFFSET_KEY] = current + delta
        }
        TodayScheduleWidget().update(context, glanceId)
    }
}

class ResetPageAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        updateAppWidgetState(context, glanceId) { prefs ->
            prefs[TodayScheduleWidget.PAGE_OFFSET_KEY] = 0
        }
        TodayScheduleWidget().update(context, glanceId)
    }
}

class TodayScheduleWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayScheduleWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetScheduler.scheduleNextUpdate(context)
    }
}
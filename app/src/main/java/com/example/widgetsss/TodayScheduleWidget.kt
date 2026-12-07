package com.example.widgetsss

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.*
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

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val today = LocalDate.now()
        val now = LocalTime.now()
        val items = ScheduleRepository.getItemsForDate(context, today)
        val theme = ScheduleRepository.getWidgetTheme(context)
        val state = calculateScheduleState(items, now)

        provideContent {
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
        val nextTime: String
    )

    private fun parseTimeSafe(timeStr: String): LocalTime? {
        return try {
            val parts = timeStr.trim().split(":")
            LocalTime.of(parts[0].toInt(), parts[1].toInt())
        } catch (e: Exception) {
            null
        }
    }

    private fun calculateScheduleState(items: List<ScheduleItem>, now: LocalTime): WidgetScheduleState {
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
                nextTime = ""
            )
        }

        val parsed = items.mapNotNull { item ->
            val start = parseTimeSafe(item.startTime)
            val end = parseTimeSafe(item.endTime)
            if (start != null && end != null) Triple(item, start, end) else null
        }.sortedBy { it.second }

        val currentIndex = parsed.indexOfFirst { (_, start, end) ->
            !now.isBefore(start) && now.isBefore(end)
        }

        if (currentIndex != -1) {
            val (current, _, end) = parsed[currentIndex]
            val minsLeft = Duration.between(now, end).toMinutes().coerceAtLeast(1)
            val afterCurrent = parsed.getOrNull(currentIndex + 1)?.first

            return WidgetScheduleState(
                mainHeader = "СЕЙЧАС ИДЁТ",
                mainTitle = current.title,
                mainSubtitle = if (current.isRecurring) "По расписанию недели" else "Разовая задача",
                mainTimeRange = "${current.startTime} — ${current.endTime}",
                countdownText = "осталось $minsLeft мин",
                rightNowTitle = current.title,
                rightNowSub = "до ${current.endTime}",
                nextTitle = afterCurrent?.title ?: "Свободно",
                nextTime = afterCurrent?.let { "${it.startTime} — ${it.endTime}" } ?: "Больше дел нет"
            )
        }

        val nextIndex = parsed.indexOfFirst { (_, start, _) -> now.isBefore(start) }
        if (nextIndex != -1) {
            val (next, start, _) = parsed[nextIndex]
            val minsToStart = Duration.between(now, start).toMinutes()
            val countdown = when {
                minsToStart < 60 -> "через $minsToStart мин"
                else -> "через ${minsToStart / 60} ч ${minsToStart % 60} мин"
            }
            val afterNext = parsed.getOrNull(nextIndex + 1)?.first

            return WidgetScheduleState(
                mainHeader = "СЛЕДУЮЩЕЕ",
                mainTitle = next.title,
                mainSubtitle = if (next.isRecurring) "По расписанию недели" else "Разовая задача",
                mainTimeRange = "${next.startTime} — ${next.endTime}",
                countdownText = countdown,
                rightNowTitle = "Свободное время",
                rightNowSub = "Перерыв до ${next.startTime}",
                nextTitle = afterNext?.title ?: "Конец дня",
                nextTime = afterNext?.let { "${it.startTime} — ${it.endTime}" } ?: "После ${next.endTime}"
            )
        }

        val last = parsed.last().first
        return WidgetScheduleState(
            mainHeader = "ИТОГИ ДНЯ",
            mainTitle = "Всё выполнено",
            mainSubtitle = "Последнее: ${last.title}",
            mainTimeRange = "Завершено",
            countdownText = "до завтра",
            rightNowTitle = "Свободное время",
            rightNowSub = "Дела на сегодня всё",
            nextTitle = "Завтра",
            nextTime = "Смотреть в приложении"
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
        val textPrimary = ColorProvider(Color(0xFFFFFFFF))
        val textSecondary = ColorProvider(Color(0xD9FFFFFF))
        val textMuted = ColorProvider(Color(0xA6FFFFFF))
        val accentDot = ColorProvider(Color(theme.accentHex))

        val dateFormatter = DateTimeFormatter.ofPattern("EE, d MMM", Locale("ru"))
        val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")
        val headerDate = "${date.format(dateFormatter).replaceFirstChar { it.uppercase() }} • ${now.format(timeFormatter)}"

        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(outerBorderColor)
                .cornerRadius(26.dp)
                .padding(1.dp)
                .clickable(actionStartActivity<MainActivity>())
        ) {
            Row(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(glassMainBg)
                    .cornerRadius(25.dp)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .fillMaxHeight()
                        .padding(end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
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
                            )
                        )
                        Spacer(modifier = GlanceModifier.defaultWeight())
                        Text(
                            text = headerDate,
                            style = TextStyle(
                                color = textMuted,
                                fontSize = 10.sp
                            )
                        )
                    }

                    Spacer(modifier = GlanceModifier.height(10.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = GlanceModifier
                                .size(30.dp)
                                .background(badgeBg)
                                .cornerRadius(15.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "✦",
                                style = TextStyle(color = accentDot, fontSize = 14.sp)
                            )
                        }
                        Spacer(modifier = GlanceModifier.width(10.dp))
                        Column {
                            Text(
                                text = state.mainTitle,
                                style = TextStyle(
                                    color = textPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                            Text(
                                text = state.mainSubtitle,
                                style = TextStyle(
                                    color = textMuted,
                                    fontSize = 10.sp
                                ),
                                maxLines = 1
                            )
                        }
                    }

                    Spacer(modifier = GlanceModifier.height(10.dp))

                    Text(
                        text = state.mainTimeRange,
                        style = TextStyle(
                            color = textPrimary,
                            fontSize = 21.sp,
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

                Column(
                    modifier = GlanceModifier
                        .width(126.dp)
                        .fillMaxHeight()
                        .background(glassSidebarBg)
                        .cornerRadius(18.dp)
                        .padding(10.dp),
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

                    Spacer(modifier = GlanceModifier.height(10.dp))

                    Box(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(ColorProvider(Color(0x33FFFFFF)))
                    ) {}

                    Spacer(modifier = GlanceModifier.height(10.dp))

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

class TodayScheduleWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayScheduleWidget()
}
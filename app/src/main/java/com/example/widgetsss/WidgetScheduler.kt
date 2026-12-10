package com.example.widgetsss

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

object WidgetScheduler {

    fun scheduleNextUpdate(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val items = ScheduleRepository.getItemsForDate(context, today)

        val candidateTimes = mutableListOf<LocalDateTime>()

        // Добавляем время начала и окончания всех сегодняшних задач
        for (item in items) {
            parseTime(item.startTime)?.let { candidateTimes.add(today.atTime(it)) }
            parseTime(item.endTime)?.let { candidateTimes.add(today.atTime(it)) }
        }

        // Добавляем начало следующего дня (00:01) и страховочное обновление через 15 минут
        candidateTimes.add(today.plusDays(1).atTime(0, 1))
        candidateTimes.add(now.plusMinutes(15))

        // Выбираем ближайшее время в будущем
        val nextTrigger = candidateTimes
            .filter { it.isAfter(now.plusSeconds(2)) }
            .minOrNull() ?: now.plusMinutes(15)

        val triggerMillis = nextTrigger.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

        val intent = Intent(context, ScheduleAlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            1001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (alarmManager.canScheduleExactAlarms()) {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
                } else {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
                }
            } else {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
            }
        } catch (e: Exception) {
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
        }
    }

    private fun parseTime(timeStr: String): LocalTime? {
        return try {
            val parts = timeStr.trim().split(":")
            LocalTime.of(parts[0].toInt(), parts[1].toInt())
        } catch (e: Exception) {
            null
        }
    }
}

class ScheduleAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                TodayScheduleWidget().updateAll(context)
                WidgetScheduler.scheduleNextUpdate(context)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
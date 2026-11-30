package com.vidrierapp.server.domain.shop

import com.vidrierapp.server.model.FrequencyMetricResponse
import com.vidrierapp.server.model.HourlyMetricResponse

object MetricMapping {
    private val frequencyNames = mapOf(
        "DAILY" to "DIARIA",
        "WEEKLY" to "SEMANAL",
        "MONTHLY" to "MENSUAL",
        "OCCASIONAL" to "OCASIONAL"
    )
    private val weekdayNames =
        listOf("SUNDAY", "MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY")

    fun frequencyCounts(items: List<FrequencyMetricResponse>): Map<String, Int> =
        items.associate { (frequencyNames[it.frequency] ?: it.frequency) to it.voteCount }

    fun votesByWeekday(items: List<HourlyMetricResponse>): Map<String, Int> =
        items.groupBy { weekdayNames[it.dayOfWeek.coerceIn(0, 6)] }
            .mapValues { it.value.sumOf { item -> item.voteCount } }

    fun votesByTimeSlot(items: List<HourlyMetricResponse>): Map<String, Int> =
        items.groupBy { timeSlot(it.hourBucket) }
            .mapValues { it.value.sumOf { item -> item.voteCount } }

    private fun timeSlot(hour: Int): String = when (hour) {
        in 5..11 -> "MORNING"; in 12..19 -> "AFTERNOON"; else -> "NIGHT"
    }
}

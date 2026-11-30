package com.vidrierapp.server.ports.analytics

import com.vidrierapp.server.model.ZoneSummaryResponse

interface AnalyticsRepository {
    fun refreshAggregates(): Boolean
    fun zoneSummaries(): List<ZoneSummaryResponse>
}

package com.vidrierapp.server.service

import com.vidrierapp.server.ports.analytics.AnalyticsRepository
import com.vidrierapp.server.ports.shop.ShopAdministrationRepository
import com.vidrierapp.server.ports.subscription.SubscriptionRepository
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

private const val AGGREGATES_REFRESH_SECONDS = 30L

class MaintenanceWorker(
    private val shops: ShopAdministrationRepository,
    private val subscriptions: SubscriptionRepository,
    private val analytics: AnalyticsRepository,
) {
    private val executor = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "vidrierapp-maintenance").apply { isDaemon = true }
    }

    fun start() {
        executor.scheduleAtFixedRate(
            { runCatching { shops.expireStaleShops(); subscriptions.expireAccessStatuses() } },
            1,
            60,
            TimeUnit.MINUTES,
        )
        executor.scheduleWithFixedDelay(
            { runCatching { analytics.refreshAggregates() } },
            AGGREGATES_REFRESH_SECONDS,
            AGGREGATES_REFRESH_SECONDS,
            TimeUnit.SECONDS,
        )
    }
}

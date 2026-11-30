package com.vidrierapp.server.usecases

import com.vidrierapp.server.ports.analytics.AnalyticsRepository
import com.vidrierapp.server.ports.category.CategoryAdministrationRepository
import com.vidrierapp.server.ports.location.GeocodingGateway
import com.vidrierapp.server.ports.shop.ShopAdministrationRepository
import com.vidrierapp.server.ports.subscription.SubscriptionRepository
import com.vidrierapp.server.model.CreateShopRequest
import com.vidrierapp.server.model.MaintenanceRunResponse
import java.util.UUID

class AdminUseCases(
    private val shops: ShopAdministrationRepository,
    private val categories: CategoryAdministrationRepository,
    private val subscriptions: SubscriptionRepository,
    private val analytics: AnalyticsRepository,
    private val geocoding: GeocodingGateway,
) {
    fun zoneSummaries() = analytics.zoneSummaries()
    fun resolveLocation(placeId: String?, address: String?) = geocoding.resolve(placeId, address)
    fun createShop(request: CreateShopRequest) = shops.createShop(request.also {
        require(
            geocoding.validate(
                it.geoResolutionId,
                it.latitude,
                it.longitude,
                it.confirmFarLocation
            )
        ) {
            "Selected location is more than 150 meters from the resolved address; set confirmFarLocation to override"
        }
    }.copy(locationOverrideUsed = request.locationOverrideUsed || request.confirmFarLocation))

    fun updateShopStatus(shopId: UUID, status: String) = shops.updateShopStatus(shopId, status)
    fun runMaintenance() = MaintenanceRunResponse(
        shops.expireStaleShops(),
        subscriptions.expireAccessStatuses(),
        analytics.refreshAggregates()
    )

    fun addCategoryAlias(alias: String, canonicalSlug: String) =
        categories.addCategoryAlias(alias, canonicalSlug)

    fun unclassifiedCategories() = categories.unclassifiedCategories()
    fun reclassifyVotes(alias: String, canonicalSlug: String): Int {
        val updated = categories.reclassifyVotes(alias, canonicalSlug)
        analytics.refreshAggregates()
        return updated
    }
}

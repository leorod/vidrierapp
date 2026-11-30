package com.vidrierapp.server.usecases

import com.vidrierapp.server.ports.shop.ShopQueryRepository
import com.vidrierapp.server.ports.subscription.SubscriptionRepository
import com.vidrierapp.server.model.ReportRentedResponse
import com.vidrierapp.server.model.ShopDetailResponse
import com.vidrierapp.server.model.ShopSummaryResponse
import com.vidrierapp.server.domain.shop.Bounds
import java.util.UUID

class BrowseShopsUseCase(
    private val shops: ShopQueryRepository,
    private val subscriptions: SubscriptionRepository
) {
    fun list(category: String?, bounds: Bounds?): List<ShopSummaryResponse> =
        shops.shops(category, bounds)

    fun detail(shopId: UUID, username: String): ShopDetailResponse =
        shops.shopDetail(shopId, subscriptions.hasActiveAccess(username))
}

class ReportRentedUseCase(private val shops: ShopQueryRepository) {
    fun execute(shopId: UUID): ReportRentedResponse = shops.reportRented(shopId)
}

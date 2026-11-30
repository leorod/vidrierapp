package com.vidrierapp.server.ports.shop

import com.vidrierapp.server.model.CreateShopRequest
import com.vidrierapp.server.model.ReportRentedResponse
import com.vidrierapp.server.model.ShopDetailResponse
import com.vidrierapp.server.model.ShopSummaryResponse
import com.vidrierapp.server.domain.shop.Bounds
import java.util.UUID

interface ShopQueryRepository {
    fun shops(category: String?, bounds: Bounds?): List<ShopSummaryResponse>
    fun shopDetail(id: UUID, metricsAllowed: Boolean): ShopDetailResponse
    fun reportRented(id: UUID): ReportRentedResponse
}

interface ShopAdministrationRepository {
    fun createShop(request: CreateShopRequest): ShopSummaryResponse
    fun updateShopStatus(id: UUID, status: String)
    fun expireStaleShops(): Int
}

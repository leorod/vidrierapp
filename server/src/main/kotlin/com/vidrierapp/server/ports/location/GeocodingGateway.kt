package com.vidrierapp.server.ports.location

import com.vidrierapp.server.model.GeoResolveResponse

interface GeocodingGateway {
    fun resolve(placeId: String?, address: String?): GeoResolveResponse
    fun validate(
        resolutionId: String?,
        latitude: Double,
        longitude: Double,
        confirmFarLocation: Boolean
    ): Boolean
}

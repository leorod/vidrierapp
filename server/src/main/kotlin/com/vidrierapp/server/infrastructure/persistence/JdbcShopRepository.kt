package com.vidrierapp.server.infrastructure.persistence

import com.vidrierapp.server.domain.shop.Bounds
import com.vidrierapp.server.domain.shop.MetricMapping
import com.vidrierapp.server.model.CategoryMetricResponse
import com.vidrierapp.server.model.CreateShopRequest
import com.vidrierapp.server.model.FrequencyMetricResponse
import com.vidrierapp.server.model.HourlyMetricResponse
import com.vidrierapp.server.model.ReportRentedResponse
import com.vidrierapp.server.model.ShopDetailResponse
import com.vidrierapp.server.model.ShopSummaryResponse
import com.vidrierapp.server.ports.shop.ShopAdministrationRepository
import com.vidrierapp.server.ports.shop.ShopQueryRepository
import java.sql.Connection
import java.sql.ResultSet
import java.util.UUID
import javax.sql.DataSource

class JdbcShopRepository(private val dataSource: DataSource) : ShopQueryRepository,
    ShopAdministrationRepository {
    override fun shops(category: String?, bounds: Bounds?): List<ShopSummaryResponse> =
        dataSource.connection.use { connection ->
            val sql = buildString {
                append("SELECT s.id, s.address_text, s.status, ST_Y(s.location::geometry) latitude, ST_X(s.location::geometry) longitude, s.attributes, COALESCE(vs.vote_count, 0) vote_count, COALESCE(tc.label_es, vs.top_category) top_category FROM shops s LEFT JOIN mv_shop_vote_summary vs ON vs.shop_id = s.id LEFT JOIN categories tc ON tc.slug = vs.top_category WHERE s.status = 'AVAILABLE'")
                if (bounds != null) append(" AND s.location && ST_MakeEnvelope(?, ?, ?, ?, 4326)::geography")
                if (category != null) append(" AND EXISTS (SELECT 1 FROM votes v WHERE v.shop_id = s.id AND v.category = ?)")
                append(" ORDER BY s.id")
            }
            connection.prepareStatement(sql).use { statement ->
                var index = 1
                bounds?.let {
                    statement.setDouble(index++, it.lonMin); statement.setDouble(
                    index++,
                    it.latMin
                ); statement.setDouble(index++, it.lonMax); statement.setDouble(index++, it.latMax)
                }
                category?.let { statement.setString(index, it) }
                statement.executeQuery()
                    .use { results -> generateSequence { if (results.next()) results.toShopSummary() else null }.toList() }
            }
        }

    override fun shopDetail(id: UUID, metricsAllowed: Boolean): ShopDetailResponse =
        dataSource.connection.use { connection ->
            val shop =
                connection.prepareStatement("SELECT s.id, s.address_text, s.status, ST_Y(s.location::geometry) latitude, ST_X(s.location::geometry) longitude, s.attributes, COALESCE(vs.vote_count, 0) vote_count, vs.first_vote_at, vs.last_vote_at, COALESCE(tc.label_es, vs.top_category, '') top_category, COALESCE(vs.is_sample_sufficient, false) sufficient FROM shops s LEFT JOIN mv_shop_vote_summary vs ON vs.shop_id = s.id LEFT JOIN categories tc ON tc.slug = vs.top_category WHERE s.id = ?")
                    .use { statement ->
                        statement.setObject(1, id); statement.executeQuery()
                        .use { results -> if (!results.next()) throw NoSuchElementException("Shop not found"); results.toShopDetailBase() }
                    }
            if (!metricsAllowed || !shop.isSampleSufficient) return@use shop.copy(metricsAvailable = false)
            val frequency = query(
                connection,
                "SELECT frequency::text, COUNT(*) count FROM votes WHERE shop_id = ? AND frequency IS NOT NULL GROUP BY frequency ORDER BY count DESC",
                id
            ) { FrequencyMetricResponse(it.getString(1), it.getInt(2)) }
            val hourly = query(
                connection,
                "SELECT day_of_week, hour_bucket, vote_count FROM mv_shop_hourly_distribution WHERE shop_id = ? ORDER BY day_of_week, hour_bucket",
                id
            ) { HourlyMetricResponse(it.getInt(1), it.getInt(2), it.getInt(3)) }
            shop.copy(
                metricsAvailable = true,
                votes = query(
                    connection,
                    "SELECT v.category, COALESCE(c.label_es, v.category) label, COUNT(*) count FROM votes v LEFT JOIN categories c ON c.slug = v.category WHERE v.shop_id = ? AND v.category_status = 'CLASSIFIED' GROUP BY v.category, c.label_es ORDER BY count DESC",
                    id
                ) {
                    CategoryMetricResponse(
                        it.getString(1),
                        it.getString(2),
                        it.getInt(3),
                        it.getInt(3) * 100f / shop.totalVotes
                    )
                },
                frequency = frequency,
                hourlyDistribution = hourly,
                frequencyCounts = MetricMapping.frequencyCounts(frequency),
                votesByWeekday = MetricMapping.votesByWeekday(hourly),
                votesByTimeSlot = MetricMapping.votesByTimeSlot(hourly)
            )
        }

    override fun reportRented(id: UUID): ReportRentedResponse =
        dataSource.connection.use { connection ->
            connection.prepareStatement("UPDATE shops SET rented_report_count = rented_report_count + 1, status = CASE WHEN rented_report_count + 1 >= 3 AND status = 'AVAILABLE' THEN 'UNDER_REVIEW'::shop_status ELSE status END WHERE id = ? RETURNING rented_report_count, status::text")
                .use { statement ->
                    statement.setObject(1, id); statement.executeQuery().use { results ->
                    if (!results.next()) throw NoSuchElementException("Shop not found"); ReportRentedResponse(
                    id.toString(),
                    results.getInt(1),
                    listingStatusOf(results.getString(2))
                )
                }
                }
        }

    override fun createShop(request: CreateShopRequest): ShopSummaryResponse =
        dataSource.connection.use { connection ->
            require(request.latitude in -90.0..90.0 && request.longitude in -180.0..180.0) { "Invalid coordinates" }
            val attributes =
                "{\"neighborhood\":\"${jsonEscape(request.neighborhood)}\",\"surface_m2\":${request.surfaceAreaM2},\"rental_price\":\"${
                    jsonEscape(request.rentalPrice)
                }\",\"agency\":\"${jsonEscape(request.agency)}\",\"phone\":\"${jsonEscape(request.contactPhone)}\",\"email\":\"${
                    jsonEscape(
                        request.contactEmail
                    )
                }\"}"
            val id = UUID.randomUUID()
            connection.prepareStatement("INSERT INTO shops (id, address_text, place_id, location, location_override_used, attributes, created_by) VALUES (?, ?, ?, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, ?, ?::jsonb, 'admin')")
                .use { statement ->
                    statement.setObject(1, id); statement.setString(
                    2,
                    request.address
                ); statement.setString(3, request.placeId); statement.setDouble(
                    4,
                    request.longitude
                ); statement.setDouble(5, request.latitude); statement.setBoolean(
                    6,
                    request.locationOverrideUsed
                ); statement.setString(7, attributes); statement.executeUpdate()
                }
            ShopSummaryResponse(
                id.toString(),
                request.address,
                request.neighborhood,
                request.latitude,
                request.longitude,
                request.surfaceAreaM2,
                request.rentalPrice,
                status = "AVAILABLE",
                listingStatus = "ACTIVE"
            )
        }

    override fun updateShopStatus(id: UUID, status: String) =
        dataSource.connection.use { connection ->
            require(
                status in setOf(
                    "AVAILABLE",
                    "UNDER_REVIEW",
                    "RENTED"
                )
            ) { "Invalid shop status" }
            connection.prepareStatement("UPDATE shops SET status = ?::shop_status, last_verified_at = CASE WHEN ? = 'AVAILABLE' THEN NOW() ELSE last_verified_at END, updated_by = 'admin' WHERE id = ?")
                .use { statement ->
                    statement.setString(1, status); statement.setString(
                    2,
                    status
                ); statement.setObject(
                    3,
                    id
                ); if (statement.executeUpdate() == 0) throw NoSuchElementException("Shop not found")
                }
        }

    override fun expireStaleShops(): Int = dataSource.connection.use {
        it.prepareStatement("UPDATE shops SET status = 'UNDER_REVIEW', updated_by = 'maintenance' WHERE status = 'AVAILABLE' AND last_verified_at < NOW() - INTERVAL '60 days'")
            .use { statement -> statement.executeUpdate() }
    }
}

private fun <T> query(
    connection: Connection,
    sql: String,
    id: UUID,
    mapper: (ResultSet) -> T
): List<T> = connection.prepareStatement(sql).use { statement ->
    statement.setObject(1, id); statement.executeQuery()
    .use { results -> buildList { while (results.next()) add(mapper(results)) } }
}

private fun ResultSet.toShopSummary(): ShopSummaryResponse {
    val attributes = getString("attributes")
    return ShopSummaryResponse(
        getObject("id").toString(),
        getString("address_text"),
        jsonString(attributes, "neighborhood"),
        getDouble("latitude"),
        getDouble("longitude"),
        jsonInt(attributes, "surface_m2"),
        jsonString(attributes, "rental_price"),
        getString("top_category")?.takeIf { it.isNotBlank() },
        getInt("vote_count"),
        getString("status"),
        listingStatusOf(getString("status"))
    )
}

private fun ResultSet.toShopDetailBase(): ShopDetailResponse {
    val attributes = getString("attributes")
    return ShopDetailResponse(
        getObject("id").toString(),
        getString("address_text"),
        jsonString(attributes, "neighborhood"),
        getDouble("latitude"),
        getDouble("longitude"),
        jsonInt(attributes, "surface_m2"),
        jsonString(attributes, "rental_price"),
        getString("top_category").takeIf { it.isNotBlank() },
        getInt("vote_count"),
        getString("status"),
        getObject("first_vote_at", java.time.OffsetDateTime::class.java)?.toInstant()
            ?.toEpochMilli(),
        getObject("last_vote_at", java.time.OffsetDateTime::class.java)?.toInstant()
            ?.toEpochMilli(),
        getBoolean("sufficient"),
        false,
        contactAgency = jsonString(attributes, "agency"),
        contactPhone = jsonString(attributes, "phone"),
        contactEmail = jsonString(attributes, "email"),
        listingStatus = listingStatusOf(getString("status"))
    )
}

private fun listingStatusOf(status: String) = if (status == "AVAILABLE") "ACTIVE" else status
private fun jsonString(json: String, key: String) =
    "\"$key\"\\s*:\\s*\"([^\"]*)\"".toRegex().find(json)?.groupValues?.get(1) ?: ""

private fun jsonInt(json: String, key: String) =
    "\"$key\"\\s*:\\s*(\\d+)".toRegex().find(json)?.groupValues?.get(1)?.toIntOrNull() ?: 0

private fun jsonEscape(value: String) = value.replace("\\", "\\\\").replace("\"", "\\\"")

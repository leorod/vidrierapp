package com.vidrierapp.server.infrastructure.persistence

import com.vidrierapp.server.model.ZoneSummaryResponse
import com.vidrierapp.server.ports.analytics.AnalyticsRepository
import javax.sql.DataSource

class JdbcAnalyticsRepository(private val dataSource: DataSource) : AnalyticsRepository {
    override fun refreshAggregates(): Boolean = dataSource.connection.use { connection ->
        connection.createStatement().use {
            it.execute("REFRESH MATERIALIZED VIEW CONCURRENTLY mv_shop_vote_summary"); it.execute("REFRESH MATERIALIZED VIEW CONCURRENTLY mv_shop_hourly_distribution")
        }; true
    }

    override fun zoneSummaries(): List<ZoneSummaryResponse> =
        dataSource.connection.use { connection ->
            connection.prepareStatement("SELECT COALESCE(s.attributes->>'neighborhood', 'Sin barrio') neighborhood, COUNT(v.id)::int total_votes, COUNT(DISTINCT s.id) FILTER (WHERE v.id IS NOT NULL)::int shops_with_votes, MODE() WITHIN GROUP (ORDER BY v.category) FILTER (WHERE v.category_status = 'CLASSIFIED') top_category FROM shops s LEFT JOIN votes v ON v.shop_id = s.id GROUP BY COALESCE(s.attributes->>'neighborhood', 'Sin barrio') ORDER BY total_votes DESC")
                .use { statement ->
                    statement.executeQuery().use { results ->
                        buildList {
                            while (results.next()) add(
                                ZoneSummaryResponse(
                                    results.getString(1),
                                    results.getInt(2),
                                    results.getInt(3),
                                    results.getString(4)
                                )
                            )
                        }
                    }
                }
        }
}

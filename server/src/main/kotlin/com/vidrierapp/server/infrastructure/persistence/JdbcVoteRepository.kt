package com.vidrierapp.server.infrastructure.persistence

import com.vidrierapp.server.domain.vote.DuplicateVoteException
import com.vidrierapp.server.domain.vote.RateLimitExceededException
import com.vidrierapp.server.ports.vote.VoteRepository
import com.vidrierapp.server.service.NormalizedCategory
import java.security.MessageDigest
import java.util.UUID
import javax.sql.DataSource

class JdbcVoteRepository(private val dataSource: DataSource) : VoteRepository {
    override fun submitVote(
        shopId: UUID,
        category: NormalizedCategory,
        frequency: String?,
        fingerprint: String,
        browserToken: String,
        ipAddress: String
    ): UUID = dataSource.connection.use { connection ->
        connection.autoCommit = false
        try {
            connection.prepareStatement("SELECT status FROM shops WHERE id = ? FOR UPDATE")
                .use { statement ->
                    statement.setObject(1, shopId); statement.executeQuery().use { results ->
                    if (!results.next()) throw NoSuchElementException("Shop not found")
                    if (results.getString(1) != "AVAILABLE") throw IllegalArgumentException("Shop is not accepting votes")
                }
                }
            connection.prepareStatement("SELECT EXISTS (SELECT 1 FROM votes WHERE shop_id = ? AND created_at >= NOW() - INTERVAL '30 days' AND (fingerprint_hash = ? OR browser_token = ?))")
                .use { statement ->
                    statement.setObject(1, shopId); statement.setString(
                    2,
                    fingerprint
                ); statement.setString(3, browserToken)
                    statement.executeQuery()
                        .use { if (it.next() && it.getBoolean(1)) throw DuplicateVoteException() }
                }
            val ipHash = MessageDigest.getInstance("SHA-256").digest(ipAddress.toByteArray())
                .joinToString("") { "%02x".format(it) }
            connection.prepareStatement("INSERT INTO vote_rate_limits (ip_hash, window_started_at, request_count) VALUES (?, date_trunc('hour', NOW()), 1) ON CONFLICT (ip_hash, window_started_at) DO UPDATE SET request_count = vote_rate_limits.request_count + 1 RETURNING request_count")
                .use { statement ->
                    statement.setString(1, ipHash); statement.executeQuery()
                    .use { results -> results.next(); if (results.getInt(1) > 20) throw RateLimitExceededException() }
                }
            val voteId = UUID.randomUUID()
            connection.prepareStatement("INSERT INTO votes (id, shop_id, category, raw_category_input, category_status, frequency, day_of_week, hour_bucket, fingerprint_hash, browser_token) VALUES (?, ?, ?, ?, ?::category_status, ?::visit_frequency, EXTRACT(DOW FROM NOW() AT TIME ZONE 'America/Argentina/Buenos_Aires'), FLOOR(EXTRACT(HOUR FROM NOW() AT TIME ZONE 'America/Argentina/Buenos_Aires') / 2) * 2, ?, ?)")
                .use { statement ->
                    statement.setObject(1, voteId); statement.setObject(
                    2,
                    shopId
                ); statement.setString(3, category.slug); statement.setString(4, category.rawInput)
                    statement.setString(
                        5,
                        if (category.classified) "CLASSIFIED" else "UNCLASSIFIED"
                    ); statement.setString(6, frequency?.uppercase()); statement.setString(
                    7,
                    fingerprint
                ); statement.setString(8, browserToken); statement.executeUpdate()
                }
            connection.commit(); voteId
        } catch (error: Exception) {
            connection.rollback(); throw error
        } finally {
            connection.autoCommit = true
        }
    }
}

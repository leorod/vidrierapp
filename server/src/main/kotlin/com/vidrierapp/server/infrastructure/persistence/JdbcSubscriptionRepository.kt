package com.vidrierapp.server.infrastructure.persistence

import com.vidrierapp.server.model.MockCheckoutResponse
import com.vidrierapp.server.model.TrialResponse
import com.vidrierapp.server.ports.subscription.PaymentGateway
import com.vidrierapp.server.ports.subscription.SubscriptionRepository
import java.sql.Connection
import java.time.Instant
import java.util.UUID
import javax.sql.DataSource

class JdbcSubscriptionRepository(private val dataSource: DataSource) : SubscriptionRepository {
    override fun startTrial(username: String): TrialResponse =
        dataSource.connection.use { connection ->
            val userId = userId(connection, username)
            connection.prepareStatement("INSERT INTO subscriptions (user_id) VALUES (?) ON CONFLICT (user_id) DO NOTHING")
                .use { it.setObject(1, userId); it.executeUpdate() }
            subscriptionResponse(connection, userId, username)
        }

    override fun checkoutPass(
        username: String,
        processor: PaymentGateway,
        paymentToken: String
    ): MockCheckoutResponse = dataSource.connection.use { connection ->
        val userId = userId(connection, username)
        val decision = processor.charge(paymentToken)
        val paymentId = UUID.randomUUID()
        val reference = processor.providerReference()
        connection.autoCommit = false
        try {
            connection.prepareStatement("INSERT INTO mock_payments (id, user_id, provider_reference, amount_cents, status, failure_reason) VALUES (?, ?, ?, 500000, ?, ?)")
                .use { statement ->
                    statement.setObject(1, paymentId); statement.setObject(
                    2,
                    userId
                ); statement.setString(3, reference); statement.setString(
                    4,
                    if (decision.approved) "APPROVED" else "DECLINED"
                ); statement.setString(5, decision.failureReason); statement.executeUpdate()
                }
            val pass = if (decision.approved) {
                connection.prepareStatement("INSERT INTO subscriptions (user_id, status, trial_expires_at, pass_activated_at, pass_expires_at) VALUES (?, 'PASS_ACTIVE', NOW(), NOW(), NOW() + INTERVAL '30 days') ON CONFLICT (user_id) DO UPDATE SET status = 'PASS_ACTIVE', pass_activated_at = NOW(), pass_expires_at = NOW() + INTERVAL '30 days'")
                    .use { it.setObject(1, userId); it.executeUpdate() }
                subscriptionResponse(connection, userId, username)
            } else null
            connection.commit(); MockCheckoutResponse(
                paymentId.toString(),
                reference,
                if (decision.approved) "APPROVED" else "DECLINED",
                decision.failureReason,
                pass
            )
        } catch (error: Exception) {
            connection.rollback(); throw error
        } finally {
            connection.autoCommit = true
        }
    }

    override fun subscription(username: String): TrialResponse =
        dataSource.connection.use { connection ->
            val userId = userId(connection, username)
            connection.prepareStatement("SELECT EXISTS (SELECT 1 FROM subscriptions WHERE user_id = ?)")
                .use {
                    it.setObject(1, userId)
                    if (it.executeQuery()
                            .use { results -> results.next(); results.getBoolean(1) }
                    ) subscriptionResponse(
                        connection,
                        userId,
                        username
                    ) else TrialResponse(username, "NONE", Instant.EPOCH.toString(), false)
                }
        }

    override fun hasActiveAccess(username: String): Boolean =
        dataSource.connection.use { connection ->
            connection.prepareStatement("SELECT EXISTS (SELECT 1 FROM subscriptions s JOIN app_users u ON u.id = s.user_id WHERE u.username = ? AND COALESCE(s.pass_expires_at, s.trial_expires_at) > NOW())")
                .use { statement ->
                    statement.setString(1, username); statement.executeQuery()
                    .use { it.next(); it.getBoolean(1) }
                }
        }

    override fun expireAccessStatuses(): Int = dataSource.connection.use {
        it.prepareStatement("UPDATE subscriptions SET status = CASE WHEN pass_expires_at IS NOT NULL AND pass_expires_at <= NOW() THEN 'PASS_EXPIRED'::trial_status WHEN pass_expires_at IS NULL AND trial_expires_at <= NOW() THEN 'TRIAL_EXPIRED'::trial_status ELSE status END WHERE (pass_expires_at IS NOT NULL AND pass_expires_at <= NOW() AND status <> 'PASS_EXPIRED') OR (pass_expires_at IS NULL AND trial_expires_at <= NOW() AND status <> 'TRIAL_EXPIRED')")
            .use { statement -> statement.executeUpdate() }
    }

    private fun userId(connection: Connection, username: String): UUID =
        connection.prepareStatement("SELECT id FROM app_users WHERE username = ?")
            .use { statement ->
                statement.setString(1, username); statement.executeQuery().use { results ->
                if (results.next()) results.getObject(
                    1,
                    UUID::class.java
                ) else throw SecurityException("Authenticated user no longer exists")
            }
            }

    private fun subscriptionResponse(
        connection: Connection,
        userId: UUID,
        username: String
    ): TrialResponse =
        connection.prepareStatement("SELECT status::text, COALESCE(pass_expires_at, trial_expires_at) FROM subscriptions WHERE user_id = ?")
            .use { statement ->
                statement.setObject(1, userId); statement.executeQuery().use { results ->
                results.next();
                val expiresAt =
                    results.getObject(2, java.time.OffsetDateTime::class.java).toInstant()
                TrialResponse(
                    username,
                    results.getString(1),
                    expiresAt.toString(),
                    expiresAt.isAfter(Instant.now())
                )
            }
            }
}

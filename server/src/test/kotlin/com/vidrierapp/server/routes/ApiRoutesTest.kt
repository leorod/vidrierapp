package com.vidrierapp.server.routes

import com.vidrierapp.server.configureApp
import com.vidrierapp.server.ports.analytics.AnalyticsRepository
import com.vidrierapp.server.ports.category.CategoryAdministrationRepository
import com.vidrierapp.server.ports.shop.ShopAdministrationRepository
import com.vidrierapp.server.ports.shop.ShopQueryRepository
import com.vidrierapp.server.ports.subscription.PaymentGateway
import com.vidrierapp.server.ports.subscription.SubscriptionRepository
import com.vidrierapp.server.ports.user.UserAccountRepository
import com.vidrierapp.server.ports.vote.VoteRepository
import com.vidrierapp.server.usecases.AdminUseCases
import com.vidrierapp.server.usecases.BrowseShopsUseCase
import com.vidrierapp.server.usecases.ReportRentedUseCase
import com.vidrierapp.server.usecases.SubmitVoteUseCase
import com.vidrierapp.server.usecases.SubscriptionUseCases
import com.vidrierapp.server.auth.AuthConfig
import com.vidrierapp.server.auth.AuthService
import com.vidrierapp.server.auth.AuthUser
import com.vidrierapp.server.auth.UserRole
import com.vidrierapp.server.model.ReportRentedResponse
import com.vidrierapp.server.model.ShopDetailResponse
import com.vidrierapp.server.model.ShopSummaryResponse
import com.vidrierapp.server.model.TrialResponse
import com.vidrierapp.server.model.MockCheckoutResponse
import com.vidrierapp.server.model.CreateShopRequest
import com.vidrierapp.server.model.UnclassifiedCategoryResponse
import com.vidrierapp.server.model.ZoneSummaryResponse
import com.vidrierapp.server.service.CategoryNormalizer
import com.vidrierapp.server.domain.vote.DuplicateVoteException
import com.vidrierapp.server.service.GoogleGeocodingService
import com.vidrierapp.server.service.MockPaymentProcessor
import com.vidrierapp.server.service.NormalizedCategory
import com.vidrierapp.server.domain.vote.RateLimitExceededException
import com.vidrierapp.server.domain.shop.Bounds
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val SHOP_ID = UUID.fromString("11111111-1111-1111-1111-111111111111")
private const val FINGERPRINT = "0123456789abcdef0123456789abcdef"
private const val TOKEN = "browser-token-0123456789"
private const val ADMIN_USERNAME = "admin"
private const val ADMIN_PASSWORD = "secret-admin"
private const val USER_USERNAME = "user"
private const val USER_PASSWORD = "secret-user"

private class FakeRepository : UserAccountRepository, CategoryAdministrationRepository, ShopQueryRepository, ShopAdministrationRepository, VoteRepository, SubscriptionRepository, AnalyticsRepository {
    var duplicate = false
    var rateLimited = false
    var lastCategory: NormalizedCategory? = null
    var lastBrowserToken: String? = null
    var statusUpdates = mutableListOf<Pair<UUID, String>>()
    var activeUsers = setOf<String>()
    var sampleSufficient = true
    val users = mapOf(
        ADMIN_USERNAME to AuthUser(ADMIN_USERNAME, "210000:MDEyMzQ1Njc4OWFiY2RlZg==:ot+As7/w2nV4YKMwo4zogAUyHZIe0jttdo+puhn8TXQ=", UserRole.ADMIN),
        USER_USERNAME to AuthUser(USER_USERNAME, "210000:ZmVkY2JhOTg3NjU0MzIxMA==:c0KTf8K/8yIq1DDY03ZbYQqpZRSL4mFrYg150emEoZ4=", UserRole.USER),
    )

    override fun findAuthUser(username: String) = users[username]

    override fun categoryAliases() = mapOf("cafeteria" to "cafeteria", "verduleria" to "verduleria")

    override fun shops(category: String?, bounds: Bounds?) = listOf(
        ShopSummaryResponse(SHOP_ID.toString(), "Alberdi 6420", "Mataderos", -34.65, -58.5, 70, "ARS 900.000", "Cafetería", 18, "AVAILABLE")
    )

    override fun shopDetail(id: UUID, metricsAllowed: Boolean): ShopDetailResponse {
        if (id != SHOP_ID) throw NoSuchElementException("Shop not found")
        val base = ShopDetailResponse(id.toString(), "Alberdi 6420", "Mataderos", -34.65, -58.5, totalVotes = 18, status = "AVAILABLE", firstVoteAt = Instant.parse("2026-11-01T10:00:00Z").toEpochMilli(), lastVoteAt = Instant.parse("2026-11-20T10:00:00Z").toEpochMilli(), isSampleSufficient = sampleSufficient, metricsAvailable = false)
        return if (metricsAllowed && sampleSufficient) base.copy(metricsAvailable = true, frequencyCounts = mapOf("DIARIA" to 4)) else base
    }

    override fun hasActiveAccess(username: String) = username in activeUsers

    override fun subscription(username: String) = if (username in activeUsers) TrialResponse(username, "PASS_ACTIVE", Instant.parse("2026-12-28T00:00:00Z").toString(), true) else TrialResponse(username, "NONE", Instant.EPOCH.toString(), false)

    override fun submitVote(shopId: UUID, category: NormalizedCategory, frequency: String?, fingerprint: String, browserToken: String, ipAddress: String): UUID {
        if (duplicate) throw DuplicateVoteException()
        if (rateLimited) throw RateLimitExceededException()
        lastCategory = category
        lastBrowserToken = browserToken
        return UUID.randomUUID()
    }

    override fun reportRented(id: UUID): ReportRentedResponse {
        if (id != SHOP_ID) throw NoSuchElementException("Shop not found")
        return ReportRentedResponse(id.toString(), 1, "ACTIVE")
    }

    override fun startTrial(username: String) = TrialResponse(username, "TRIAL_ACTIVE", Instant.parse("2026-11-28T00:00:00Z").toString(), true)

    override fun checkoutPass(username: String, processor: PaymentGateway, paymentToken: String) = MockCheckoutResponse("payment", "reference", "APPROVED", pass = startTrial(username))

    override fun createShop(request: CreateShopRequest) = ShopSummaryResponse(UUID.randomUUID().toString(), request.address, request.neighborhood, request.latitude, request.longitude, status = "AVAILABLE")

    override fun addCategoryAlias(alias: String, canonicalSlug: String) = 1
    override fun reclassifyVotes(alias: String, canonicalSlug: String) = 0
    override fun unclassifiedCategories(): List<UnclassifiedCategoryResponse> = emptyList()

    override fun updateShopStatus(id: UUID, status: String) { statusUpdates += id to status }

    override fun expireStaleShops() = 2

    override fun expireAccessStatuses() = 1

    override fun refreshAggregates() = true
    override fun zoneSummaries(): List<ZoneSummaryResponse> = emptyList()
}

private fun apiTest(repository: FakeRepository = FakeRepository(), block: suspend ApplicationTestBuilder.(FakeRepository) -> Unit) = testApplication {
    application {
        configureApp(
            testAuthService(repository),
            BrowseShopsUseCase(repository, repository),
            SubmitVoteUseCase(repository, CategoryNormalizer(repository)),
            SubscriptionUseCases(repository, MockPaymentProcessor()),
            ReportRentedUseCase(repository),
            AdminUseCases(repository, repository, repository, repository, GoogleGeocodingService("")),
            null,
        )
    }
    block(repository)
}

private fun testAuthService(repository: UserAccountRepository) = AuthService(AuthConfig("test-secret"), repository)

private suspend fun ApplicationTestBuilder.postJson(path: String, body: String, headers: Map<String, String> = emptyMap()) =
    client.post(path) {
        contentType(ContentType.Application.Json)
        headers.forEach { (name, value) -> header(name, value) }
        setBody(body)
    }

private suspend fun ApplicationTestBuilder.login(username: String, password: String): String {
    val response = postJson("/api/v1/auth/login", """{"username":"$username","password":"$password"}""")
    return Regex(""""token":"([^"]+)""").find(response.bodyAsText())?.groupValues?.get(1) ?: error("Login did not return a token")
}

class ApiRoutesTest {

    @Test
    fun `login returns a user jwt for valid credentials`() = apiTest {
        val response = postJson("/api/v1/auth/login", """{"username":"$USER_USERNAME","password":"$USER_PASSWORD"}""")
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.bodyAsText().contains("\"role\":\"USER\""))
    }

    @Test
    fun `user jwt cannot access admin endpoints`() = apiTest {
        val response = postJson("/api/v1/admin/maintenance/run", "{}", mapOf(HttpHeaders.Authorization to "Bearer ${login(USER_USERNAME, USER_PASSWORD)}"))
        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun `vote accepts web payload with identifiers in the body`() = apiTest { repository ->
        val response = postJson("/api/v1/votes", """{"localId":"$SHOP_ID","category":"Cafetería","frequency":"DAILY","clientToken":"$TOKEN","fingerprintHash":"$FINGERPRINT"}""")
        assertEquals(HttpStatusCode.Created, response.status)
        assertEquals("cafeteria", repository.lastCategory?.slug)
        assertEquals(TOKEN, repository.lastBrowserToken)
    }

    @Test
    fun `vote accepts identifiers sent as headers`() = apiTest {
        val response = postJson(
            "/api/v1/votes",
            """{"shopId":"$SHOP_ID","category":"verduleria"}""",
            mapOf("X-Fingerprint-Hash" to FINGERPRINT, "X-Browser-Token" to TOKEN)
        )
        assertEquals(HttpStatusCode.Created, response.status)
    }

    @Test
    fun `vote without fingerprint is rejected`() = apiTest {
        val response = postJson("/api/v1/votes", """{"shopId":"$SHOP_ID","category":"cafeteria","clientToken":"$TOKEN"}""")
        assertEquals(HttpStatusCode.BadRequest, response.status)
    }

    @Test
    fun `free text vote is normalized with fuzzy matching`() = apiTest { repository ->
        val response = postJson("/api/v1/votes", """{"localId":"$SHOP_ID","otherText":"verduleris","clientToken":"$TOKEN","fingerprintHash":"$FINGERPRINT"}""")
        assertEquals(HttpStatusCode.Created, response.status)
        assertEquals("verduleria", repository.lastCategory?.slug)
    }

    @Test
    fun `duplicate vote answers conflict`() = apiTest(FakeRepository().apply { duplicate = true }) {
        val response = postJson("/api/v1/votes", """{"localId":"$SHOP_ID","category":"cafeteria","clientToken":"$TOKEN","fingerprintHash":"$FINGERPRINT"}""")
        assertEquals(HttpStatusCode.Conflict, response.status)
    }

    @Test
    fun `rate limited vote answers too many requests`() = apiTest(FakeRepository().apply { rateLimited = true }) {
        val response = postJson("/api/v1/votes", """{"localId":"$SHOP_ID","category":"cafeteria","clientToken":"$TOKEN","fingerprintHash":"$FINGERPRINT"}""")
        assertEquals(HttpStatusCode.TooManyRequests, response.status)
    }

    @Test
    fun `shop list returns available shops`() = apiTest {
        val response = client.get("/api/v1/shops") { header(HttpHeaders.Authorization, "Bearer ${login(USER_USERNAME, USER_PASSWORD)}") }
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.bodyAsText().contains("Mataderos"))
    }

    @Test
    fun `detail hides metrics without an active pass`() = apiTest {
        val body = client.get("/api/v1/shops/$SHOP_ID") { header(HttpHeaders.Authorization, "Bearer ${login(USER_USERNAME, USER_PASSWORD)}") }.bodyAsText()
        assertTrue(body.contains("\"metricsAvailable\":false"))
    }

    @Test
    fun `detail exposes metrics with an active subscription and enough votes`() = apiTest(FakeRepository().apply { activeUsers = setOf(USER_USERNAME) }) {
        val body = client.get("/api/v1/shops/$SHOP_ID") { header(HttpHeaders.Authorization, "Bearer ${login(USER_USERNAME, USER_PASSWORD)}") }.bodyAsText()
        assertTrue(body.contains("\"metricsAvailable\":true"))
        assertTrue(body.contains("\"DIARIA\":4"))
    }

    @Test
    fun `access reports the pass of the authenticated account`() = apiTest(FakeRepository().apply { activeUsers = setOf(USER_USERNAME) }) {
        val paid = client.get("/api/v1/auth/access") { header(HttpHeaders.Authorization, "Bearer ${login(USER_USERNAME, USER_PASSWORD)}") }.bodyAsText()
        assertTrue(paid.contains("\"status\":\"PASS_ACTIVE\""))
    }

    @Test
    fun `detail hides metrics below the sample threshold even with a subscription`() = apiTest(FakeRepository().apply { activeUsers = setOf(USER_USERNAME); sampleSufficient = false }) {
        val body = client.get("/api/v1/shops/$SHOP_ID") { header(HttpHeaders.Authorization, "Bearer ${login(USER_USERNAME, USER_PASSWORD)}") }.bodyAsText()
        assertTrue(body.contains("\"metricsAvailable\":false"))
    }

    @Test
    fun `unknown shop answers not found`() = apiTest {
        assertEquals(HttpStatusCode.NotFound, client.get("/api/v1/shops/${UUID.randomUUID()}") { header(HttpHeaders.Authorization, "Bearer ${login(USER_USERNAME, USER_PASSWORD)}") }.status)
    }

    @Test
    fun `malformed shop id answers bad request`() = apiTest {
        assertEquals(HttpStatusCode.BadRequest, client.get("/api/v1/shops/not-a-uuid") { header(HttpHeaders.Authorization, "Bearer ${login(USER_USERNAME, USER_PASSWORD)}") }.status)
    }

    @Test
    fun `report rented answers the shape the app expects`() = apiTest {
        val response = postJson("/api/v1/shops/$SHOP_ID/report-rented", "{}", mapOf(HttpHeaders.Authorization to "Bearer ${login(USER_USERNAME, USER_PASSWORD)}"))
        assertEquals(HttpStatusCode.Accepted, response.status)
        assertTrue(response.bodyAsText().contains("\"reportCount\":1"))
    }

    @Test
    fun `trial endpoint starts a trial for the authenticated account`() = apiTest {
        val response = postJson("/api/v1/auth/trial", "{}", mapOf(HttpHeaders.Authorization to "Bearer ${login(USER_USERNAME, USER_PASSWORD)}"))
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.bodyAsText().contains("\"metricsAvailable\":true"))
    }

    @Test
    fun `admin endpoints reject missing token`() = apiTest {
        val response = postJson("/api/v1/admin/shops/$SHOP_ID/status", """{"status":"RENTED"}""")
        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun `admin can change shop status with an admin jwt`() = apiTest { repository ->
        val response = postJson("/api/v1/admin/shops/$SHOP_ID/status", """{"status":"RENTED"}""", mapOf(HttpHeaders.Authorization to "Bearer ${login(ADMIN_USERNAME, ADMIN_PASSWORD)}"))
        assertEquals(HttpStatusCode.NoContent, response.status)
        assertEquals(listOf(SHOP_ID to "RENTED"), repository.statusUpdates)
    }

    @Test
    fun `admin maintenance run answers a serializable summary`() = apiTest {
        val response = postJson("/api/v1/admin/maintenance/run", "{}", mapOf(HttpHeaders.Authorization to "Bearer ${login(ADMIN_USERNAME, ADMIN_PASSWORD)}"))
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.bodyAsText().contains("\"expiredShops\":2"))
    }
}

package com.vidrierapp.server.ports.subscription

import com.vidrierapp.server.model.MockCheckoutResponse
import com.vidrierapp.server.model.TrialResponse

interface PaymentGateway {
    fun charge(paymentToken: String): PaymentDecision
    fun providerReference(): String
}

data class PaymentDecision(val approved: Boolean, val failureReason: String? = null)

interface SubscriptionRepository {
    fun startTrial(username: String): TrialResponse
    fun checkoutPass(
        username: String,
        processor: PaymentGateway,
        paymentToken: String
    ): MockCheckoutResponse

    fun hasActiveAccess(username: String): Boolean
    fun subscription(username: String): TrialResponse
    fun expireAccessStatuses(): Int
}

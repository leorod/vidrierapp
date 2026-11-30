package com.vidrierapp.server.usecases

import com.vidrierapp.server.ports.subscription.PaymentGateway
import com.vidrierapp.server.ports.subscription.SubscriptionRepository
import com.vidrierapp.server.model.MockCheckoutResponse
import com.vidrierapp.server.model.TrialResponse

class SubscriptionUseCases(
    private val subscriptions: SubscriptionRepository,
    private val payments: PaymentGateway
) {
    fun startTrial(username: String): TrialResponse = subscriptions.startTrial(username)
    fun checkout(username: String, paymentToken: String): MockCheckoutResponse =
        subscriptions.checkoutPass(username, payments, paymentToken)

    fun current(username: String): TrialResponse = subscriptions.subscription(username)
}

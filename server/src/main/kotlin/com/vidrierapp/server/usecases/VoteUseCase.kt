package com.vidrierapp.server.usecases

import com.vidrierapp.server.ports.vote.VoteRepository
import com.vidrierapp.server.service.CategoryNormalizer
import java.util.UUID

class SubmitVoteUseCase(
    private val votes: VoteRepository,
    private val categories: CategoryNormalizer
) {
    data class Result(val id: UUID, val category: String, val classified: Boolean)

    fun execute(
        shopId: UUID,
        category: String?,
        otherCategory: String?,
        frequency: String?,
        fingerprint: String,
        browserToken: String,
        ipAddress: String
    ): Result {
        val normalized = categories.normalize(category, otherCategory)
        return Result(
            votes.submitVote(
                shopId,
                normalized,
                frequency,
                fingerprint,
                browserToken,
                ipAddress
            ), normalized.slug, normalized.classified
        )
    }
}

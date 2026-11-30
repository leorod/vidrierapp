package com.vidrierapp.server.ports.vote

import com.vidrierapp.server.service.NormalizedCategory
import java.util.UUID

interface VoteRepository {
    fun submitVote(
        shopId: UUID,
        category: NormalizedCategory,
        frequency: String?,
        fingerprint: String,
        browserToken: String,
        ipAddress: String
    ): UUID
}

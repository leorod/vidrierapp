package com.vidrierapp.server.ports.category

import com.vidrierapp.server.model.UnclassifiedCategoryResponse

interface CategoryAliasRepository {
    fun categoryAliases(): Map<String, String>
}

object EmptyCategoryAliasRepository : CategoryAliasRepository {
    override fun categoryAliases(): Map<String, String> = emptyMap()
}

interface CategoryAdministrationRepository : CategoryAliasRepository {
    fun addCategoryAlias(alias: String, canonicalSlug: String): Int
    fun reclassifyVotes(alias: String, canonicalSlug: String): Int
    fun unclassifiedCategories(): List<UnclassifiedCategoryResponse>
}

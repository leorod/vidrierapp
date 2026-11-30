package com.vidrierapp.server.infrastructure.persistence

import com.vidrierapp.server.model.UnclassifiedCategoryResponse
import com.vidrierapp.server.ports.category.CategoryAdministrationRepository
import java.sql.Connection
import javax.sql.DataSource

class JdbcCategoryRepository(private val dataSource: DataSource) :
    CategoryAdministrationRepository {
    override fun categoryAliases(): Map<String, String> = dataSource.connection.use { connection ->
        connection.prepareStatement("SELECT alias, canonical_slug FROM category_aliases")
            .use { statement ->
                statement.executeQuery().use { results ->
                    buildMap {
                        while (results.next()) put(
                            results.getString(1),
                            results.getString(2)
                        )
                    }
                }
            }
    }

    override fun addCategoryAlias(alias: String, canonicalSlug: String): Int =
        dataSource.connection.use { connection ->
            require(alias.isNotBlank()) { "alias is required" }
            addAlias(connection, alias, canonicalSlug)
        }

    override fun reclassifyVotes(alias: String, canonicalSlug: String): Int =
        dataSource.connection.use { connection ->
            connection.autoCommit = false
            try {
                addAlias(connection, alias, canonicalSlug)
                val updated =
                    connection.prepareStatement("UPDATE votes SET category = ?, category_status = 'CLASSIFIED'::category_status WHERE category_status = 'UNCLASSIFIED' AND lower(raw_category_input) = lower(?)")
                        .use { statement ->
                            statement.setString(1, canonicalSlug); statement.setString(
                            2,
                            alias
                        ); statement.executeUpdate()
                        }
                connection.commit(); updated
            } catch (error: Exception) {
                connection.rollback(); throw error
            } finally {
                connection.autoCommit = true
            }
        }

    override fun unclassifiedCategories(): List<UnclassifiedCategoryResponse> =
        dataSource.connection.use { connection ->
            connection.prepareStatement("SELECT raw_category_input, COUNT(*)::int vote_count FROM votes WHERE category_status = 'UNCLASSIFIED' AND raw_category_input IS NOT NULL GROUP BY raw_category_input ORDER BY vote_count DESC, raw_category_input LIMIT 100")
                .use { statement ->
                    statement.executeQuery().use { results ->
                        buildList {
                            while (results.next()) add(
                                UnclassifiedCategoryResponse(
                                    results.getString(
                                        1
                                    ), results.getInt(2)
                                )
                            )
                        }
                    }
                }
        }

    private fun addAlias(connection: Connection, alias: String, slug: String): Int =
        connection.prepareStatement("INSERT INTO category_aliases (alias, canonical_slug) VALUES (?, ?) ON CONFLICT (alias) DO UPDATE SET canonical_slug = EXCLUDED.canonical_slug")
            .use {
                it.setString(1, alias); it.setString(2, slug); it.executeUpdate()
            }
}

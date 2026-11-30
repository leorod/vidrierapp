package com.vidrierapp.server.infrastructure.persistence

import com.vidrierapp.server.auth.AuthUser
import com.vidrierapp.server.auth.UserRole
import com.vidrierapp.server.ports.user.UserAccountRepository
import javax.sql.DataSource

class JdbcUserAccountRepository(private val dataSource: DataSource) : UserAccountRepository {
    override fun findAuthUser(username: String): AuthUser? =
        dataSource.connection.use { connection ->
            connection.prepareStatement("SELECT username, password_hash, role FROM app_users WHERE username = ?")
                .use { statement ->
                    statement.setString(1, username)
                    statement.executeQuery().use { results ->
                        if (results.next()) AuthUser(
                            results.getString(1),
                            results.getString(2),
                            UserRole.valueOf(results.getString(3))
                        ) else null
                    }
                }
        }
}

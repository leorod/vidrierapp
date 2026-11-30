package com.vidrierapp.server.ports.user

import com.vidrierapp.server.auth.AuthUser

interface UserAccountRepository {
    fun findAuthUser(username: String): AuthUser?
}

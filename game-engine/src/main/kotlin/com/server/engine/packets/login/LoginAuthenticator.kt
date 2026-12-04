package com.server.engine.packets.login

import com.server.engine.network.channel.login.LoginResponse
import java.security.MessageDigest
import java.util.logging.Logger

/**
 * The development stand-in for an account store: one account whose password comes from the
 * `machina.dev.password` system property or the `MACHINA_DEV_PASSWORD` environment variable.
 */
class LoginAuthenticator(
    private val devPassword: String? = configuredPassword(),
    private val attempts: LoginAttempts = LoginAttempts()
) {

    init {
        if (devPassword == null) {
            log.warning("Neither -D$PASSWORD_PROPERTY nor $PASSWORD_ENV is set: every login will be refused.")
        }
    }

    fun authenticate(username: String, password: String): LoginResponse {
        if (attempts.isLocked(username)) return LoginResponse.LOCKED
        //TODO - validate user through database
        val accepted = devPassword != null && username.equals(DEV_ACCOUNT, ignoreCase = true) &&
                sameSecret(password, devPassword)
        if (!accepted) {
            attempts.failed(username)
            return LoginResponse.INVALID
        }
        attempts.succeeded(username)
        return LoginResponse.ACCEPTED
    }

    /** Comparing digests takes the same time wherever, and however long, the two differ. */
    private fun sameSecret(first: String, second: String): Boolean = MessageDigest.isEqual(digest(first), digest(second))

    private fun digest(value: String): ByteArray = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())

    companion object {
        const val DEV_ACCOUNT = "javatar"
        const val PASSWORD_PROPERTY = "machina.dev.password"
        const val PASSWORD_ENV = "MACHINA_DEV_PASSWORD"

        private val log = Logger.getLogger(LoginAuthenticator::class.java.name)

        fun configuredPassword(): String? =
            System.getProperty(PASSWORD_PROPERTY)?.takeIf { it.isNotEmpty() }
                ?: System.getenv(PASSWORD_ENV)?.takeIf { it.isNotEmpty() }
    }
}

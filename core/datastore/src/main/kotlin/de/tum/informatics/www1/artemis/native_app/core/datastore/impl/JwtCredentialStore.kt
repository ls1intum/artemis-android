package de.tum.informatics.www1.artemis.native_app.core.datastore.impl

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.auth0.android.jwt.DecodeException
import com.auth0.android.jwt.JWT
import de.tum.informatics.www1.artemis.native_app.core.common.session.DecodedCredentials
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionCredentialStore
import de.tum.informatics.www1.artemis.native_app.core.common.session.StoredCredentials
import kotlinx.coroutines.flow.first
import kotlin.time.toKotlinInstant

private val Context.accountSettingsStore by preferencesDataStore("account_settings")

/**
 * Stores the JWT, permanently when the user wants to stay logged in, otherwise only in memory.
 * Written and removed only by the session gate.
 */
internal class JwtCredentialStore(private val context: Context) : SessionCredentialStore {

    private companion object {
        private val JWT_KEY = stringPreferencesKey("jwt")
    }

    /**
     * Only set if the user logged in without remember me.
     */
    @Volatile
    private var inMemoryJwt: String? = null

    override suspend fun read(): StoredCredentials? {
        // The in memory JWT is always preferred.
        inMemoryJwt?.let { return StoredCredentials(it, persistent = false) }
        val storedJwt = context.accountSettingsStore.data.first()[JWT_KEY] ?: return null
        return StoredCredentials(storedJwt, persistent = true)
    }

    override suspend fun write(jwt: String, persistent: Boolean) {
        if (persistent) {
            context.accountSettingsStore.edit { data ->
                data[JWT_KEY] = jwt
            }
            inMemoryJwt = null
        } else {
            inMemoryJwt = jwt
            context.accountSettingsStore.edit { data ->
                data.remove(JWT_KEY)
            }
        }
    }

    override suspend fun remove() {
        inMemoryJwt = null
        context.accountSettingsStore.edit { data ->
            data.remove(JWT_KEY)
        }
    }

    override fun decode(jwt: String): DecodedCredentials? {
        val decoded = try {
            JWT(jwt)
        } catch (_: DecodeException) {
            return null
        }
        // Without a login name the session cannot be identified, such credentials are invalid.
        val loginName = decoded.subject?.takeIf { it.isNotBlank() } ?: return null
        return DecodedCredentials(
            loginName = loginName,
            expiresAt = decoded.expiresAt?.toInstant()?.toKotlinInstant()
        )
    }
}

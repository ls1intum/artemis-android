package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl

import android.content.Context
import android.security.keystore.KeyProperties
import android.security.keystore.KeyProtection
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.security.KeyStore
import javax.crypto.SecretKey

class PushNotificationConfigurationServiceImpl internal constructor(
    private val context: Context
) : PushNotificationConfigurationService {

    companion object {
        private val FIREBASE_TOKEN_KEY = stringPreferencesKey("firebase_token")

        private const val KEY_ALIAS = "pushNotificationKey"

        private const val ANDROID_KEY_STORE = "AndroidKeyStore"
    }

    private val Context.pushNotificationsStore by preferencesDataStore("push_notifications_store")

    // Read from the store on every collection: a session cleanup must see a token stored right before.
    override val firebaseToken: Flow<String?> = context
        .pushNotificationsStore
        .data
        .map { data ->
            data[FIREBASE_TOKEN_KEY]
        }

    override fun getArePushNotificationsEnabledFlow(serverUrl: String): Flow<Boolean> {
        return context
            .pushNotificationsStore
            .data
            .map { data ->
                data[getPushNotificationEnabledKeyForServer(serverUrl)] ?: false
            }
    }

    override suspend fun setArePushNotificationsEnabled(serverUrl: String, isEnabled: Boolean) {
        context.pushNotificationsStore.edit { data ->
            data[getPushNotificationEnabledKeyForServer(serverUrl)] = isEnabled
        }
    }

    override suspend fun storeFirebaseToken(token: String?) {
        context.pushNotificationsStore.edit { data ->
            if (token != null) {
                data[FIREBASE_TOKEN_KEY] = token
            } else {
                data.remove(FIREBASE_TOKEN_KEY)
            }
        }
    }

    override suspend fun getCurrentAESKey(): SecretKey? {
        return withContext(Dispatchers.IO) {
            val keyStore = getAndroidKeystore()
            when (val entry = keyStore.getEntry(KEY_ALIAS, null)) {
                is KeyStore.SecretKeyEntry -> entry.secretKey
                else -> null
            }
        }
    }

    override suspend fun storeAESKey(key: SecretKey) {
        withContext(Dispatchers.IO) {
            getAndroidKeystore()
                .setEntry(
                    KEY_ALIAS,
                    KeyStore.SecretKeyEntry(key),
                    KeyProtection.Builder(
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_CBC)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_PKCS7)
                        .setRandomizedEncryptionRequired(true)
                        .build()
                )
        }
    }

    override suspend fun deleteAESKey() {
        withContext(Dispatchers.IO) {
            getAndroidKeystore().deleteEntry(KEY_ALIAS)
        }
    }

    private fun getAndroidKeystore() = KeyStore.getInstance(ANDROID_KEY_STORE).apply {
        load(null)
    }

    private fun getPushNotificationEnabledKeyForServer(serverUrl: String) =
        booleanPreferencesKey("push_enabled_$serverUrl")
}

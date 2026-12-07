package de.tum.informatics.www1.artemis.native_app.feature.push.session

import android.content.Context
import de.tum.informatics.www1.artemis.native_app.core.common.app_version.AppVersionProviderImpl
import de.tum.informatics.www1.artemis.native_app.core.common.app_version.NormalizedAppVersion
import de.tum.informatics.www1.artemis.native_app.core.common.session.DecodedCredentials
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionCredentialStore
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEndCleanup
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEnvironment
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionJournal
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionJournalStore
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionRestoreHook
import de.tum.informatics.www1.artemis.native_app.core.common.session.StoredCredentials
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationTestDatabaseProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationJobService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.network.NotificationSettingsService
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.util.Collections
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/**
 * Thrown by the fakes to simulate a process death: it is an [Error], so nothing handles it.
 */
class SimulatedProcessDeath : Error("simulated process death")

/**
 * A real [SessionGate] with the real push cleanup and a [PushRegistrationCoordinator] over fakes of firebase, the
 * server and the stores. [restart] plays a process death: only the persistent state survives.
 */
internal class PushRegistrationTestRig(private val context: Context) {

    companion object {
        const val SERVER = "https://artemis.example/"
    }

    val events: MutableList<String> = Collections.synchronizedList(mutableListOf())

    val sessionJournalStore = MemorySessionJournalStore()
    val credentialStore = MemoryCredentialStore()
    val tokenJournal = InMemoryPushTokenJournal(events)
    val configuration = FakeConfigurationService(events)
    val jobs = RecordingJobService(events)
    val firebase = FakeFirebase(events)
    val server = FakeServer(events)
    private val dbProvider = PushCommunicationTestDatabaseProvider(context)

    private var scope = newScope()

    lateinit var gate: SessionGate
        private set

    lateinit var coordinator: PushRegistrationCoordinator
        private set

    init {
        createProcess()
    }

    fun jwt(login: String, variant: Int = 0): String =
        "$login@${(Clock.System.now() + 30.days).toEpochMilliseconds()}#$variant"

    /**
     * A new process over the persistent state: memory credentials and running work are lost.
     */
    fun restart() {
        scope.cancel()
        credentialStore.memoryJwt = null
        scope = newScope()
        createProcess()
    }

    fun close() {
        scope.cancel()
    }

    private fun createProcess() {
        val cleanup = PushSessionEndCleanup(context, jobs, configuration, tokenJournal, dbProvider)
        gate = SessionGate(
            journalStore = sessionJournalStore,
            credentialStore = credentialStore,
            environment = object : SessionEnvironment {
                override suspend fun currentServerUrl(): String = SERVER

                override fun cleanups(): List<SessionEndCleanup> = listOf(cleanup)

                override fun restoreHooks(): List<SessionRestoreHook> = listOf(coordinator)
            },
            scope = scope
        )
        coordinator = PushRegistrationCoordinator(
            sessionGate = gate,
            configurationService = configuration,
            notificationSettingsService = server,
            jobService = jobs,
            tokenJournal = tokenJournal,
            firebase = firebase,
            appVersionProvider = AppVersionProviderImpl(),
            scope = scope
        )
    }

    private fun newScope() = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}

suspend fun eventually(condition: () -> Boolean) {
    withTimeout(5_000) {
        while (!condition()) delay(10)
    }
}

class MemorySessionJournalStore : SessionJournalStore {
    @Volatile
    var stored = SessionJournal(bootstrapped = true)

    override suspend fun read(): SessionJournal = stored

    override suspend fun write(journal: SessionJournal) {
        stored = journal
    }
}

/**
 * Test JWTs have the format `login@expiresAtEpochMillis#variant`.
 */
class MemoryCredentialStore : SessionCredentialStore {
    @Volatile
    var persistentJwt: String? = null

    @Volatile
    var memoryJwt: String? = null

    override suspend fun read(): StoredCredentials? {
        memoryJwt?.let { return StoredCredentials(it, persistent = false) }
        return persistentJwt?.let { StoredCredentials(it, persistent = true) }
    }

    override suspend fun write(jwt: String, persistent: Boolean) {
        if (persistent) {
            persistentJwt = jwt
            memoryJwt = null
        } else {
            memoryJwt = jwt
            persistentJwt = null
        }
    }

    override suspend fun remove() {
        persistentJwt = null
        memoryJwt = null
    }

    override fun decode(jwt: String): DecodedCredentials? {
        val login = jwt.substringBefore("@", missingDelimiterValue = "")
        val expiresAt = jwt.substringAfter("@").substringBefore("#").toLongOrNull() ?: return null
        if (login.isEmpty()) return null
        return DecodedCredentials(login, Instant.fromEpochMilliseconds(expiresAt))
    }
}

class FakeConfigurationService(private val events: MutableList<String>) : PushNotificationConfigurationService {
    val storedFirebaseToken = MutableStateFlow<String?>(null)
    val enabled = MutableStateFlow<Map<String, Boolean>>(emptyMap())

    @Volatile
    var aesKey: SecretKey? = null

    override val firebaseToken: Flow<String?> = storedFirebaseToken

    override fun getArePushNotificationsEnabledFlow(serverUrl: String): Flow<Boolean> =
        enabled.map { it[serverUrl] ?: false }

    override suspend fun setArePushNotificationsEnabled(serverUrl: String, isEnabled: Boolean) {
        events += "pref:$isEnabled"
        enabled.value = enabled.value + (serverUrl to isEnabled)
    }

    override suspend fun getCurrentAESKey(): SecretKey? = aesKey

    override suspend fun storeAESKey(key: SecretKey) {
        events += "storeKey"
        aesKey = key
    }

    override suspend fun deleteAESKey() {
        events += "deleteKey"
        aesKey = null
    }

    /**
     * If set, storing a token waits for it, [storeEntered] is completed first.
     */
    @Volatile
    var storeGate: CompletableDeferred<Unit>? = null
    val storeEntered = CompletableDeferred<Unit>()

    override suspend fun storeFirebaseToken(token: String?) {
        if (token != null) {
            storeEntered.complete(Unit)
            storeGate?.await()
        }
        storedFirebaseToken.value = token
    }
}

class RecordingJobService(private val events: MutableList<String>) : PushNotificationJobService {

    data class Unsubscribe(
        val serverUrl: String,
        val loginName: String,
        val authToken: String,
        val firebaseToken: String,
        val operationId: String
    )

    val unsubscribes: MutableList<Unsubscribe> = Collections.synchronizedList(mutableListOf())

    @Volatile
    var uploadRequests = 0

    /**
     * If set, enqueueing an unsubscribe waits for it, [scheduleEntered] is completed first.
     */
    @Volatile
    var scheduleGate: CompletableDeferred<Unit>? = null
    val scheduleEntered = CompletableDeferred<Unit>()

    override fun scheduleUploadPushNotificationDeviceConfigurationToServer() {
        uploadRequests++
    }

    override suspend fun cancelPendingUploadPushNotificationDeviceConfigurationToServer() = Unit

    override suspend fun scheduleUnsubscribeFromNotifications(
        serverUrl: String,
        loginName: String,
        authToken: String,
        firebaseToken: String,
        operationId: String
    ) {
        scheduleEntered.complete(Unit)
        scheduleGate?.await()
        events += "unsubscribe:$loginName:$firebaseToken"
        unsubscribes += Unsubscribe(serverUrl, loginName, authToken, firebaseToken, operationId)
    }

    override suspend fun cancelNotificationActionWork() = Unit
}

class FakeFirebase(private val events: MutableList<String>) : FirebaseTokenOperations {

    @Volatile
    override var isAutoInitEnabled: Boolean = false

    @Volatile
    var currentToken: String? = "token-1"

    private var issued = 1

    @Volatile
    var getTokenGate: CompletableDeferred<Unit>? = null
    val getTokenEntered = CompletableDeferred<Unit>()

    @Volatile
    var deleteTokenGate: CompletableDeferred<Unit>? = null
    val deleteTokenEntered = CompletableDeferred<Unit>()

    @Volatile
    var failDeleteToken = false

    @Volatile
    var crashOnDeleteToken = false

    @Synchronized
    private fun tokenOrIssue(): String = currentToken ?: "token-${++issued}".also {
        currentToken = it
        events += "newToken:$it"
    }

    override suspend fun getToken(): String {
        getTokenEntered.complete(Unit)
        getTokenGate?.await()
        return tokenOrIssue()
    }

    override suspend fun deleteToken() {
        events += "deleteToken:start"
        deleteTokenEntered.complete(Unit)
        deleteTokenGate?.await()
        if (crashOnDeleteToken) throw SimulatedProcessDeath()
        if (failDeleteToken) throw IOException("firebase unavailable")
        currentToken = null
        events += "deleteToken:done"
    }

    override suspend fun deleteInstallation() {
        events += "deleteInstallation"
    }
}

/**
 * Keeps the registrations of the server: firebase token -> auth token.
 */
internal class FakeServer(private val events: MutableList<String>) : NotificationSettingsService {
    val registrations: MutableMap<String, String> = Collections.synchronizedMap(mutableMapOf())
    val uploads: MutableList<Pair<String, String>> = Collections.synchronizedList(mutableListOf())

    @Volatile
    var uploadGate: CompletableDeferred<Unit>? = null
    val uploadEntered = CompletableDeferred<Unit>()

    @Volatile
    var failUpload = false

    /**
     * The upload reaches the server, but its response is lost: the outcome is unknown to the app.
     */
    @Volatile
    var loseResponse = false

    private var inFlight = 0

    @Volatile
    var maxInFlight = 0

    override suspend fun uploadPushNotificationDeviceConfigurationsToServer(
        serverUrl: String,
        authToken: String,
        firebaseToken: String,
        appVersion: NormalizedAppVersion
    ): NetworkResponse<SecretKey> {
        synchronized(this) {
            inFlight++
            maxInFlight = maxOf(maxInFlight, inFlight)
        }
        try {
            uploadEntered.complete(Unit)
            uploadGate?.await()
            if (failUpload) return NetworkResponse.Failure(IOException("offline"))
            events += "upload:${authToken.substringBefore("@")}:$firebaseToken"
            uploads += authToken to firebaseToken
            registrations[firebaseToken] = authToken
            if (loseResponse) return NetworkResponse.Failure(IOException("connection reset"))
            return NetworkResponse.Response(SecretKeySpec(ByteArray(32), "AES"))
        } finally {
            synchronized(this) { inFlight-- }
        }
    }

    override suspend fun unsubscribeFromNotifications(
        serverUrl: String,
        authToken: String,
        firebaseToken: String
    ): NetworkResponse<HttpStatusCode> {
        // Worst case: the server removes the registration of the token, whoever registered it.
        registrations.remove(firebaseToken)
        return NetworkResponse.Response(HttpStatusCode.OK)
    }
}

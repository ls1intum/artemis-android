package de.tum.informatics.www1.artemis.native_app.core.data.service.impl

import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.SessionRejectedListener
import de.tum.informatics.www1.artemis.native_app.core.data.service.SessionRenewedListener
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.serialization.kotlinx.json.json
import kotlin.time.Duration.Companion.seconds

internal class KtorProviderImpl(
    private val jsonProvider: JsonProvider,
    // Lazy, because the listeners (the account service) themselves send requests through this provider.
    private val sessionRejectedListener: Lazy<SessionRejectedListener>,
    private val sessionRenewedListener: Lazy<SessionRenewedListener>,
    // Only set by tests, otherwise the default engine of the platform is used.
    engine: HttpClientEngine? = null
) : KtorProvider {

    override val ktorClient = if (engine == null) {
        HttpClient { configure() }
    } else {
        HttpClient(engine) { configure() }
    }

    private fun HttpClientConfig<*>.configure() {
        expectSuccess = true
        install(ContentNegotiation) {
            json(jsonProvider.applicationJsonConfiguration)
        }
        install(WebSockets)

        install(SessionRejectionDetection) {
            listener = sessionRejectedListener
        }

        install(SessionRenewalDetection) {
            listener = sessionRenewedListener
        }

        install(HttpTimeout) {
            requestTimeoutMillis = 15.seconds.inWholeMilliseconds
            connectTimeoutMillis = 10.seconds.inWholeMilliseconds
            socketTimeoutMillis = 10.seconds.inWholeMilliseconds
        }
    }
}

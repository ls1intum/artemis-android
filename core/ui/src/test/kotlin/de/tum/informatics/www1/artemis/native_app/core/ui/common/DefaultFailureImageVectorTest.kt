package de.tum.informatics.www1.artemis.native_app.core.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.SignalWifiOff
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.performNetworkCall
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertIs

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class DefaultFailureImageVectorTest {

    private val server = MockWebServer().apply { start() }

    private val client = HttpClient { expectSuccess = true }

    @Test
    fun `content that does not exist is not reported as a missing connection`() {
        server.enqueue(MockResponse(code = 404))

        assertEquals(Icons.Outlined.ErrorOutline, defaultFailureImageVector(load()))

        server.close()
    }

    @Test
    fun `a server that cannot be reached is reported as a missing connection`() {
        val url = server.url("/").toString()
        server.close()

        assertEquals(Icons.Outlined.SignalWifiOff, defaultFailureImageVector(load(url)))
    }

    private fun load(url: String = server.url("/").toString()): DataState<Unit> = runBlocking {
        val response = performNetworkCall { client.get(url) }
        DataState.Failure(assertIs<NetworkResponse.Failure<*>>(response).exception)
    }
}

package de.tum.informatics.www1.artemis.native_app.core.websocket.impl

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.core.websocket.util.WebsocketCompressionUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.Serializable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.json.Json
import org.hildan.krossbow.stomp.frame.FrameBody
import org.hildan.krossbow.stomp.frame.StompFrame
import org.hildan.krossbow.stomp.headers.StompMessageHeaders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

@Serializable
private enum class TestAction { CREATE }

@Serializable
private data class TestPayload(val action: TestAction)

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class WebsocketSubscriptionDecodingTest {

    private val topic = "/topic/test"

    private val json = Json { ignoreUnknownKeys = true }

    private val validFrame = frame("""{"action":"CREATE"}""")

    private val unknownEnumFrame = frame("""{"action":"NEW_MESSAGE"}""")

    private fun frame(body: String, headers: Map<String, String> = emptyMap()) = StompFrame.Message(
        headers = StompMessageHeaders(
            destination = "dest",
            messageId = "msgId",
            subscription = "subscription"
        ) {
            ack = null
            setAll(headers)
        },
        body = FrameBody.Text(body)
    )

    private fun decode(frame: StompFrame.Message): TestPayload? =
        decodeFrameOrNull(topic, frame, json, TestPayload.serializer())

    @Test
    fun `a valid frame is decoded`() {
        assertEquals(TestPayload(TestAction.CREATE), decode(validFrame))
    }

    @Test
    fun `a frame with an unknown enum value is dropped`() {
        assertNull(decode(unknownEnumFrame))
    }

    @Test
    fun `a frame with malformed json is dropped`() {
        assertNull(decode(frame("""{"action":""")))
    }

    @Test
    fun `a compressed frame with invalid base64 is dropped`() {
        assertNull(decode(frame("not base64 !!", mapOf(WebsocketCompressionUtil.COMPRESSION_HEADER to "true"))))
    }

    @Test
    fun `a compressed frame with invalid gzip data is dropped`() {
        // "AAAA" is valid base64, but the decoded bytes are not gzip data.
        assertNull(decode(frame("AAAA", mapOf(WebsocketCompressionUtil.COMPRESSION_HEADER to "true"))))
    }

    @Test
    fun `the subscription keeps delivering frames after an undecodable frame`() = runBlocking {
        val emitted = decodedSubscription(
            topic = topic,
            frames = flowOf(unknownEnumFrame, validFrame),
            json = json,
            deserializer = TestPayload.serializer()
        ).toList()

        assertEquals(2, emitted.size)
        assertTrue(emitted[0] is WebsocketProvider.WebsocketData.Subscribe)
        val message = emitted[1] as WebsocketProvider.WebsocketData.Message
        assertEquals(TestPayload(TestAction.CREATE), message.message)
    }

    @Test
    fun `the content of a message is not logged`() = runBlocking {
        decodedSubscription(topic, flowOf(validFrame), json, TestPayload.serializer()).toList()

        assertTrue(ShadowLog.getLogs().any { topic in it.msg })
        assertTrue(ShadowLog.getLogs().none { TestAction.CREATE.name in it.msg })
    }

    @Test
    fun `cancelling the collector of a running subscription cancels it`() = runBlocking {
        val neverEndingFrames: Flow<StompFrame.Message> = flow {
            emit(validFrame)
            awaitCancellation()
        }
        val collected = mutableListOf<WebsocketProvider.WebsocketData<TestPayload>>()

        val collection = async(start = CoroutineStart.UNDISPATCHED) {
            decodedSubscription(topic, neverEndingFrames, json, TestPayload.serializer())
                .collect { collected += it }
        }
        yield()
        collection.cancel()
        collection.join()

        assertTrue(collection.isCancelled)
        assertEquals(2, collected.size)
    }

    @Test(expected = CancellationException::class)
    fun `a cancellation exception thrown while receiving frames is not swallowed`(): Unit = runBlocking {
        val cancellingFrames: Flow<StompFrame.Message> = flow {
            throw CancellationException("cancelled while subscribing")
        }

        decodedSubscription(topic, cancellingFrames, json, TestPayload.serializer()).toList()
    }

    @Test(expected = CancellationException::class)
    fun `a cancellation exception thrown while decoding a frame is not swallowed`() {
        val cancellingDeserializer = object : DeserializationStrategy<TestPayload> {
            override val descriptor = TestPayload.serializer().descriptor

            override fun deserialize(decoder: Decoder): TestPayload {
                throw CancellationException("cancelled while decoding")
            }
        }

        decodeFrameOrNull(topic, validFrame, json, cancellingDeserializer)
    }
}

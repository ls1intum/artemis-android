package de.tum.informatics.www1.artemis.native_app.core.websocket.impl

import android.util.Log
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.core.websocket.util.WebsocketCompressionUtil
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.hildan.krossbow.stomp.frame.StompFrame
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "WebsocketProvider"

/**
 * Decodes a single websocket frame. A frame that cannot be decoded, for example because the server
 * sends an enum value this app version does not know, is dropped and logged without its payload, so
 * that one unexpected frame cannot terminate the subscription or the app.
 *
 * @return the decoded object, or null if the frame could not be decoded.
 */
internal fun <T> decodeFrameOrNull(
    topic: String,
    frame: StompFrame.Message,
    json: Json,
    deserializer: DeserializationStrategy<T>
): T? {
    return try {
        WebsocketCompressionUtil.deserializeMessage(
            message = frame,
            jsonConfig = json,
            deserializer = deserializer
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: SerializationException) {
        logDroppedFrame(topic, e)
    } catch (e: IllegalArgumentException) {
        logDroppedFrame(topic, e)
    } catch (e: IOException) {
        logDroppedFrame(topic, e)
    } catch (e: IllegalStateException) {
        logDroppedFrame(topic, e)
    }
}

private fun logDroppedFrame(topic: String, e: Exception): Nothing? {
    Log.w(TAG, "Dropping undecodable frame on $topic: ${e::class.simpleName}")
    return null
}

/**
 * Turns the raw frames of one subscription into [WebsocketProvider.WebsocketData]. Frames are decoded
 * one by one, so an undecodable frame is skipped while the subscription keeps delivering later frames.
 * [frames] must be cold, so that subscribing to the topic happens inside the error handling below.
 */
internal fun <T : Any> decodedSubscription(
    topic: String,
    frames: Flow<StompFrame.Message>,
    json: Json,
    deserializer: DeserializationStrategy<T>
): Flow<WebsocketProvider.WebsocketData<T>> {
    val decoded: Flow<WebsocketProvider.WebsocketData<T>> = frames.mapNotNull { frame ->
        decodeFrameOrNull(topic, frame, json, deserializer)?.let { message ->
            // Never log the message: it can be a private chat.
            Log.d(TAG, "Received message on $topic")
            WebsocketProvider.WebsocketData.Message(message)
        }
    }

    return decoded
        .onStart {
            Log.d(TAG, "subscribe! $topic")
            emit(WebsocketProvider.WebsocketData.Subscribe())
        }
        .onCompletion {
            Log.d(TAG, "unsubscribe! $topic")
        }
        .catch { e ->
            if (e is CancellationException) throw e
            Log.e(TAG, "Subscription $topic reported error: ${e.localizedMessage}")
        }
}

package de.tum.informatics.www1.artemis.native_app.core.data.service

import io.ktor.client.HttpClient
import io.ktor.client.plugins.ResponseException
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.post
import io.ktor.client.request.request
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import java.util.concurrent.ConcurrentHashMap

private val httpMethodQuery = HttpMethod("QUERY")

// The firewall of a server that does not know QUERY answers 400, an endpoint without QUERY answers 405.
private val queryRefusedStatusCodes = setOf(HttpStatusCode.BadRequest, HttpStatusCode.MethodNotAllowed)

private val serversWithoutQuery: MutableSet<String> = ConcurrentHashMap.newKeySet()

/**
 * Sends a QUERY request, which reads like GET but has a body. Servers before 10.11 only know POST for these endpoints.
 * They get a POST request if they refuse QUERY, and only POST requests from then on, until the app is restarted.
 */
suspend fun HttpClient.queryOrPost(serverUrl: String, block: HttpRequestBuilder.() -> Unit): HttpResponse {
    if (serverUrl in serversWithoutQuery) return post(serverUrl, block)

    val queryResponse = try {
        request(serverUrl) {
            block()
            method = httpMethodQuery
        }
    } catch (e: ResponseException) {
        if (e.response.status !in queryRefusedStatusCodes) throw e
        e.response
    }
    if (queryResponse.status !in queryRefusedStatusCodes) return queryResponse

    val postResponse = post(serverUrl, block)
    // If POST is refused as well, the request was wrong and not the method.
    if (postResponse.status.isSuccess()) serversWithoutQuery += serverUrl
    return postResponse
}

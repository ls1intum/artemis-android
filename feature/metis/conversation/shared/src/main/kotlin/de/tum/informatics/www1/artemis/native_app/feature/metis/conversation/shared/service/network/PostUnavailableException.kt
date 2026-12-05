package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.network

/**
 * Thrown when the server answered successfully, but the requested post is not part of the response,
 * e.g. because it has been deleted in the meantime.
 */
class PostUnavailableException : RuntimeException("The requested post is not available")

package de.tum.informatics.www1.artemis.native_app.core.data

/** The server answered, but the requested content is not part of its answer. It is shown like a 404 of the server. */
open class ContentNotFoundException(message: String) : RuntimeException(message)

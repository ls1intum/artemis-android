package de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content

import kotlinx.serialization.Serializable

@Serializable
enum class MetisCrudAction(val value: String) {
    CREATE("CREATE"),
    UPDATE("UPDATE"),
    DELETE("DELETE"),

    // Sent by the server on the conversation membership topic when a reply is posted to a thread, so that
    // members who have not read it can update their unread count. The conversation in that update is reduced.
    NEW_MESSAGE("NEW_MESSAGE"),
}
package de.tum.informatics.www1.artemis.native_app.feature.iris

/**
 * The login a chat belongs to. What another login left behind must not be shown, and a late answer must not be used.
 *
 * @property owner identifies the user on their server.
 */
internal class IrisUserSession(
    val owner: String,
    val isCurrent: () -> Boolean
)

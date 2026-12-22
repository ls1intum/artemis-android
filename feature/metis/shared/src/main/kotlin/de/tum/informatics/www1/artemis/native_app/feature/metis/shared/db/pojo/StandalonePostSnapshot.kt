package de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.pojo

import androidx.room.ColumnInfo
import kotlin.time.Instant

/**
 * A stored standalone post that is known to the server, captured before the posts are requested from the server.
 */
data class StandalonePostSnapshot(
    @ColumnInfo(name = "client_post_id")
    val clientPostId: String,
    @ColumnInfo(name = "server_post_id")
    val serverPostId: Long,
    @ColumnInfo(name = "creation_date")
    val creationDate: Instant
)

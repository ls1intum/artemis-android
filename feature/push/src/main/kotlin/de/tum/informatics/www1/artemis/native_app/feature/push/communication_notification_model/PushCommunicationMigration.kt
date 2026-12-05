package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migrates the push notification tables of the app database to the [PushCommunicationKey] with its kind.
 * Only the push notification tables are rebuilt, all other tables of the app database keep their data.
 */
object PushCommunicationMigration {

    /**
     * Version 17 of the app database added the kind to the key of the stored notifications. The stored notifications
     * cannot be assigned to the new keys, so they are removed together with their notifications in the tray.
     */
    fun migration16To17(context: Context): Migration = object : Migration(16, 17) {
        override fun migrate(db: SupportSQLiteDatabase) {
            val obsoleteNotificationIds = resetPushTables(db)

            val notificationManager = NotificationManagerCompat.from(context)
            obsoleteNotificationIds.forEach { notificationId ->
                notificationManager.cancel(notificationId)
            }
        }
    }

    /**
     * @return the ids of the Android notifications that belonged to the removed rows.
     */
    internal fun resetPushTables(db: SupportSQLiteDatabase): List<Int> {
        val notificationIds = db.query("SELECT `notification_id` FROM `push_communication`").use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(cursor.getInt(0))
                }
            }
        }

        db.execSQL("DROP TABLE IF EXISTS `push_communication_message`")
        db.execSQL("DROP TABLE IF EXISTS `push_communication`")

        // Identical to the schema that Room generates for PushCommunicationEntity and CommunicationMessageEntity.
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `push_communication` (`kind` TEXT NOT NULL, `parent_id` INTEGER NOT NULL, " +
                    "`notification_id` INTEGER NOT NULL, `notification_type` TEXT NOT NULL, `course_title` TEXT NOT NULL, " +
                    "`container_title` TEXT, `target` TEXT NOT NULL, `chat_type` TEXT, PRIMARY KEY(`kind`, `parent_id`))"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `push_communication_message` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`communication_kind` TEXT NOT NULL, `communication_parent_id` INTEGER NOT NULL, `text` TEXT NOT NULL, " +
                    "`author_id` TEXT NOT NULL, `author_name` TEXT NOT NULL, `author_image_url` TEXT, `date` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`communication_kind`, `communication_parent_id`) REFERENCES `push_communication`(`kind`, `parent_id`) " +
                    "ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `i_communication_parent_id_communication_type` " +
                    "ON `push_communication_message` (`communication_kind`, `communication_parent_id`)"
        )

        return notificationIds
    }
}

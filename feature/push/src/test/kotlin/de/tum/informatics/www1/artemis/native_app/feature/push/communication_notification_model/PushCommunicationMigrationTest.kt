package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import android.app.NotificationManager
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.core.app.NotificationCompat
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.datastore.room.RoomTypeConverters
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.entities.AnswerPostingEntity
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.entities.BasePostingEntity
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.entities.MetisPostContextEntity
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.entities.MetisUserEntity
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.entities.PostReactionEntity
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.entities.StandalonePostTagEntity
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.entities.StandalonePostingEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.time.Clock
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The same entities and converters as the app database, so that Room validates the complete schema after the migration.
 */
@Database(
    entities = [
        MetisUserEntity::class,
        BasePostingEntity::class,
        AnswerPostingEntity::class,
        StandalonePostingEntity::class,
        StandalonePostTagEntity::class,
        PostReactionEntity::class,
        MetisPostContextEntity::class,
        PushCommunicationEntity::class,
        CommunicationMessageEntity::class
    ],
    exportSchema = false,
    version = 18,
)
@TypeConverters(RoomTypeConverters::class)
abstract class MigrationTestAppDatabase : RoomDatabase() {
    abstract fun pushCommunicationDao(): PushCommunicationDao
}

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class PushCommunicationMigrationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseName = "migration_test_db"

    private val metisTables = listOf(
        "users" to 1,
        "postings" to 2,
        "standalone_postings" to 1,
        "answer_postings" to 1,
        "post_tags" to 1,
        "reactions" to 1,
        "metis_post_context" to 1
    )

    @After
    fun tearDown() {
        context.deleteDatabase(databaseName)
    }

    @Test
    fun `migration from 16 keeps the metis data and resets the push tables`() = runTest {
        createVersion16Database()
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        listOf(7, 8).forEach { notificationId -> notificationManager.notify(notificationId, trayNotification()) }

        val database = Room.databaseBuilder(context, MigrationTestAppDatabase::class.java, databaseName)
            .addMigrations(PushCommunicationMigration.migration16To17(context), PushCommunicationMigration.migration17To18)
            .allowMainThreadQueries()
            .build()

        val sqlite = database.openHelper.writableDatabase
        metisTables.forEach { (table, rows) ->
            assertEquals(rows, count(sqlite, table), table)
        }
        assertEquals(0, count(sqlite, "push_communication"))
        assertEquals(0, count(sqlite, "push_communication_message"))
        assertEquals(emptyList(), notificationManager.activeNotifications.map { it.id })

        // The composite key and its cascade work after the migration.
        val dao = database.pushCommunicationDao()
        val conversation = PushCommunicationKey(PushCommunicationKind.CONVERSATION, 51)
        val thread = PushCommunicationKey(PushCommunicationKind.THREAD, 51)
        listOf(conversation, thread).forEachIndexed { index, key ->
            dao.insertPushCommunication(communication(key, notificationId = index + 1))
            dao.insertSelfMessage(key, index + 1, "5", "Markus Paulsen", null, "text", Clock.System.now())
        }
        dao.deleteCommunication(conversation.kind, conversation.id)

        assertNull(dao.findCommunication(conversation.kind, conversation.id))
        assertEquals(0, dao.getCommunicationMessages(conversation.kind, conversation.id).size)
        assertEquals(1, dao.getCommunicationMessages(thread.kind, thread.id).size)

        database.close()
    }

    @Test
    fun `migration from 17 keeps the stored notifications without a post id`() = runTest {
        createVersion16Database()
        // Upgraded to the exact push tables of version 17, with one stored notification.
        val helper = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(databaseName)
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(17) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) = Unit
                    override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                        PushCommunicationMigration.resetPushTables(db)
                    }
                })
                .build()
        )
        helper.writableDatabase.apply {
            execSQL(
                "INSERT INTO push_communication (kind, parent_id, notification_id, notification_type, course_title, container_title, target, chat_type) " +
                        "VALUES ('CONVERSATION', 11, 7, 'NEW_POST_NOTIFICATION', 'Test Course', 'random', '{}', 'channel')"
            )
            execSQL(
                "INSERT INTO push_communication_message (communication_kind, communication_parent_id, text, author_id, author_name, author_image_url, date) " +
                        "VALUES ('CONVERSATION', 11, 'text', '6', 'Other Person', NULL, 0)"
            )
        }
        helper.close()

        val database = Room.databaseBuilder(context, MigrationTestAppDatabase::class.java, databaseName)
            .addMigrations(PushCommunicationMigration.migration16To17(context), PushCommunicationMigration.migration17To18)
            .allowMainThreadQueries()
            .build()

        val dao = database.pushCommunicationDao()
        assertEquals(7, dao.findCommunication(PushCommunicationKind.CONVERSATION, 11)?.notificationId)
        val message = dao.getCommunicationMessages(PushCommunicationKind.CONVERSATION, 11).single()
        assertEquals("text", message.text)
        assertNull(message.postId)
        metisTables.forEach { (table, rows) ->
            assertEquals(rows, count(database.openHelper.writableDatabase, table), table)
        }

        database.close()
    }

    /**
     * Creates the current schema with Room, adds rows to every Metis table and replaces the push tables by their
     * exact schema of version 16, as created by the app until version 16.
     */
    private fun createVersion16Database() {
        val current = Room.databaseBuilder(context, MigrationTestAppDatabase::class.java, databaseName)
            .allowMainThreadQueries()
            .build()
        val sqlite = current.openHelper.writableDatabase
        sqlite.execSQL("INSERT INTO users (server_id, id, name, image_url) VALUES ('server', 5, 'Markus Paulsen', NULL)")
        sqlite.execSQL(
            "INSERT INTO postings (id, server_id, type, author_id, creation_date, updated_date, content, author_role, is_saved, has_forwarded_messages) " +
                    "VALUES ('post', 'server', 'STANDALONE', 5, 0, NULL, 'post', NULL, NULL, NULL), " +
                    "('answer', 'server', 'ANSWER', 5, 0, NULL, 'answer', NULL, NULL, NULL)"
        )
        sqlite.execSQL(
            "INSERT INTO standalone_postings (post_id, title, context, display_priority, resolved, live_created) " +
                    "VALUES ('post', NULL, NULL, NULL, 0, 0)"
        )
        sqlite.execSQL("INSERT INTO answer_postings (post_id, parent_post_id, resolves_post) VALUES ('answer', 'post', 0)")
        sqlite.execSQL("INSERT INTO post_tags (post_id, tag) VALUES ('post', 'tag')")
        sqlite.execSQL("INSERT INTO reactions (server_id, post_id, emoji, author_id, id) VALUES ('server', 'post', 'smile', 5, 1)")
        sqlite.execSQL(
            "INSERT INTO metis_post_context (server_id, course_id, conversation_id, server_post_id, client_post_id, type) " +
                    "VALUES ('server', 3, 11, 51, 'post', 'POST')"
        )
        current.close()

        val database = SQLiteDatabase.openDatabase(context.getDatabasePath(databaseName).path, null, SQLiteDatabase.OPEN_READWRITE)
        database.execSQL("DROP TABLE push_communication_message")
        database.execSQL("DROP TABLE push_communication")
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `push_communication` (`parent_id` INTEGER NOT NULL, `notification_id` INTEGER NOT NULL, " +
                    "`notification_type` TEXT NOT NULL, `course_title` TEXT NOT NULL, `container_title` TEXT, `target` TEXT NOT NULL, " +
                    "`chat_type` TEXT, PRIMARY KEY(`parent_id`))"
        )
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `push_communication_message` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`communication_parent_id` INTEGER NOT NULL, `text` TEXT NOT NULL, `author_id` TEXT NOT NULL, " +
                    "`author_name` TEXT NOT NULL, `author_image_url` TEXT, `date` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`communication_parent_id`) REFERENCES `push_communication`(`parent_id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `i_communication_parent_id_communication_type` ON `push_communication_message` (`communication_parent_id`)"
        )
        database.execSQL(
            "INSERT INTO push_communication (parent_id, notification_id, notification_type, course_title, container_title, target, chat_type) " +
                    "VALUES (51, 7, 'NEW_POST_NOTIFICATION', 'Test Course', 'random', '{}', 'channel'), " +
                    "(17, 8, 'NEW_ANSWER_NOTIFICATION', 'Test Course', 'random', '{}', NULL)"
        )
        database.execSQL(
            "INSERT INTO push_communication_message (communication_parent_id, text, author_id, author_name, author_image_url, date) " +
                    "VALUES (51, 'text', '6', 'Other Person', NULL, 0), (17, 'text', '6', 'Other Person', NULL, 0)"
        )
        database.version = 16
        database.close()
    }

    private fun count(sqlite: androidx.sqlite.db.SupportSQLiteDatabase, table: String): Int =
        sqlite.query("SELECT COUNT(*) FROM `$table`").use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

    private fun trayNotification() = NotificationCompat.Builder(context, "communication")
        .setSmallIcon(android.R.drawable.ic_dialog_info)
        .build()

    private fun communication(key: PushCommunicationKey, notificationId: Int) = PushCommunicationEntity(
        kind = key.kind,
        parentId = key.id,
        notificationId = notificationId,
        notificationTypeString = StandaloneType,
        courseTitle = "Test Course",
        containerTitle = "random",
        targetString = "{}",
        conversationTypeString = null
    )

    private companion object {
        const val StandaloneType = "NEW_POST_NOTIFICATION"
    }
}

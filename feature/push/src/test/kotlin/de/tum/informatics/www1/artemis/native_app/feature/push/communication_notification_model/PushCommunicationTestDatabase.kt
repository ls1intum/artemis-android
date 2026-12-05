package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import de.tum.informatics.www1.artemis.native_app.core.datastore.room.RoomTypeConverters
import de.tum.informatics.www1.artemis.native_app.feature.push.PushCommunicationDatabaseProvider

/**
 * In-memory database that only contains the push notification tables, for unit tests of the push module.
 */
@Database(
    entities = [
        PushCommunicationEntity::class,
        CommunicationMessageEntity::class
    ],
    exportSchema = false,
    version = 1,
)
@TypeConverters(RoomTypeConverters::class)
abstract class PushCommunicationTestDatabase : RoomDatabase() {
    abstract fun pushCommunicationDao(): PushCommunicationDao
}

class PushCommunicationTestDatabaseProvider(context: Context) : PushCommunicationDatabaseProvider {
    override val database: PushCommunicationTestDatabase = Room
        .inMemoryDatabaseBuilder(context, PushCommunicationTestDatabase::class.java)
        .allowMainThreadQueries()
        .build()

    override val pushCommunicationDao: PushCommunicationDao
        get() = database.pushCommunicationDao()
}

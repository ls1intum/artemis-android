package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.feature.calendar.model.CalendarEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

internal val NOW: Instant = Instant.parse("2026-12-31T23:30:00Z")

internal val DEADLINE = CalendarEvent(CalendarEvent.Type.DEADLINE, "Lorem", NOW + 3.hours)

internal class InMemoryPreferences : DataStore<Preferences> {
    private val mutex = Mutex()

    override val data = MutableStateFlow(emptyPreferences())

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        mutex.withLock { transform(data.value).also { data.value = it } }
}

internal class FakeWidgets(var ids: List<Int>) : CalendarWidgets {
    var redrawCount = 0
    var onRedraw: suspend () -> Unit = {}

    override fun installedIds(): List<Int> = ids

    override suspend fun redrawAll() {
        redrawCount++
        onRedraw()
    }
}

internal class FakeClock(var now: Instant = NOW) : Clock {
    override fun now(): Instant = now
}

internal fun selection(token: SessionToken, courseId: Long = 3, revision: String = "a") =
    CalendarWidgetSelection(courseId, "Ipsum", token.serverUrl, token.loginName, revision)

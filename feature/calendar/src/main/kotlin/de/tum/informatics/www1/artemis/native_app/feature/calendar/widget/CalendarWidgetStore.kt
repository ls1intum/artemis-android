package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

internal val Context.calendarWidgetDataStore by preferencesDataStore("calendar_widget")

/**
 * Stores the chosen course and the loaded events of every widget, by the id of the widget.
 */
internal class CalendarWidgetStore(private val dataStore: DataStore<Preferences>) {

    private companion object {
        const val SELECTION_PREFIX = "selection_"
        const val CONTENT_PREFIX = "content_"
    }

    private val json = Json { ignoreUnknownKeys = true }

    fun state(widgetId: Int): Flow<CalendarWidgetState> = dataStore.data
        .map { it.readState(widgetId) }
        .distinctUntilChanged()

    suspend fun states(widgetIds: List<Int>): Map<Int, CalendarWidgetState> {
        val preferences = dataStore.data.first()
        return widgetIds.associateWith { preferences.readState(it) }
    }

    /**
     * Stores a newly chosen course and removes the events of the previous one.
     */
    suspend fun select(widgetId: Int, selection: CalendarWidgetSelection) {
        dataStore.edit {
            it[selectionKey(widgetId)] = json.encodeToString(selection)
            it.remove(contentKey(widgetId))
        }
    }

    /**
     * Stores loaded events, unless another course was chosen since [expected] was read or the widget was removed.
     */
    suspend fun setLoaded(widgetId: Int, expected: CalendarWidgetSelection, token: SessionToken, loaded: LoadedEvents) =
        editIfSelected(widgetId, expected) {
            it[contentKey(widgetId)] = json.encodeToString(CalendarWidgetContent(token, loaded))
        }

    /**
     * Stores that loading failed. Events that this login has loaded before are kept.
     */
    suspend fun setFailed(widgetId: Int, expected: CalendarWidgetSelection, token: SessionToken) =
        editIfSelected(widgetId, expected) {
            if (it.readState(widgetId).content?.isLoadedBy(token) != true) {
                it[contentKey(widgetId)] = json.encodeToString(CalendarWidgetContent(token, loaded = null))
            }
        }

    /**
     * Removes the chosen course with its events, unless another one was chosen since [expected] was read.
     */
    suspend fun deselect(widgetId: Int, expected: CalendarWidgetSelection) =
        editIfSelected(widgetId, expected) { it.removeWidget(widgetId) }

    suspend fun clearContent(widgetId: Int) {
        dataStore.edit { it.remove(contentKey(widgetId)) }
    }

    suspend fun clearAllContents() {
        dataStore.edit { preferences ->
            preferences.asMap().keys.filter { it.name.startsWith(CONTENT_PREFIX) }.forEach { preferences.remove(it) }
        }
    }

    suspend fun delete(widgetId: Int) {
        dataStore.edit { it.removeWidget(widgetId) }
    }

    suspend fun clear() {
        dataStore.edit { it.clear() }
    }

    private suspend fun editIfSelected(
        widgetId: Int,
        expected: CalendarWidgetSelection,
        block: (MutablePreferences) -> Unit
    ) {
        dataStore.edit { if (it.readState(widgetId).selection == expected) block(it) }
    }

    private fun MutablePreferences.removeWidget(widgetId: Int) {
        remove(selectionKey(widgetId))
        remove(contentKey(widgetId))
    }

    private fun Preferences.readState(widgetId: Int) = CalendarWidgetState(
        selection = this[selectionKey(widgetId)]?.let { json.decodeFromString(it) },
        content = this[contentKey(widgetId)]?.let { json.decodeFromString(it) }
    )

    private fun selectionKey(widgetId: Int) = stringPreferencesKey(SELECTION_PREFIX + widgetId)

    private fun contentKey(widgetId: Int) = stringPreferencesKey(CONTENT_PREFIX + widgetId)
}

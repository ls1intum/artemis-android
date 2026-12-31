package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget

/**
 * The calendar widgets on the home screen.
 */
internal interface CalendarWidgets {

    /**
     * The ids of all widgets the system knows.
     */
    fun installedIds(): List<Int>

    /**
     * Draws all widgets from what is stored, without network, and plans the next time they have to be drawn again.
     */
    suspend fun redrawAll()
}

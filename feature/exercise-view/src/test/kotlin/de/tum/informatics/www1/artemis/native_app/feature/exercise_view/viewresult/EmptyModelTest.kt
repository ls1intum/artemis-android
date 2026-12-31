package de.tum.informatics.www1.artemis.native_app.feature.exercise_view.viewresult

import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.viewresult.isEmptyModel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmptyModelTest {
    @Test
    fun `models of all versions without elements are empty`() {
        assertTrue(isEmptyModel("""{"version":"4.0.0","nodes":[],"edges":[]}"""))
        assertTrue(isEmptyModel("""{"version":"3.0.0","elements":{},"relationships":{}}"""))
        assertTrue(isEmptyModel("""{"version":"2.0.0","elements":[],"relationships":[]}"""))
    }

    @Test
    fun `models with elements and invalid models are not empty`() {
        assertFalse(isEmptyModel("""{"version":"4.0.0","nodes":[{"id":"a"}]}"""))
        assertFalse(isEmptyModel("""{"version":"3.0.0","elements":{"a":{"id":"a"}}}"""))
        assertFalse(isEmptyModel("{}"))
        assertFalse(isEmptyModel("not a model"))
        assertFalse(isEmptyModel("[]"))
    }
}

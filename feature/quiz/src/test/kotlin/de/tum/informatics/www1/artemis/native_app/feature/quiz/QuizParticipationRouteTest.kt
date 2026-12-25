package de.tum.informatics.www1.artemis.native_app.feature.quiz

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.navigation.KSerializableNavType
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class QuizParticipationRouteTest {

    private val navType = KSerializableNavType(
        isNullableAllowed = false,
        serializer = QuizType.WorkableQuizType.serializer()
    )

    @Test
    fun `the practice mode is kept in the route`() {
        val routeValue = navType.serializeAsValue(QuizType.Practice)

        assertEquals(QuizType.Practice, navType.parseValue(Uri.decode(routeValue)))
    }

    @Test
    fun `the live mode is kept in the route`() {
        val routeValue = navType.serializeAsValue(QuizType.Live)

        assertEquals(QuizType.Live, navType.parseValue(Uri.decode(routeValue)))
    }
}

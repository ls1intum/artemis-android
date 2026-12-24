package de.tum.informatics.www1.artemis.native_app.core.ui.remote_images

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(UnitTest::class)
class ReviewSessionStateTest {
    private val session = ArtemisContextImpl.LoggedIn("https://artemis.example", "token", "student")

    @Test fun `the not yet restored initial context is loading and not an error`() {
        assertEquals(ReviewSessionState.Loading, resolveReviewSession(null, ArtemisContextImpl.Empty))
    }

    @Test fun `the first restored login pins the session`() {
        assertEquals(ReviewSessionState.Active(session), resolveReviewSession(null, session))
        val course = ArtemisContextImpl.Course(session.serverUrl, session.authToken, session.loginName, 1)
        assertEquals(ReviewSessionState.Active(course), resolveReviewSession(null, course))
    }

    @Test fun `a server without login is unavailable`() {
        assertEquals(ReviewSessionState.Unavailable, resolveReviewSession(null, ArtemisContextImpl.ServerSelected(session.serverUrl)))
    }

    @Test fun `a pinned session continues when the server renews its token`() {
        assertEquals(ReviewSessionState.Active(session), resolveReviewSession(session, session.copy(authToken = "renewed")))
    }

    @Test fun `a pinned session ends when account or server change or the user logs out`() {
        assertEquals(ReviewSessionState.Active(session), resolveReviewSession(session, session.copy()))
        assertEquals(ReviewSessionState.Unavailable, resolveReviewSession(session, session.copy(loginName = "other")))
        assertEquals(ReviewSessionState.Unavailable, resolveReviewSession(session, session.copy(serverUrl = "https://other.example")))
        assertEquals(ReviewSessionState.Unavailable, resolveReviewSession(session, ArtemisContextImpl.ServerSelected(session.serverUrl)))
        assertEquals(ReviewSessionState.Unavailable, resolveReviewSession(session, ArtemisContextImpl.Empty))
    }
}

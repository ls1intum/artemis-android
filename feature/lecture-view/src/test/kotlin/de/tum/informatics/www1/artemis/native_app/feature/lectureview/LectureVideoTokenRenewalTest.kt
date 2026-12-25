package de.tum.informatics.www1.artemis.native_app.feature.lectureview

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalArtemisContextProvider
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class LectureVideoTokenRenewalTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val provider = object : ArtemisContextProvider {
        override val stateFlow = MutableStateFlow(session("alice", token = "first"))

        override fun setCourseId(courseId: Long) = Unit

        override fun clearCourseId() = Unit
    }

    private var dismissals = 0

    @Test
    fun `the video goes on with a renewed token and closes for another user`() {
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalArtemisContextProvider provides provider) {
                    LectureVideoPlayer(
                        url = "https://a.test/recording.mp4",
                        identity = "unit/3",
                        onDismiss = { dismissals++ }
                    )
                }
            }
        }
        val player = assertNotNull(currentPlayer())

        provider.stateFlow.value = session("alice", token = "second")
        assertSame(player, currentPlayer())
        assertEquals(0, dismissals)

        provider.stateFlow.value = session("bob", token = "third")
        compose.runOnIdle { assertEquals(1, dismissals) }
    }

    private fun currentPlayer(): Player? = compose.runOnIdle {
        findPlayerView(compose.activity.window.decorView)?.player
    }

    private fun findPlayerView(view: View): PlayerView? = when (view) {
        is PlayerView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findPlayerView(view.getChildAt(it)) }
        else -> null
    }

    private fun session(loginName: String, token: String): ArtemisContext =
        ArtemisContextImpl.LoggedIn("https://a.test", token, loginName)
}

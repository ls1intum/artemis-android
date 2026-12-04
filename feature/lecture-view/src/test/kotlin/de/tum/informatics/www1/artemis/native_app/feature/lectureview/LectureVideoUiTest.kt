package de.tum.informatics.www1.artemis.native_app.feature.lectureview

import android.content.Context
import android.widget.ImageButton
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.lecture_units.LectureUnitAttachmentVideo
import de.tum.informatics.www1.artemis.native_app.core.ui.LinkOpener
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalLinkOpener
import de.tum.informatics.www1.artemis.native_app.core.ui.R as CoreR
import de.tum.informatics.www1.artemis.native_app.feature.lectureview.lecture_units.LectureUnitVideoUi
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@org.junit.experimental.categories.Category(
    de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest::class
)
class LectureVideoUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test(timeout = 60000)
    fun nativeFullscreenButtonFollowsExternalExitAndEnter() {
        val fullscreen = mutableStateOf(false)
        compose.setContent {
            LecturePlayerView(null, fullscreen.value, Modifier) { fullscreen.value = it }
        }
        lateinit var nativeButton: ImageButton
        compose.runOnIdle {
            nativeButton = compose.activity.findViewById(androidx.media3.ui.R.id.exo_fullscreen)
            assertEquals("Enter fullscreen", nativeButton.contentDescription.toString())
            nativeButton.performClick()
        }
        compose.runOnIdle {
            assertTrue(fullscreen.value)
            assertEquals("Exit fullscreen", nativeButton.contentDescription.toString())
            fullscreen.value = false // The app's separate Exit fullscreen control.
        }
        compose.runOnIdle {
            assertEquals("Enter fullscreen", nativeButton.contentDescription.toString())
            fullscreen.value = true // The app's separate Fullscreen control.
        }
        compose.runOnIdle {
            assertEquals("Exit fullscreen", nativeButton.contentDescription.toString())
            nativeButton.performClick()
        }
        compose.runOnIdle { assertFalse(fullscreen.value) }
    }

    @Test
    fun nativeVideoNavigatesToAFullWindowPageInsteadOfOpeningADialog() {
        var request: de.tum.informatics.www1.artemis.native_app.core.ui.media.MediaPageRequest? =
            null
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(
                    LocalLinkOpener provides
                        object : LinkOpener {
                            override fun openLink(url: String) {}

                            override fun openMediaPage(
                                value:
                                    de.tum.informatics.www1.artemis.native_app.core.ui.media.MediaPageRequest
                            ): Boolean {
                                request = value
                                return true
                            }
                        }
                ) {
                    LectureUnitVideoUi(
                        Modifier,
                        LectureUnitAttachmentVideo(
                            id = 3,
                            name = "Recording",
                            videoSource = "https://a.test/lecture.MP4?signature=private",
                        ),
                        {},
                    )
                }
            }
        }
        compose
            .onNodeWithText(context.getString(R.string.lecture_view_open_video_link_button))
            .performClick()
        compose.runOnIdle {
            assertNotNull("Native video must navigate instead of creating a Dialog", request)
        }
    }

    @Test
    fun videoPagePassesLectureIdSoPdfPositionMatchesRowTap() {
        var request: de.tum.informatics.www1.artemis.native_app.core.ui.media.MediaPageRequest? =
            null
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(
                    LocalLinkOpener provides
                        object : LinkOpener {
                            override fun openLink(url: String) {}

                            override fun openMediaPage(
                                value:
                                    de.tum.informatics.www1.artemis.native_app.core.ui.media.MediaPageRequest
                            ): Boolean {
                                request = value
                                return true
                            }
                        }
                ) {
                    LectureUnitVideoUi(
                        Modifier,
                        LectureUnitAttachmentVideo(
                            id = 3,
                            name = "Recording",
                            videoSource = "https://a.test/lecture.MP4",
                            attachment =
                                de.tum.informatics.www1.artemis.native_app.core.model.lecture
                                    .Attachment(
                                        id = 4,
                                        name = "Slides",
                                        link = "https://a.test/slides.pdf",
                                        attachmentType =
                                            de.tum.informatics.www1.artemis.native_app.core.model.lecture.Attachment.AttachmentType.FILE,
                                    ),
                        ),
                        {},
                        lectureId = 7,
                    )
                }
            }
        }
        compose
            .onNodeWithText(context.getString(R.string.lecture_view_open_video_link_button))
            .performClick()
        compose.runOnIdle {
            assertEquals("lecture/7/attachment/4", request?.relatedPdf?.identity)
        }
    }

    @Test
    fun providerButtonUsesIsolatedLecturePageOpener() {
        var provider: String? = null
        var external: String? = null
        val opener =
            object : LinkOpener {
                override fun openLink(url: String) {
                    external = url
                }

                override fun openLectureVideoPage(url: String) {
                    provider = url
                }
            }
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalLinkOpener provides opener) {
                    LectureUnitVideoUi(
                        Modifier,
                        LectureUnitAttachmentVideo(
                            id = 1,
                            videoSource = "https://provider.test/watch?v=1",
                        ),
                        {},
                    )
                }
            }
        }
        compose
            .onNodeWithText(context.getString(R.string.lecture_view_open_video_link_button))
            .performClick()
        compose.runOnIdle {
            assertEquals("https://provider.test/watch?v=1", provider)
            assertNull(external)
        }
    }

    @Test
    fun invalidSourceShowsAccessibleRecoveryWithoutOpeningBrowser() {
        var external = false
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(
                    LocalLinkOpener provides
                        object : LinkOpener {
                            override fun openLink(url: String) {
                                external = true
                            }
                        }
                ) {
                    LectureUnitVideoUi(
                        Modifier,
                        LectureUnitAttachmentVideo(id = 2, videoSource = "javascript:alert(1)"),
                        {},
                    )
                }
            }
        }
        compose
            .onNodeWithText(context.getString(R.string.lecture_view_open_video_link_button))
            .performClick()
        compose
            .onNodeWithText(context.getString(CoreR.string.lecture_media_invalid))
            .assertIsDisplayed()
        compose.runOnIdle { assertFalse(external) }
    }
}

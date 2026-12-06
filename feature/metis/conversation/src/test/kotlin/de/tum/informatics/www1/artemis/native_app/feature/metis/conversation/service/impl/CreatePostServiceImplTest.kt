package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.impl

import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkContinuation
import androidx.work.WorkManager
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.work.BaseCreatePostWorker
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.assertEquals

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CreatePostServiceImplTest {

    private val workManager: WorkManager = mockk()
    private val enqueuedRequest = slot<OneTimeWorkRequest>()

    @Before
    fun setUp() {
        mockkObject(WorkManager)
        every { WorkManager.getInstance(any()) } returns workManager
        every {
            workManager.beginUniqueWork(any<String>(), any<ExistingWorkPolicy>(), capture(enqueuedRequest))
        } returns mockk<WorkContinuation>(relaxed = true)
    }

    @After
    fun tearDown() {
        unmockkObject(WorkManager)
    }

    @Test
    fun `retrying a thread answer schedules an answer post for the parent post`() {
        val service = CreatePostServiceImpl(RuntimeEnvironment.getApplication())

        service.retryCreateAnswerPost(
            courseId = 1L,
            conversationId = 2L,
            parentPostId = 42L,
            clientSidePostId = "client-side-id",
            content = "Answer content",
            forwardedSourcePostList = emptyList()
        )

        val inputData = enqueuedRequest.captured.workSpec.input
        assertEquals(
            BaseCreatePostWorker.PostType.ANSWER_POST.name,
            inputData.getString(BaseCreatePostWorker.KEY_POST_TYPE)
        )
        assertEquals(42L, inputData.getLong(BaseCreatePostWorker.KEY_PARENT_POST_ID, 0L))
    }
}

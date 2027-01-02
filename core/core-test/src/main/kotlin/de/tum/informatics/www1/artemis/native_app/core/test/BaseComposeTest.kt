package de.tum.informatics.www1.artemis.native_app.core.test

import android.content.Context
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import de.tum.informatics.www1.artemis.native_app.core.test.test_setup.DefaultTimeoutMillis
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.koin.test.KoinTest
import kotlin.time.Duration.Companion.milliseconds

abstract class BaseComposeTest : KoinTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @OptIn(ExperimentalCoroutinesApi::class)
    val testDispatcher = UnconfinedTestDispatcher()

    protected val context: Context get() = InstrumentationRegistry.getInstrumentation().context

    /**
     * Run a block of code with a timeout. The default test timeout is multiplied by the
     * given [timeoutMultiplier].
     * @param timeoutMultiplier The multiplier for the default test timeout. Can be used to increase
     *                          the timeout for flaky tests
     */
    fun <T> runBlockingWithTestTimeout(
        timeoutMultiplier: Int = 1,
        block: suspend () -> T
    ): T {
        return runBlocking {
            withTimeout(DefaultTimeoutMillis * timeoutMultiplier) {
                block()
            }
        }
    }

    /**
     * Waits for a node that a view model on the [testDispatcher] shows after a delay, e.g. the debounce of a search. The time
     * of the dispatcher advances for as long as this waits: advancing it once does nothing for a delay that starts later.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun waitUntilExistsAfterDelay(matcher: SemanticsMatcher) {
        composeTestRule.waitUntil(DefaultTimeoutMillis) {
            testDispatcher.scheduler.advanceTimeBy(100.milliseconds)
            composeTestRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
    }
}

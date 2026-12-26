package de.tum.informatics.www1.artemis.native_app.feature.iris.context

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.CourseService
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.ProgrammingExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisChatMode
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus

/**
 * The lectures and exercises of a course Iris can talk about.
 */
internal class IrisContextViewModel(
    private val courseId: Long,
    private val courseService: CourseService,
    coroutineContext: CoroutineContext = EmptyCoroutineContext
) : ViewModel() {

    private val scope = viewModelScope + coroutineContext

    private val _contexts = MutableStateFlow<DataState<List<IrisContext>>>(DataState.Loading())
    val contexts: StateFlow<DataState<List<IrisContext>>> = _contexts.asStateFlow()

    init {
        load()
    }

    fun load() {
        _contexts.value = DataState.Loading()
        scope.launch {
            _contexts.value = when (val response = courseService.getCourseWithContent(courseId)) {
                is NetworkResponse.Response -> DataState.Success(response.data.irisContexts)
                is NetworkResponse.Failure -> DataState.Failure(response.exception)
            }
        }
    }

    private val Course.irisContexts: List<IrisContext>
        get() = lectures.mapNotNull { lecture ->
            lecture.id?.let { IrisContext(IrisChatMode.Lecture, it, lecture.title) }
        } + exercises.mapNotNull { exercise ->
            val mode = when (exercise) {
                is TextExercise -> IrisChatMode.TextExercise
                is ProgrammingExercise -> IrisChatMode.ProgrammingExercise
                else -> return@mapNotNull null
            }
            exercise.id?.let { IrisContext(mode, it, exercise.title) }
        }
}

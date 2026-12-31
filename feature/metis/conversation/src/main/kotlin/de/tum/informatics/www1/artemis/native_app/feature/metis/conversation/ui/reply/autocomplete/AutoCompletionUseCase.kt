package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.autocomplete

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material.icons.filled.School
import de.tum.informatics.www1.artemis.native_app.core.common.flatMapLatest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.join
import de.tum.informatics.www1.artemis.native_app.core.data.orNull
import de.tum.informatics.www1.artemis.native_app.core.data.retryOnInternet
import de.tum.informatics.www1.artemis.native_app.core.data.stateIn
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.datastore.authToken
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.FileUploadExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.ModelingExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.ProgrammingExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.QuizExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.UnknownExercise
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.Lecture
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.ExerciseDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.FaqDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.LectureDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.exercise.getExerciseTypeIconId
import de.tum.informatics.www1.artemis.native_app.feature.faq.repository.FaqRepository
import de.tum.informatics.www1.artemis.native_app.feature.faq.repository.data.Faq
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.ArtemisShareLink
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisContext
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.common.getChannelIconImageVector
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.member_selection.MemberSelectionBaseViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.profile_picture.ProfilePictureData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Duration.Companion.seconds

class AutoCompletionUseCase(
    private val courseId: Long,
    private val metisContext: MetisContext,
    viewModelScope: CoroutineScope,
    private val conversationService: ConversationService,
    private val faqRepository: FaqRepository,
    private val accountService: AccountService,
    private val serverConfigurationService: ServerConfigurationService,
    private val networkStatusProvider: NetworkStatusProvider,
    private val course: StateFlow<DataState<Course>>,
    coroutineContext: CoroutineContext = EmptyCoroutineContext
) : ReplyAutoCompleteHintProvider {

    private val conversations: StateFlow<DataState<List<Conversation>>> = flatMapLatest(
        serverConfigurationService.serverUrl,
        accountService.authToken,
    ) { serverUrl, authToken, ->
        retryOnInternet(networkStatusProvider.currentNetworkStatus) {
            conversationService
                .getConversations(metisContext.courseId, authToken, serverUrl)
        }
    }
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Lazily)


    override val legalTagChars: List<Char> = listOf('@', '#')

    override var isFaqEnabled: Boolean = false

    init {
        viewModelScope.launch(coroutineContext) {
            course.collectLatest {
                if (it is DataState.Success) {
                    isFaqEnabled = it.data.faqEnabled
                }
            }
        }
    }

    override fun produceAutoCompleteHints(
        tagChar: Char,
        query: String
    ): Flow<DataState<List<AutoCompleteHintCollection>>> = when (tagChar) {
        '@' -> produceUserMentionAutoCompleteHints(query)
        '#' -> combine(
            produceExerciseAndLectureAutoCompleteHints(query),
            produceConversationAutoCompleteHints(query),
            produceFaqAutoCompletionHints(query)
        ) { exerciseAndLectureHints, conversationHints, faqHints ->
            // FAQs that are still loading or cannot be loaded must not hold back the other hints.
            exerciseAndLectureHints.join(conversationHints, DataState.Success(faqHints.orElse(emptyList())))
                .bind { (a, b, c) -> a + b + c }
        }
        else -> flowOf(DataState.Success(emptyList()))
    }.map { autoCompleteCategoriesDataState ->
        autoCompleteCategoriesDataState.bind { autoCompleteCategories ->
            autoCompleteCategories.filter { it.items.isNotEmpty() }
        }
    }

    /**
     * The markup that the picker inserts for what a link shared to the conversation points at. Each target waits only
     * for the data it is looked up in, and all of it for at most [REFERENCE_TIMEOUT].
     * @return null if the target is not offered by the picker, its data cannot be loaded in time, or it has no match.
     */
    internal suspend fun resolveReference(target: ArtemisShareLink.Target): String? = withTimeoutOrNull(REFERENCE_TIMEOUT) {
        when (target) {
            is ArtemisShareLink.Target.Exercise -> loadedCourse()?.exercises
                ?.firstOrNull { it.id == target.exerciseId }
                ?.let(::exerciseReference)
            is ArtemisShareLink.Target.Lecture -> loadedCourse()?.lectures
                ?.firstOrNull { it.id == target.lectureId }
                ?.let(::lectureReference)
            is ArtemisShareLink.Target.Faq -> {
                // Read from the course itself, isFaqEnabled is set asynchronously.
                if (loadedCourse()?.faqEnabled != true) return@withTimeoutOrNull null
                faqRepository.getFaqs()
                    .firstOrNull { it is DataState.Success || it is DataState.Failure }
                    ?.orNull()
                    ?.firstOrNull { it.id == target.faqId }
                    ?.let(::faqReference)
            }
            is ArtemisShareLink.Target.Channel -> conversations
                .first { it is DataState.Success || it is DataState.Failure }
                .orNull()
                ?.filterIsInstance<ChannelChat>()
                ?.firstOrNull { it.id == target.conversationId }
                ?.let(::channelReference)
        }
    }

    private suspend fun loadedCourse(): Course? =
        course.first { it is DataState.Success || it is DataState.Failure }.orNull()

    /**
     * @return null for an exercise that the picker does not offer.
     */
    private fun exerciseReference(exercise: Exercise): String? {
        val exerciseTag = when (exercise) {
            is FileUploadExercise -> "file-upload"
            is ModelingExercise -> "modeling"
            is ProgrammingExercise -> "programming"
            is QuizExercise -> "quiz"
            is TextExercise -> "text"
            is UnknownExercise -> return null
        }
        if (exercise.title == null) return null
        val exerciseId = exercise.id ?: return null
        val link = ExerciseDeeplinks.ToExercise.markdownLink(courseId, exerciseId)
        return "[$exerciseTag]${exercise.title}($link)[/$exerciseTag]"
    }

    private fun lectureReference(lecture: Lecture): String? {
        val lectureId = lecture.id ?: return null
        val link = LectureDeeplinks.ToLecture.markdownLink(courseId, lectureId)
        return "[lecture]${lecture.title}($link)[/lecture]"
    }

    private fun faqReference(faq: Faq): String {
        val link = FaqDeeplinks.ToFaq.markdownLink(courseId, faq.id)
        return "[faq]${faq.questionTitle}($link)[/faq]"
    }

    private fun channelReference(channel: ChannelChat): String = "[channel]${channel.name}(${channel.id})[/channel]"

    private fun produceUserMentionAutoCompleteHints(query: String): Flow<DataState<List<AutoCompleteHintCollection>>> {
        val queryToShortCollection = AutoCompleteHintCollection(
            type = AutoCompleteType.USERS,
            items = listOf(AutoCompleteHint.UserSearchQueryTooShort)
        )
        if (query.length < MemberSelectionBaseViewModel.MINIMUM_QUERY_LENGTH) return flowOf(DataState.Success(listOf(queryToShortCollection)))

        return flatMapLatest(
            accountService.authToken,
            serverConfigurationService.serverUrl
        ) { authToken, serverUrl ->
            retryOnInternet(networkStatusProvider.currentNetworkStatus) {
                conversationService
                    .searchForPotentialCommunicationParticipants(
                        courseId = metisContext.courseId,
                        query = query,
                        includeStudents = true,
                        includeTutors = true,
                        includeInstructors = true,
                        authToken = authToken,
                        serverUrl = serverUrl
                    )
                    .bind { users ->
                        AutoCompleteHintCollection(
                            type = AutoCompleteType.USERS,
                            items = users.map {
                                AutoCompleteHint.Data(
                                    it.name.orEmpty(),
                                    replacementText = "[user]${it.name}(${it.username})[/user]",
                                    id = it.username.orEmpty(),
                                    icon = AutoCompleteIcon.ProfilePicture(
                                        ProfilePictureData.fromAccount(
                                            it
                                        )
                                    )
                                )
                            }
                        ).let(::listOf)
                    }
            }
        }
    }

    private fun produceExerciseAndLectureAutoCompleteHints(query: String): Flow<DataState<List<AutoCompleteHintCollection>>> =
        course.map { courseDataState ->
            courseDataState.bind { course ->
                val exerciseAutoCompleteItems = course.exercises
                    .filter { it.title.orEmpty().contains(query, ignoreCase = true) }
                    .mapNotNull { exercise ->
                        val replacementText = exerciseReference(exercise) ?: return@mapNotNull null
                        val exerciseTitle = exercise.title ?: return@mapNotNull null
                        val exerciseId = exercise.id ?: return@mapNotNull null

                        AutoCompleteHint.Data(
                            hint = exerciseTitle,
                            replacementText = replacementText,
                            id = "Exercise:$exerciseId",
                            icon = AutoCompleteIcon.DrawableFromId(getExerciseTypeIconId(exercise))
                        )
                    }

                val lectureAutoCompleteItems = course.lectures
                    .filter { it.title.contains(query, ignoreCase = true) }
                    .mapNotNull { lecture ->
                        val replacementText = lectureReference(lecture) ?: return@mapNotNull null

                        AutoCompleteHint.Data(
                            hint = lecture.title,
                            replacementText = replacementText,
                            id = "Lecture:${lecture.id}",
                            icon = AutoCompleteIcon.DrawableFromImageVector(Icons.Default.School)
                        )
                    }

                listOf(
                    AutoCompleteHintCollection(
                        type = AutoCompleteType.EXERCISES,
                        items = exerciseAutoCompleteItems
                    ),
                    AutoCompleteHintCollection(
                        type = AutoCompleteType.LECTURES,
                        items = lectureAutoCompleteItems
                    )
                )
            }
        }

    private fun produceConversationAutoCompleteHints(query: String): Flow<DataState<List<AutoCompleteHintCollection>>> =
        conversations.map { conversationsDataState ->
            conversationsDataState.bind { conversations ->
                val conversationAutoCompleteItems = conversations
                    .filterIsInstance<ChannelChat>()
                    .filter { it.name.contains(query, ignoreCase = true) }
                    .map { channel ->
                        AutoCompleteHint.Data(
                            hint = channel.name,
                            replacementText = channelReference(channel),
                            id = "Channel:${channel.id}",
                            icon = AutoCompleteIcon.DrawableFromImageVector(
                                getChannelIconImageVector(channel)
                            )
                        )
                    }

                listOf(
                    AutoCompleteHintCollection(
                        type = AutoCompleteType.CHANNELS,
                        items = conversationAutoCompleteItems
                    )
                )
            }
        }

    private fun produceFaqAutoCompletionHints(query: String): Flow<DataState<List<AutoCompleteHintCollection>>> {
        if (!isFaqEnabled) return flowOf(DataState.Success(emptyList()))

        return faqRepository.getFaqs().map { faqsDataState ->
            faqsDataState.bind { faqs ->
                val faqAutoCompleteItems = faqs
                    .filter { it.questionTitle.contains(query, ignoreCase = true) }
                    .map { faq ->
                        AutoCompleteHint.Data(
                            hint = faq.questionTitle,
                            replacementText = faqReference(faq),
                            id = "Faq:${faq.id}",
                            icon = AutoCompleteIcon.DrawableFromImageVector(Icons.Default.QuestionMark)
                        )
                    }

                listOf(
                    AutoCompleteHintCollection(
                        type = AutoCompleteType.FAQS,
                        items = faqAutoCompleteItems
                    )
                )
            }
        }
    }

    private companion object {
        /**
         * How long a shared link waits for the data of its reference before it is appended as it is.
         */
        val REFERENCE_TIMEOUT = 5.seconds
    }
}

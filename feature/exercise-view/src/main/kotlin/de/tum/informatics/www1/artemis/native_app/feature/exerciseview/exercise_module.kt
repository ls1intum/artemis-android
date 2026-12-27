package de.tum.informatics.www1.artemis.native_app.feature.exerciseview

import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.participate.textexercise.TextExerciseParticipationViewModel
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.problemstatement.ProblemStatementViewModel
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.service.ProblemStatementService
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.service.TextEditorService
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.service.TextSubmissionService
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.service.impl.ProblemStatementServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.service.impl.TextEditorServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.service.impl.TextSubmissionServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.viewresult.NativeResultReviewViewModel
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.viewresult.ResultReviewService
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import org.koin.android.ext.koin.androidContext
import java.io.File
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.participate.textexercise.FileTextExerciseDraftStore
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.participate.textexercise.TextExerciseDraftStore

val exerciseModule = module {
    viewModel { parametersHolder ->
        ExerciseViewModel(
            parametersHolder.get(),
            get(),
            get(),
            get(),
            get(),
            get(),
        )
    }

    viewModel { params ->
        TextExerciseParticipationViewModel(params[0], params[1], get(), get(), get(), get())
    }

    single<ProblemStatementService> { ProblemStatementServiceImpl(get(), get()) }
    viewModel { ProblemStatementViewModel(get(), get()) }

    single { ResultReviewService(get()) }
    viewModel { NativeResultReviewViewModel(get()) }

    single<TextExerciseDraftStore> { FileTextExerciseDraftStore(File(androidContext().filesDir, "text-exercise-drafts")) }
    single<TextSubmissionService> { TextSubmissionServiceImpl(get(), get()) }
    single<TextEditorService> { TextEditorServiceImpl(get(), get()) }
}
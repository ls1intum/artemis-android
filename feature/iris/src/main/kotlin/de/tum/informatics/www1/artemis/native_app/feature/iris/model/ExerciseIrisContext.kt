package de.tum.informatics.www1.artemis.native_app.feature.iris.model

import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.ProgrammingExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise

/** Null if Iris cannot help with this type of exercise. */
internal val Exercise.irisContext: IrisContext?
    get() {
        val mode = when (this) {
            is TextExercise -> IrisChatMode.TextExercise
            is ProgrammingExercise -> IrisChatMode.ProgrammingExercise
            else -> return null
        }
        return id?.let { IrisContext(mode, it, title) }
    }

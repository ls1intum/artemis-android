package de.tum.informatics.www1.artemis.native_app.feature.iris.model

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.ui.graphics.vector.ImageVector

internal val IrisChatMode.icon: ImageVector
    get() = when (this) {
        IrisChatMode.Course -> Icons.Default.School
        IrisChatMode.Lecture -> Icons.AutoMirrored.Filled.MenuBook
        IrisChatMode.TextExercise -> Icons.Default.TextFields
        IrisChatMode.ProgrammingExercise -> Icons.Default.Code
        IrisChatMode.TutorSuggestion,
        IrisChatMode.Unknown -> Icons.AutoMirrored.Filled.Chat
    }

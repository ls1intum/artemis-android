package de.tum.informatics.www1.artemis.native_app.core.common

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow


enum class Feature(val rawValue: String) {
    CourseNotifications("CourseSpecificNotifications"),
    GlobalSearch("GlobalSearch");
}

enum class ActiveModuleFeature(val rawValue: String) {
    Passkey("passkey"),
    Iris("iris"),
}

private const val TAG = "FeatureAvailability"

object FeatureAvailability {

    private val availableFeatures = MutableStateFlow<List<String>>(emptyList())

    /**
     * The feature toggles of the server, for UI that has to update when they arrive after it was first shown.
     */
    val availableFeaturesFlow: StateFlow<List<String>> = availableFeatures
    private var activeModuleFeatures: List<String> = emptyList()

    fun setAvailableFeatures(features: List<String>) {
        Log.d(TAG, "Setting available features: $features")
        availableFeatures.value = features
    }

    fun setActiveModuleFeatures(features: List<String>) {
        Log.d(TAG, "Setting active module features: $features")
        activeModuleFeatures = features
    }

    fun isEnabled(feature: Feature): Boolean {
        return availableFeatures.value.contains(feature.rawValue)
    }

    fun isEnabled(activeModuleFeature: ActiveModuleFeature): Boolean {
        return activeModuleFeatures.contains(activeModuleFeature.rawValue)
    }
}

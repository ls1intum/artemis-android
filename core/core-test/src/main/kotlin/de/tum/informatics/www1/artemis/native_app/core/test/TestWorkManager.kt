package de.tum.informatics.www1.artemis.native_app.core.test

import android.content.Context
import androidx.work.Configuration
import androidx.work.WorkManager

/**
 * Initializes WorkManager like the app does on start. Robolectric does not run the WorkManager initializer, and the
 * session cleanups cancel their work through WorkManager whenever a session begins or ends.
 */
fun initializeTestWorkManager(context: Context) {
    if (!WorkManager.isInitialized()) {
        WorkManager.initialize(context, Configuration.Builder().build())
    }
}

package de.tum.informatics.www1.artemis.native_app.feature.settings.ui.ai_experience

import de.tum.informatics.www1.artemis.native_app.core.common.flatMapLatest
import de.tum.informatics.www1.artemis.native_app.core.data.retryOnInternet
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerProfileInfoService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/**
 * Whether the server at [serverUrl] offers AI features. False until that server has answered, so the answer of a
 * previously used server is never shown for the current one.
 */
internal fun aiExperienceAvailability(
    serverUrl: Flow<String>,
    requestReload: Flow<Unit>,
    networkStatusProvider: NetworkStatusProvider,
    serverProfileInfoService: ServerProfileInfoService
): Flow<Boolean> = flatMapLatest(
    serverUrl.distinctUntilChanged(),
    requestReload.onStart { emit(Unit) }
) { currentServerUrl, _ ->
    retryOnInternet(networkStatusProvider.currentNetworkStatus) {
        serverProfileInfoService.getServerProfileInfo(currentServerUrl)
    }.map { profileInfo -> profileInfo.bind { it.isIrisEnabled }.orElse(false) }
}

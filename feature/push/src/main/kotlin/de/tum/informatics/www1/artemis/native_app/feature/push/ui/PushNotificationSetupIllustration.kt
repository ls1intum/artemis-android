package de.tum.informatics.www1.artemis.native_app.feature.push.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import de.tum.informatics.www1.artemis.native_app.feature.push.R

const val TEST_TAG_PUSH_SETUP_ILLUSTRATION = "TEST_TAG_PUSH_SETUP_ILLUSTRATION"

@Composable
fun PushNotificationSetupIllustration(modifier: Modifier = Modifier) {
    val illustration = painterResource(R.drawable.push_notification_setup_illustration)
    Image(
        // 80 % of the width like on iOS, with the height of the illustration's aspect ratio.
        modifier = modifier
            .fillMaxWidth(0.8f)
            .aspectRatio(illustration.intrinsicSize.width / illustration.intrinsicSize.height)
            .testTag(TEST_TAG_PUSH_SETUP_ILLUSTRATION),
        painter = illustration,
        contentDescription = null
    )
}

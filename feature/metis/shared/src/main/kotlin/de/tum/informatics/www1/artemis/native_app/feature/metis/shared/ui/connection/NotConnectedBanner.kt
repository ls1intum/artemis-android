package de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.connection

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.R

/**
 * Tells the user that the app is not connected to the server.
 * Pass the value of [notConnectedBannerVisible] as [visible].
 */
@Composable
fun NotConnectedBanner(
    modifier: Modifier,
    visible: Boolean
) {
    AnimatedVisibility(
        modifier = modifier,
        visible = visible
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(imageVector = Icons.Default.WifiOff, contentDescription = null)

                Text(
                    text = stringResource(id = R.string.metis_not_connected_banner),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

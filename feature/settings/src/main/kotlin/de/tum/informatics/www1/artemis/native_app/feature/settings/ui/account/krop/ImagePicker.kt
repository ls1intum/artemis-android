package de.tum.informatics.www1.artemis.native_app.feature.settings.ui.account.krop

import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.attafitamim.krop.core.images.ImageSrc
import com.attafitamim.krop.core.images.toImageSrc
import kotlinx.coroutines.launch
import java.io.IOException


// Copied from the krop repo sample directory: https://github.com/tamimattafi/krop/blob/c9359c55db140bcd03cd72ef05c357f7688cc5c0/sample/composeApp/src/commonMain/kotlin/com/attafitamim/krop/sample/picker/ImagePicker.kt
// and https://github.com/tamimattafi/krop/blob/main/sample/composeApp/src/androidMain/kotlin/com/attafitamim/krop/sample/picker/ImagePicker.android.kt


private const val TAG = "ImagePicker"

interface ImagePicker {
    /** Pick an image with [mimetype] */
    fun pick(mimetype: String = "image/*")
}

/** Creates and remembers a instance of [ImagePicker] that launches
 * [ActivityResultContracts.GetContent] and calls [onImage] when the result is available,
 * or [onUnreadableImage] if the picked file cannot be read as an image
 * */
@Composable
fun rememberImagePicker(
    onImage: (uri: ImageSrc) -> Unit,
    onUnreadableImage: () -> Unit
): ImagePicker {
    val context = LocalContext.current
    val contract = remember { ActivityResultContracts.GetContent() }
    val coroutineScope = rememberCoroutineScope()

    val launcher = rememberLauncherForActivityResult(
        contract = contract,
        onResult = { uri ->
            coroutineScope.launch {
                if (uri == null) return@launch

                val imageSrc = try {
                    uri.toImageSrc(context)
                } catch (e: IOException) {
                    Log.w(TAG, "The picked image could not be opened", e)
                    null
                } catch (e: SecurityException) {
                    Log.w(TAG, "The app has no access to the picked image", e)
                    null
                }

                if (imageSrc != null) onImage(imageSrc) else onUnreadableImage()
            }
        }
    )

    return remember {
        object : ImagePicker {
            override fun pick(mimetype: String) = launcher.launch(mimetype)
        }
    }
}
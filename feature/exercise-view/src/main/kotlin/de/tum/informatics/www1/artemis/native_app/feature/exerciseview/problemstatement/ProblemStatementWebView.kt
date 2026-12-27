package de.tum.informatics.www1.artemis.native_app.feature.exerciseview.problemstatement

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.ViewGroup.LayoutParams
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.viewinterop.AndroidView
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.authTokenOrEmptyString
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalLinkOpener
import de.tum.informatics.www1.artemis.native_app.core.ui.collectArtemisContextAsState

/**
 * The background of the app stays visible. The web view is as high as the whole text, so the feedback of a task has to
 * open below the task instead of in the middle of the web view, which can be far off the screen. For the same reason, a
 * long message in it is shown completely: it cannot be scrolled, since the screen around the web view takes the gesture.
 */
private const val APP_STYLE = """
<style>
    body.artemis-ssr-body { background: transparent; }
    .artemis-modal { position: absolute; max-height: none; transform: translateX(-50%); }
    .artemis-feedback-item__message { max-height: none; }
</style>
<script>
    document.addEventListener('click', (event) => {
        const task = event.target.closest('.artemis-task');
        const modal = document.querySelector('.artemis-modal');
        if (task && modal) {
            modal.style.top = (task.getBoundingClientRect().bottom + window.scrollY) + 'px';
        }
    });
</script>
"""

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun ProblemStatementWebView(
    modifier: Modifier,
    html: String
) {
    val artemisContext by LocalArtemisContextProvider.current.collectArtemisContextAsState()
    val linkOpener by rememberUpdatedState(LocalLinkOpener.current)

    AndroidView(
        // A web view draws outside of its bounds if it is not clipped, and so over the content around it.
        modifier = modifier.clipToBounds(),
        factory = { context ->
            WebView(context).apply {
                // Lets the web view follow the height of its content, however short or long it is.
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
                settings.javaScriptEnabled = true
                setBackgroundColor(Color.TRANSPARENT)
                webViewClient = LinkClient { url -> linkOpener.openLink(url) }
            }
        },
        update = { webView ->
            if (webView.tag != html) {
                webView.tag = html
                // The images of the statement need the login. The cookie is only sent to the own server.
                CookieManager.getInstance().setCookie(
                    artemisContext.serverUrl,
                    "jwt=${artemisContext.authTokenOrEmptyString}"
                )
                webView.loadDataWithBaseURL(artemisContext.serverUrl, html + APP_STYLE, "text/html", "utf-8", null)
            }
        },
        onRelease = WebView::destroy
    )
}

/** Keeps the statement in the web view and opens the links the user clicks in the app. */
private class LinkClient(private val onOpenLink: (String) -> Unit) : WebViewClient() {

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        if (!request.isForMainFrame) return false
        if (request.hasGesture()) onOpenLink(request.url.toString())
        return true
    }
}

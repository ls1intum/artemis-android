package de.tum.informatics.www1.artemis.native_app.feature.iris.chat

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.res.stringResource
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.MarkdownText
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.ProvideMarkwon
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.link_resolving.LocalMarkdownLinkResolver
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.link_resolving.MarkdownLinkResolver
import de.tum.informatics.www1.artemis.native_app.feature.iris.R
import de.tum.informatics.www1.artemis.native_app.feature.iris.citation.IrisCitation
import de.tum.informatics.www1.artemis.native_app.feature.iris.citation.IrisCitedText
import de.tum.informatics.www1.artemis.native_app.feature.iris.citation.displayTitle
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContent
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisMessage
import io.noties.markwon.LinkResolver

private const val CITATION_LINK = "iris-source://"

/**
 * Shows links to the sources of an answer in the app. Every other link opens as everywhere else.
 */
@Composable
internal fun ProvideIrisMarkwon(
    messages: List<IrisMessage>,
    onOpenCitations: (List<IrisCitation>) -> Unit,
    content: @Composable () -> Unit
) {
    val currentMessages by rememberUpdatedState(messages)
    val currentOnOpenCitations by rememberUpdatedState(onOpenCitations)
    val defaultResolver = LocalMarkdownLinkResolver.current
    val resolver = remember(defaultResolver) {
        object : MarkdownLinkResolver {
            @Composable
            override fun rememberMarkdownLinkResolver(): LinkResolver {
                val default = defaultResolver.rememberMarkdownLinkResolver()
                return remember(default) {
                    LinkResolver { view, link ->
                        if (link.startsWith(CITATION_LINK)) {
                            currentMessages.findCitations(link)?.let { currentOnOpenCitations(it) }
                        } else {
                            default.resolve(view, link)
                        }
                    }
                }
            }
        }
    }
    CompositionLocalProvider(LocalMarkdownLinkResolver provides resolver) {
        ProvideMarkwon(content = content)
    }
}

/**
 * @param index the position of [content] in the message.
 */
@Composable
internal fun IrisAnswerText(message: IrisMessage, index: Int, content: IrisContent.Text) {
    val text = remember(content.markdown) { IrisCitedText.parse(content.markdown) }
    val titles = text.groups.map { group ->
        val title = group.first().displayTitle()
        if (group.size == 1) title else stringResource(R.string.iris_citation_more, title, group.size - 1)
    }
    MarkdownText(
        markdown = remember(text, titles, message.id) {
            text.toMarkdown { group, _ -> titles[group] to "$CITATION_LINK${message.id}/$index/$group" }
        },
        style = MaterialTheme.typography.bodyLarge
    )
}

internal fun List<IrisMessage>.findCitations(link: String): List<IrisCitation>? {
    val (messageId, index, group) = link.removePrefix(CITATION_LINK).split('/').takeIf { it.size == 3 } ?: return null
    val content = firstOrNull { it.id.toString() == messageId }?.content?.getOrNull(index.toIntOrNull() ?: return null)
    return (content as? IrisContent.Text)?.let { IrisCitedText.parse(it.markdown) }?.groups?.getOrNull(group.toIntOrNull() ?: return null)
}

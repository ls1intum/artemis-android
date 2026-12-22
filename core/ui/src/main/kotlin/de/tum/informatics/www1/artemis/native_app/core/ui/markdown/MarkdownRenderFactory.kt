package de.tum.informatics.www1.artemis.native_app.core.ui.markdown

import android.content.Context
import android.text.util.Linkify
import coil.ImageLoader
import coil.request.Disposable
import coil.request.ImageRequest
import coil.size.Scale
import de.tum.informatics.www1.artemis.native_app.core.common.R
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.LinkResolver
import io.noties.markwon.Markwon
import io.noties.markwon.MarkwonConfiguration
import io.noties.markwon.MarkwonVisitor
import io.noties.markwon.core.MarkwonTheme
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.html.HtmlPlugin
import io.noties.markwon.image.AsyncDrawable
import io.noties.markwon.image.coil.CoilImagesPlugin
import io.noties.markwon.linkify.LinkifyPlugin
import org.commonmark.node.AbstractVisitor
import org.commonmark.node.CustomNode
import org.commonmark.node.Image
import org.commonmark.node.Link
import org.commonmark.node.Node
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.Text

private const val DEFAULT_IMAGE_HEIGHT = 800
private const val LINK_TYPE_HINT_ICON_HEIGHT = 52

object MarkdownRenderFactory {

    fun create(
        context: Context,
        imageLoader: ImageLoader?,
        linkResolver: LinkResolver?,
        useOriginalImageSize: Boolean = false,
    ): Markwon {
        val imagePlugin: CoilImagesPlugin? = createImagePlugin(imageLoader, context, useOriginalImageSize)
        val textThemingPlugin = createTextThemingPlugin(context)
        val softLineBreakPlugin = createSoftLineBreakPlugin()
        val linkResolverPlugin: AbstractMarkwonPlugin? = createLinkResolverPlugin(linkResolver)
        val noLinkifyInImagesAndLinksPlugin = createNoLinkifyInImagesAndLinksPlugin()

        return Markwon.builder(context)
            .usePlugin(HtmlPlugin.create())
            .usePlugin(StrikethroughPlugin.create())
            .usePlugin(TablePlugin.create(context))
            // Like the web client and iOS, only web and e-mail addresses become links, never phone numbers.
            .usePlugin(LinkifyPlugin.create(Linkify.EMAIL_ADDRESSES or Linkify.WEB_URLS))
            .usePlugin(noLinkifyInImagesAndLinksPlugin)
            .usePlugin(textThemingPlugin)
            .usePlugin(softLineBreakPlugin)
            .apply {
                if (imagePlugin != null) {
                    usePlugin(imagePlugin)
                }
                if (linkResolverPlugin != null) {
                    usePlugin(linkResolverPlugin)
                }
            }
            .build()
    }


    private fun createImagePlugin(
        imageLoader: ImageLoader?,
        context: Context,
        useOriginalImageSize: Boolean,
    ): CoilImagesPlugin? {
        if (imageLoader == null) return null
        
        val displayWidth = context.resources.displayMetrics.widthPixels
        val coilStore = object : CoilImagesPlugin.CoilStore {
            override fun load(drawable: AsyncDrawable): ImageRequest {
                var height = DEFAULT_IMAGE_HEIGHT
                if (drawable.destination.contains(TYPE_ICON_RESOURCE_PATH)) {
                    height = LINK_TYPE_HINT_ICON_HEIGHT
                }

                val builder = ImageRequest.Builder(context)
                    .defaults(imageLoader.defaults)
                    .data(drawable.destination)
                    .crossfade(true)

                if (!useOriginalImageSize) {
                    builder.apply {
                        size(displayWidth, height) // We set a fixed height and set the width of the image to the screen width.
                        scale(Scale.FIT)
                    }
                }
                    
                return builder.build()
            }

            override fun cancel(disposable: Disposable) {
                disposable.dispose()
            }
        }

        return CoilImagesPlugin.create(coilStore, imageLoader)
    }

    private fun createSoftLineBreakPlugin() = object : AbstractMarkwonPlugin() {
        override fun configureVisitor(builder: MarkwonVisitor.Builder) {
            builder.on(SoftLineBreak::class.java) { visitor, _ ->
                visitor.forceNewLine()
            }
        }
    }

    /**
     * LinkifyPlugin links every text node, including the alt text of an image (which lies under the image span,
     * so tapping the image opened the link) and the label of a Markdown link. Text inside images and links is
     * replaced by [UnlinkifiedText] before rendering, which is appended without running Linkify.
     */
    private fun createNoLinkifyInImagesAndLinksPlugin() = object : AbstractMarkwonPlugin() {
        override fun beforeRender(node: Node) {
            val textsToReplace = mutableListOf<Text>()
            node.accept(object : AbstractVisitor() {
                private var imageOrLinkDepth = 0

                override fun visit(image: Image) {
                    imageOrLinkDepth++
                    visitChildren(image)
                    imageOrLinkDepth--
                }

                override fun visit(link: Link) {
                    imageOrLinkDepth++
                    visitChildren(link)
                    imageOrLinkDepth--
                }

                override fun visit(text: Text) {
                    if (imageOrLinkDepth > 0) {
                        textsToReplace.add(text)
                    }
                }
            })

            for (text in textsToReplace) {
                text.insertBefore(UnlinkifiedText(text.literal))
                text.unlink()
            }
        }

        override fun configureVisitor(builder: MarkwonVisitor.Builder) {
            builder.on(UnlinkifiedText::class.java) { visitor, unlinkifiedText ->
                visitor.builder().append(unlinkifiedText.literal)
            }
        }
    }

    private fun createTextThemingPlugin(context: Context) =
        object : AbstractMarkwonPlugin() {
            override fun configureTheme(builder: MarkwonTheme.Builder) {
                builder
                    .linkColor(context.getColor(R.color.link_color))
                    .isLinkUnderlined(false)
                    .codeTextColor(context.getColor(R.color.code_text_color))
                    .codeBlockTextColor(context.getColor(R.color.code_block_text_color))
                    .codeBackgroundColor(context.getColor(R.color.code_background_color))
                    .codeBlockBackgroundColor(context.getColor(R.color.code_block_background_color))
            }
        }


    private fun createLinkResolverPlugin(linkResolver: LinkResolver?): AbstractMarkwonPlugin? {
        if (linkResolver == null) return null

        return object : AbstractMarkwonPlugin() {
            override fun configureConfiguration(builder: MarkwonConfiguration.Builder) {
                builder.linkResolver(linkResolver)
            }
        }
    }
}

/**
 * Text that is rendered like a commonmark [Text] node, but without the text added listeners (and thus Linkify).
 */
private class UnlinkifiedText(val literal: String) : CustomNode()

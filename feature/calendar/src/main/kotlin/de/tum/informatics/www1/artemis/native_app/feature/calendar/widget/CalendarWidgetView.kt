package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.components.Scaffold
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import de.tum.informatics.www1.artemis.native_app.feature.calendar.R
import de.tum.informatics.www1.artemis.native_app.feature.calendar.model.CalendarEvent
import de.tum.informatics.www1.artemis.native_app.feature.calendar.model.UpcomingEvents
import kotlin.math.ceil
import kotlin.time.Instant

/**
 * From this width on there is room for a second column.
 */
private val MEDIUM_WIDTH = 230.dp

private const val MAX_DEADLINES = 3

private val PADDING = 12.dp

private const val HEADING_FONT_SIZE = 16
private const val BODY_FONT_SIZE = 14
private const val SECONDARY_FONT_SIZE = 12

// Rough values of the system font relative to its size, to estimate how much of the widget is empty.
private const val CHARACTER_WIDTH = 0.5f
private const val LINE_HEIGHT = 1.35f

/**
 * Events below one heading.
 */
private data class EventGroup(
    val type: CalendarEvent.Type,
    val events: List<CalendarEvent>
)

@Composable
internal fun CalendarWidgetView(widgetId: Int, uiState: CalendarWidgetUiState) {
    val context = LocalContext.current

    when (uiState) {
        CalendarWidgetUiState.SignedOut -> MessageView(
            text = R.string.calendar_widget_signed_out,
            hint = R.string.calendar_widget_signed_out_hint,
            onClick = actionStartActivity(CalendarWidgetIntents.openApp(context))
        )

        CalendarWidgetUiState.ChooseCourse -> MessageView(
            text = R.string.calendar_widget_not_configured,
            hint = R.string.calendar_widget_not_configured_hint,
            onClick = actionStartActivity(CalendarWidgetIntents.chooseCourse(context, widgetId))
        )

        is CalendarWidgetUiState.Loading -> MessageView(
            title = uiState.courseTitle,
            text = R.string.calendar_widget_loading,
            onClick = actionStartActivity(CalendarWidgetIntents.openApp(context))
        )

        is CalendarWidgetUiState.Failed -> MessageView(
            title = uiState.courseTitle,
            text = R.string.calendar_widget_failed,
            hint = R.string.calendar_widget_failed_hint,
            onClick = actionRunCallback<RetryCalendarWidgetAction>()
        )

        is CalendarWidgetUiState.Content -> {
            val onClick = actionStartActivity(
                CalendarWidgetIntents.openCourse(context, uiState.courseId, uiState.token)
            )
            if (uiState.events.first == null) {
                MessageView(
                    title = uiState.courseTitle,
                    text = R.string.calendar_widget_no_events,
                    staleSince = uiState.staleSince,
                    onClick = onClick
                )
            } else {
                EventsView(uiState, onClick)
            }
        }
    }
}

@Composable
private fun WidgetFrame(title: String?, onClick: Action, content: @Composable () -> Unit) {
    Scaffold(
        modifier = GlanceModifier.clickable(onClick),
        horizontalPadding = PADDING
    ) {
        Column(modifier = GlanceModifier.fillMaxSize().padding(vertical = PADDING)) {
            title?.let {
                Text(text = it, style = secondaryStyle(), maxLines = 1)
            }
            content()
        }
    }
}

/**
 * Scrolls, so that nothing is cut off with a large font. A list does not pass taps on its empty area on to the widget,
 * so [content] is stretched to about the height of the widget.
 * @param texts the texts of [content] with their font sizes, to estimate its height.
 */
@Composable
private fun ScrollingContent(
    texts: List<Pair<String, Int>>,
    width: Dp,
    onClick: Action,
    modifier: GlanceModifier = GlanceModifier,
    content: @Composable () -> Unit
) {
    val fontScale = LocalContext.current.resources.configuration.fontScale
    val height = texts.map { (text, fontSize) ->
        val lineWidth = text.length * fontSize * fontScale * CHARACTER_WIDTH
        ceil(lineWidth / width.value) * fontSize * fontScale * LINE_HEIGHT
    }.sum()
    val titleHeight = SECONDARY_FONT_SIZE * fontScale * LINE_HEIGHT
    val emptyHeight = LocalSize.current.height - PADDING * 2 - (titleHeight + height).dp - 24.dp

    LazyColumn(modifier = modifier.fillMaxHeight()) {
        item {
            Column(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .clickable(onClick)
                    .padding(top = 4.dp, bottom = maxOf(emptyHeight, 0.dp))
            ) {
                content()
            }
        }
    }
}

@Composable
private fun MessageView(
    @StringRes text: Int,
    onClick: Action,
    title: String? = null,
    @StringRes hint: Int? = null,
    staleSince: Instant? = null
) {
    val context = LocalContext.current

    val message = context.getString(text)
    val hintText = hint?.let { context.getString(it) }

    WidgetFrame(title, onClick) {
        ScrollingContent(
            texts = listOfNotNull(message to HEADING_FONT_SIZE, hintText?.let { it to SECONDARY_FONT_SIZE }),
            width = LocalSize.current.width - PADDING * 2,
            onClick = onClick,
            modifier = GlanceModifier.fillMaxWidth()
        ) {
            Text(text = message, style = headingStyle())
            hintText?.let { Text(text = it, style = secondaryStyle()) }
            staleSince?.let { StaleHint(it) }
        }
    }
}

@Composable
private fun EventsView(content: CalendarWidgetUiState.Content, onClick: Action) {
    val isMedium = LocalSize.current.width >= MEDIUM_WIDTH
    val groups = if (isMedium) allGroups(content.events) else listOfNotNull(firstGroup(content.events))
    val contentWidth = LocalSize.current.width - PADDING * 2
    val columnWidth = if (groups.size > 1) (contentWidth - PADDING) / 2 else contentWidth

    WidgetFrame(content.courseTitle, onClick) {
        Row(modifier = GlanceModifier.fillMaxSize()) {
            EventColumn(groups.take(1), columnWidth, content.staleSince, onClick, GlanceModifier.defaultWeight())
            if (groups.size > 1) {
                Spacer(modifier = GlanceModifier.width(PADDING))
                EventColumn(groups.drop(1), columnWidth, staleSince = null, onClick, GlanceModifier.defaultWeight())
            }
        }
    }
}

private fun allGroups(events: UpcomingEvents): List<EventGroup> = listOfNotNull(
    events.deadlines.takeIf { it.isNotEmpty() }?.let { EventGroup(CalendarEvent.Type.DEADLINE, it) },
    events.lecture?.let { EventGroup(CalendarEvent.Type.LECTURE, listOf(it)) },
    events.tutorial?.let { EventGroup(CalendarEvent.Type.TUTORIAL, listOf(it)) }
)

private fun firstGroup(events: UpcomingEvents): EventGroup? =
    allGroups(events).firstOrNull { it.type == events.first?.type }

@Composable
private fun EventColumn(
    groups: List<EventGroup>,
    width: Dp,
    staleSince: Instant?,
    onClick: Action,
    modifier: GlanceModifier
) {
    val context = LocalContext.current
    val texts = groups.flatMap { group ->
        listOf(
            context.getString(group.type.heading) to HEADING_FONT_SIZE,
            CalendarWidgetDates.short(context, group.events.first().start) to SECONDARY_FONT_SIZE
        ) + group.events.take(MAX_DEADLINES).map { it.title to BODY_FONT_SIZE }
    }

    ScrollingContent(texts, width, onClick, modifier) {
        groups.forEach { group ->
            Column(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 8.dp)) { EventGroupView(group) }
        }
        staleSince?.let { StaleHint(it) }
    }
}

@Composable
private fun EventGroupView(group: EventGroup) {
    val context = LocalContext.current
    val shown = group.events.take(MAX_DEADLINES)
    val hiddenCount = group.events.size - shown.size

    Text(text = context.getString(group.type.heading), style = headingStyle())
    DateText(group.events.first().start)
    shown.forEach { event ->
        Row(
            modifier = GlanceModifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ColorBar(group.type.color)
            Text(text = event.title, style = bodyStyle())
        }
    }
    if (hiddenCount > 0) {
        Text(
            text = context.resources.getQuantityString(R.plurals.calendar_widget_more, hiddenCount, hiddenCount),
            style = secondaryStyle()
        )
    }
}

@Composable
private fun ColorBar(color: ColorProvider) {
    // As high as a line of the title next to it.
    val height = (BODY_FONT_SIZE * LINE_HEIGHT * LocalContext.current.resources.configuration.fontScale).dp
    Box(modifier = GlanceModifier.padding(end = 6.dp)) {
        Spacer(modifier = GlanceModifier.width(4.dp).height(height).cornerRadius(2.dp).background(color))
    }
}

@Composable
private fun DateText(instant: Instant) {
    val context = LocalContext.current
    val spoken = CalendarWidgetDates.spoken(context, instant)
    Text(
        text = CalendarWidgetDates.short(context, instant),
        style = secondaryStyle(),
        modifier = GlanceModifier.semantics { contentDescription = spoken }
    )
}

@Composable
private fun StaleHint(since: Instant) {
    val context = LocalContext.current
    Text(
        text = context.getString(R.string.calendar_widget_stale, CalendarWidgetDates.short(context, since)),
        style = secondaryStyle()
    )
}

private val CalendarEvent.Type.heading: Int
    @StringRes get() = when (this) {
        CalendarEvent.Type.DEADLINE -> R.string.calendar_widget_due_soon
        CalendarEvent.Type.LECTURE -> R.string.calendar_widget_next_lecture
        CalendarEvent.Type.TUTORIAL -> R.string.calendar_widget_next_tutorial
    }

private val CalendarEvent.Type.color: ColorProvider
    get() = when (this) {
        CalendarEvent.Type.DEADLINE -> ColorProvider(day = Color(0xFF5856D6), night = Color(0xFF7D7BFF))
        CalendarEvent.Type.LECTURE -> ColorProvider(day = Color(0xFF00838F), night = Color(0xFF40C8E0))
        CalendarEvent.Type.TUTORIAL -> ColorProvider(day = Color(0xFF007AFF), night = Color(0xFF0A84FF))
    }

@Composable
private fun headingStyle() = TextStyle(
    color = GlanceTheme.colors.onSurface,
    fontSize = HEADING_FONT_SIZE.sp,
    fontWeight = FontWeight.Bold
)

@Composable
private fun bodyStyle() = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = BODY_FONT_SIZE.sp)

@Composable
private fun secondaryStyle() = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = SECONDARY_FONT_SIZE.sp)

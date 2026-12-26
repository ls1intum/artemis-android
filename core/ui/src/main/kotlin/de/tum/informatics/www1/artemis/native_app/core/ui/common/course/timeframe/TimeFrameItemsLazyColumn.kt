package de.tum.informatics.www1.artemis.native_app.core.ui.common.course.timeframe

import android.os.Parcelable
import androidx.annotation.PluralsRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import de.tum.informatics.www1.artemis.native_app.core.ui.Spacings
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.timeframe.TimeFrameUtils.toRangeString
import kotlinx.parcelize.Parcelize

const val MAX_NUMBER_OF_ITEMS_WITHOUT_SUB_LABEL = 5

/**
 * Which sections of a [TimeFrameItemsLazyColumn] are expanded.
 *
 * @param expandedByUser only the sections the user has expanded or collapsed, all others follow the default
 */
@Stable
class TimeFrameSectionsState internal constructor(internal val expandedByUser: SnapshotStateMap<String, Boolean>)

@Composable
fun rememberTimeFrameSectionsState(): TimeFrameSectionsState {
    val expandedByUser = rememberSaveable(saver = TimeFrameItemsSectionExpandedSaver) {
        SnapshotStateMap()
    }
    return remember(expandedByUser) { TimeFrameSectionsState(expandedByUser) }
}

/**
 * @param sectionsState has to be remembered where it outlives the list, which is not shown while it is empty or loaded again
 * @param itemCountRes the number of items in a section, such as "1 Lecture" or "2 Lectures"
 */
@Composable
fun <T> TimeFrameItemsLazyColumn(
    modifier: Modifier,
    timeFrameGroup: List<TimeFrame<T>>,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(8.dp),
    query: String,
    sectionsState: TimeFrameSectionsState,
    @PluralsRes itemCountRes: Int,
    getItemId: T.() -> Long,
    itemContent: @Composable (Modifier, T) -> Unit
) {
    val listState = rememberLazyListState()
    // Saved like the list state, because the effect below runs again whenever the user returns to the list.
    var hasScrolledToCurrentSection by rememberSaveable { mutableStateOf(false) }

    val defaultExpandedTimeFrames = remember(timeFrameGroup) {
        TimeFrameUtils.defaultExpandedTimeFrames(timeFrameGroup)
    }

    // A search shows all matches. What the user collapses meanwhile does not count for the list without a search.
    val isSearching = query.isNotBlank()
    val expandedInSearch = remember(query) { mutableStateMapOf<String, Boolean>() }

    // The effect below and the list both use these rows, so that the index of a section matches its position in the list.
    fun listRows(): List<ListRow<T>> = timeFrameGroup.flatMap { group ->
        val isExpanded = if (isSearching) {
            expandedInSearch[group.key] ?: true
        } else {
            sectionsState.expandedByUser[group.key] ?: defaultExpandedTimeFrames.contains(group.javaClass)
        }
        sectionRows(group, isExpanded)
    }

    LaunchedEffect(defaultExpandedTimeFrames) {
        if (hasScrolledToCurrentSection) return@LaunchedEffect
        hasScrolledToCurrentSection = true

        // Scroll to current / dueSoon section if future is expanded (because future is on the top of the list, but focus should be on current/dueSoon
        if (defaultExpandedTimeFrames.contains(TimeFrame.Future::class.java)) {
            val rows = listRows()
            val currentSection = rows.indexOfFirst { it is ListRow.SectionHeader && it.group is TimeFrame.Current }
            if (currentSection != -1) {
                listState.animateScrollToItem(currentSection)
            } else {
                val dueSoonSection = rows.indexOfFirst { it is ListRow.SectionHeader && it.group is TimeFrame.DueSoon }
                if (dueSoonSection != -1) {
                    listState.animateScrollToItem(dueSoonSection)
                }
            }
        }
    }


    LazyColumn(
        modifier = modifier,
        verticalArrangement = verticalArrangement,
        contentPadding = Spacings.calculateContentPaddingValues(),
        state = listState,
    ) {
        listRows().forEach { row ->
            when (row) {
                is ListRow.SectionHeader -> item {
                    TimeFrameItemsSectionHeader(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem()
                            .clickable {
                                val expandedState = if (isSearching) expandedInSearch else sectionsState.expandedByUser
                                expandedState[row.group.key] = !row.isExpanded
                            }
                            .padding(horizontal = Spacings.ScreenHorizontalSpacing),
                        group = row.group,
                        itemCountRes = itemCountRes,
                        expanded = row.isExpanded,
                    )
                }

                is ListRow.WeekHeader -> item {
                    // Sub-header: e.g. "21 Oct 2024 - 27 Oct 2024"
                    Text(
                        modifier = Modifier
                            .animateItem()
                            .padding(horizontal = Spacings.ScreenHorizontalSpacing)
                            .padding(Spacings.TimeFrameItems.small),
                        text = row.week.toRangeString(),
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.Gray
                    )
                }

                is ListRow.Item -> item(key = row.item.getItemId()) {
                    itemContent(Modifier.animateItem(), row.item)
                }
            }
        }
    }
}

/**
 * One item of the lazy list.
 */
private sealed interface ListRow<out T> {
    data class SectionHeader<T>(
        val group: TimeFrame<T>,
        val isExpanded: Boolean
    ) : ListRow<T>

    data class WeekHeader(val week: WeekIndicator) : ListRow<Nothing>

    data class Item<T>(val item: T) : ListRow<T>
}

private fun <T> sectionRows(group: TimeFrame<T>, isExpanded: Boolean): List<ListRow<T>> = buildList {
    add(ListRow.SectionHeader(group, isExpanded))

    if (!isExpanded) {
        return@buildList
    }

    if (group !is TimeFrame.NoDate && group.items.size > MAX_NUMBER_OF_ITEMS_WITHOUT_SUB_LABEL) {
        TimeFrameUtils.groupByWeek(items = group.items).forEach { weeklyGroup ->
            add(ListRow.WeekHeader(weeklyGroup.indicator))
            weeklyGroup.items.forEach { add(ListRow.Item(it)) }
        }
    } else {
        group.items.forEach { add(ListRow.Item(it)) }
    }
}


/**
 * Display a title with the time frame.
 * Displays an icon button that lets the user expand and collapse the time frame items
 * @param expanded if the item group this is showing is expanded
 */
@Composable
private fun <T> TimeFrameItemsSectionHeader(
    modifier: Modifier = Modifier,
    group: TimeFrame<T>,
    @PluralsRes itemCountRes: Int,
    expanded: Boolean
) {
    val size = group.items.size
    val timeFrameTitle = when (group) {
        is TimeFrame.Past<*> -> stringResource(R.string.course_list_time_frame_past)
        is TimeFrame.Current<*> -> stringResource(R.string.course_list_time_frame_current)
        is TimeFrame.Future -> stringResource(R.string.course_list_time_frame_future)
        is TimeFrame.NoDate -> stringResource(R.string.course_list_time_frame_no_date)
        is TimeFrame.DueSoon -> stringResource(R.string.course_list_time_frame_due_soon)
    }

    val groupTitle = stringResource(
        R.string.course_list_time_frame_title,
        timeFrameTitle,
        pluralStringResource(itemCountRes, size, size)
    )

    Row(
        modifier = modifier
            .padding(vertical = Spacings.TimeFrameItems.small)
            .testTag("${group.key}-header"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            modifier = Modifier
                .weight(1f)
                .padding(start = Spacings.TimeFrameItems.small),
            text = groupTitle,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
        )

        val contentDescription =
            stringResource(
                id = if (expanded) R.string.course_list_expand_button_less_content_info
                else R.string.course_list_expand_button_more_content_info
            )

        Icon(
            imageVector = if (expanded) Icons.Default.ArrowDropDown else Icons.AutoMirrored.Filled.ArrowRight,
            contentDescription = contentDescription,
            modifier = Modifier.size(Spacings.TimeFrameItems.iconSize),
            tint = MaterialTheme.colorScheme.primary
        )
    }
}

private object TimeFrameItemsSectionExpandedSaver :
    Saver<SnapshotStateMap<String, Boolean>, TimeFrameItemsSectionExpandedSaver.ParcelWrapper> {

    @Parcelize
    data class ParcelWrapper(val map: Map<String, Boolean>) : Parcelable

    override fun restore(value: ParcelWrapper): SnapshotStateMap<String, Boolean> {
        return SnapshotStateMap<String, Boolean>().apply {
            putAll(value.map)
        }
    }

    override fun SaverScope.save(value: SnapshotStateMap<String, Boolean>): ParcelWrapper =
        ParcelWrapper(value)
}

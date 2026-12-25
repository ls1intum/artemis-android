package de.tum.informatics.www1.artemis.native_app.feature.search.ui

import androidx.compose.ui.text.style.TextAlign
import android.icu.text.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.ui.date.format
import de.tum.informatics.www1.artemis.native_app.feature.search.R
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchFilter
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultDto
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultTarget
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultType

const val TEST_TAG_SEARCH_FILTER_TOKEN = "TEST_TAG_SEARCH_FILTER_TOKEN"

fun testTagForSearchFilterTile(filter: SearchFilter) = "SearchFilterTile$filter"

fun testTagForSearchResult(result: SearchResultDto) = "SearchResult${result.type}${result.id}"

private val TILE_MIN_WIDTH = 150.dp

/**
 * The filter tiles and the results of the global search, shared by the search tab of a course and the dashboard.
 * Starts the search when it is first shown.
 */
@Composable
fun GlobalSearchSection(
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel,
    onClickResult: (SearchResultTarget) -> Unit
) {
    LaunchedEffect(viewModel) {
        viewModel.start()
    }

    val query by viewModel.query.collectAsState()
    val selectedFilter by viewModel.selectedFilter.collectAsState()
    val results by viewModel.results.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val isSearchTermTooShort by viewModel.isSearchTermTooShort.collectAsState()

    GlobalSearchSection(
        modifier = modifier,
        query = query,
        selectedFilter = selectedFilter,
        results = results,
        isLoading = isLoading,
        isSearchTermTooShort = isSearchTermTooShort,
        onSelectFilter = viewModel::onSelectFilter,
        onRequestReload = viewModel::onRequestReload,
        onClickResult = onClickResult
    )
}

@Composable
fun GlobalSearchSection(
    modifier: Modifier = Modifier,
    query: String,
    selectedFilter: SearchFilter?,
    results: DataState<List<SearchResultDto>>,
    isLoading: Boolean,
    isSearchTermTooShort: Boolean = false,
    onSelectFilter: (SearchFilter?) -> Unit,
    onRequestReload: () -> Unit,
    onClickResult: (SearchResultTarget) -> Unit
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (selectedFilter != null) {
            FilterToken(
                filter = selectedFilter,
                onRemove = { onSelectFilter(null) }
            )
        } else if (query.isEmpty()) {
            FilterTiles(onSelectFilter = onSelectFilter)
        }

        if (isSearchTermTooShort) {
            Text(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                text = stringResource(id = R.string.search_term_too_short, SearchViewModel.MIN_SEARCH_TERM_LENGTH),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
            return@Column
        }

        if (isLoading && results !is DataState.Loading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        SearchResults(
            results = results,
            onRequestReload = onRequestReload,
            onClickResult = onClickResult
        )
    }
}

@Composable
private fun FilterToken(
    filter: SearchFilter,
    onRemove: () -> Unit
) {
    InputChip(
        modifier = Modifier.testTag(TEST_TAG_SEARCH_FILTER_TOKEN),
        selected = true,
        onClick = onRemove,
        label = { Text(text = stringResource(id = filter.titleId)) },
        leadingIcon = {
            Icon(
                modifier = Modifier.padding(start = 4.dp),
                imageVector = filter.icon,
                contentDescription = null
            )
        },
        trailingIcon = {
            Icon(
                modifier = Modifier.padding(end = 4.dp),
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(id = R.string.search_remove_filter)
            )
        },
        colors = InputChipDefaults.inputChipColors(selectedContainerColor = filter.color.copy(alpha = 0.5f))
    )
}

@Composable
private fun FilterTiles(onSelectFilter: (SearchFilter) -> Unit) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val columnCount = (maxWidth / TILE_MIN_WIDTH).toInt().coerceAtLeast(1)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SearchFilter.entries.chunked(columnCount).forEach { rowFilters ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowFilters.forEach { filter ->
                        FilterTile(
                            modifier = Modifier.weight(1f),
                            filter = filter,
                            onClick = { onSelectFilter(filter) }
                        )
                    }
                    repeat(columnCount - rowFilters.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterTile(
    modifier: Modifier,
    filter: SearchFilter,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(74.dp)
            .background(color = filter.color.copy(alpha = 0.5f), shape = RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(12.dp)
            .testTag(testTagForSearchFilterTile(filter))
    ) {
        Text(
            modifier = Modifier.align(Alignment.TopStart),
            text = stringResource(id = filter.titleId),
            style = MaterialTheme.typography.titleLarge
        )
        Icon(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .alpha(0.25f),
            imageVector = filter.icon,
            contentDescription = null
        )
    }
}

@Composable
private fun SearchResults(
    results: DataState<List<SearchResultDto>>,
    onRequestReload: () -> Unit,
    onClickResult: (SearchResultTarget) -> Unit
) {
    when (results) {
        is DataState.Loading -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        }

        is DataState.Failure -> {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(id = R.string.search_failed),
                    style = MaterialTheme.typography.bodyLarge
                )
                TextButton(onClick = onRequestReload) {
                    Text(text = stringResource(id = R.string.search_try_again))
                }
            }
        }

        is DataState.Success -> {
            if (results.data.isEmpty()) {
                NoResults()
            } else {
                results.data.forEachIndexed { index, result ->
                    if (index > 0) {
                        HorizontalDivider()
                    }
                    SearchResultRow(
                        result = result,
                        onClick = { result.target?.let(onClickResult) }
                    )
                }
            }
        }
    }
}

@Composable
private fun NoResults() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = stringResource(id = R.string.search_no_results_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = stringResource(id = R.string.search_no_results_details),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun SearchResultRow(
    result: SearchResultDto,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp)
            .testTag(testTagForSearchResult(result)),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                modifier = Modifier.weight(1f),
                text = result.title.orEmpty(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val badge = result.badge
            if (badge != null) {
                Surface(
                    shape = RoundedCornerShape(percent = 50),
                    color = Color.Gray
                ) {
                    Text(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        text = badge,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                }
            }
        }

        val metadataLine = metadataLine(result)
        if (metadataLine.isNotEmpty()) {
            Text(
                text = metadataLine,
                style = MaterialTheme.typography.bodySmall
            )
        }

        val description = result.description
        if (description != null) {
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * The course name, then the due date and points of an exercise or the start date of a lecture.
 */
@Composable
private fun metadataLine(result: SearchResultDto): String {
    val metadata = result.metadata ?: return ""
    val dateFormat = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
    val parts = mutableListOf<String>()
    metadata.courseName?.let { parts += it }

    when (result.resultType) {
        SearchResultType.Exercise -> {
            metadata.dueDateInstant?.let {
                parts += stringResource(id = R.string.search_result_due_date, it.format(dateFormat))
            }
            metadata.points?.let {
                parts += stringResource(id = R.string.search_result_points, formatPoints(it))
            }
        }

        SearchResultType.Lecture,
        SearchResultType.LectureUnit -> {
            metadata.startDateInstant?.let { parts += it.format(dateFormat) }
        }

        else -> {}
    }

    return parts.joinToString(" • ")
}

private fun formatPoints(points: Double): String =
    if (points % 1.0 == 0.0) points.toLong().toString() else points.toString()

private val SearchFilter.titleId: Int
    get() = when (this) {
        SearchFilter.Exercises -> R.string.search_filter_exercises
        SearchFilter.Lectures -> R.string.search_filter_lectures
        SearchFilter.Faq -> R.string.search_filter_faq
        SearchFilter.Communication -> R.string.search_filter_communication
    }

private val SearchFilter.icon: ImageVector
    get() = when (this) {
        SearchFilter.Exercises -> Icons.AutoMirrored.Filled.ListAlt
        SearchFilter.Lectures -> Icons.Default.School
        SearchFilter.Faq -> Icons.Default.QuestionMark
        SearchFilter.Communication -> Icons.AutoMirrored.Filled.Chat
    }

// The colours of the iOS app's tiles: indigo, teal, pink and orange.
private val SearchFilter.color: Color
    get() = when (this) {
        SearchFilter.Exercises -> Color(0xFF5856D6)
        SearchFilter.Lectures -> Color(0xFF30B0C7)
        SearchFilter.Faq -> Color(0xFFFF2D55)
        SearchFilter.Communication -> Color(0xFFFF9500)
    }

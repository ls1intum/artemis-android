package de.tum.informatics.www1.artemis.native_app.feature.search.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import de.tum.informatics.www1.artemis.native_app.core.ui.Spacings
import de.tum.informatics.www1.artemis.native_app.core.ui.common.BasicSearchTextField
import de.tum.informatics.www1.artemis.native_app.feature.search.R
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultTarget
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchScope

/**
 * The search tab of a course: the search field, the scope switch between this course and all courses, and the
 * results.
 */
@Composable
fun SearchTabBody(
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel,
    onClickResult: (SearchResultTarget) -> Unit
) {
    val query by viewModel.query.collectAsState()
    val scope by viewModel.scope.collectAsState()

    Column(
        modifier = modifier
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacings.ScreenHorizontalSpacing),
        verticalArrangement = Arrangement.spacedBy(Spacings.ScreenHorizontalSpacing)
    ) {
        BasicSearchTextField(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Spacings.ScreenHorizontalSpacing),
            hint = stringResource(id = R.string.search_hint),
            query = query,
            updateQuery = viewModel::onUpdateQuery
        )

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SearchScope.entries.forEachIndexed { index, entry ->
                SegmentedButton(
                    selected = entry == scope,
                    onClick = { viewModel.onUpdateScope(entry) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = SearchScope.entries.size)
                ) {
                    Text(
                        text = stringResource(
                            id = when (entry) {
                                SearchScope.Course -> R.string.search_scope_this_course
                                SearchScope.Global -> R.string.search_scope_all_courses
                            }
                        )
                    )
                }
            }
        }

        GlobalSearchSection(
            modifier = Modifier.fillMaxWidth(),
            viewModel = viewModel,
            onClickResult = onClickResult
        )
    }
}

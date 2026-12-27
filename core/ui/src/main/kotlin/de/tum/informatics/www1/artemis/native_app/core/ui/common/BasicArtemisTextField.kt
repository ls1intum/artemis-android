package de.tum.informatics.www1.artemis.native_app.core.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

private val QUERY_SETTLE_TIME = 2.seconds

@Composable
fun BasicArtemisTextField(
    modifier: Modifier,
    value: TextFieldValue,
    hint: String,
    maxLines: Int = Int.MAX_VALUE,
    focusRequester: FocusRequester? = null,
    hideHintOnFocus: Boolean = false,
    enabled: Boolean = true,
    backgroundColor: Color,
    textStyle: TextStyle = LocalTextStyle.current,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    onFocusChanged: ((Boolean) -> Unit),
    onValueChange: (TextFieldValue) -> Unit,
) {
    BasicTextField(
        modifier = modifier
            .onFocusChanged { focusState ->
                onFocusChanged(focusState.hasFocus)
            }
            .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier),
        value = value,
        onValueChange = onValueChange,
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .background(backgroundColor)
            ) {
                if (value.text.isEmpty() && !hideHintOnFocus) {
                    Text(
                        text = hint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = textStyle,
                    )
                }
                innerTextField()
            }
        },
        maxLines = maxLines,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        textStyle = textStyle.copy(color = MaterialTheme.colorScheme.onSurface),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        enabled = enabled
    )
}

@Composable
fun BasicSearchTextField(
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    hint: String,
    query: String,
    backgroundColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    textStyle: TextStyle = LocalTextStyle.current,
    testTag: String? = null,
    isSearchEnabled: Boolean = true,
    updateQuery: (String) -> Unit
) {
    val keyboardController = LocalSoftwareKeyboardController.current

    var textFieldValue by remember { mutableStateOf(TextFieldValue(query)) }

    // The texts this field has reported, but not received back as [query] yet. While the user types, [query] lags behind
    // the field, so such a value must not be mistaken for a change from outside and overwrite the newer text.
    val reportedTexts = remember { mutableListOf<String>() }

    LaunchedEffect(query) {
        // The same text can be reported more than once. Only the earliest one is received for sure.
        val reportedIndex = reportedTexts.indexOf(query)
        if (reportedIndex != -1) {
            // Older texts are skipped if the query changes several times before it is shown.
            reportedTexts.subList(0, reportedIndex + 1).clear()
        } else {
            reportedTexts.clear()
            if (query != textFieldValue.text) {
                textFieldValue = TextFieldValue(query, textFieldValue.selection)
            }
        }
    }

    // Skipped texts stay behind and look like a change from outside to one of them. If neither the text nor the query has
    // changed for a while, nothing is on its way any more and the query is right.
    LaunchedEffect(query, textFieldValue.text) {
        delay(QUERY_SETTLE_TIME)
        reportedTexts.clear()
        if (query != textFieldValue.text) {
            textFieldValue = TextFieldValue(query, textFieldValue.selection)
        }
    }

    val updateText = { newValue: TextFieldValue ->
        if (newValue.text != textFieldValue.text) {
            reportedTexts += newValue.text
        }
        textFieldValue = newValue
        updateQuery(newValue.text)
    }

    Box(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .background(backgroundColor)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )

            BasicArtemisTextField(
                modifier = Modifier
                    .weight(1f)
                    .then(testTag?.let { Modifier.testTag(it) } ?: Modifier),
                backgroundColor = backgroundColor,
                hint = hint,
                value = textFieldValue,
                focusRequester = focusRequester,
                onValueChange = updateText,
                maxLines = 1,
                textStyle = textStyle,
                enabled = isSearchEnabled,
                keyboardOptions = KeyboardOptions.Default.copy(
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        keyboardController?.hide()
                    }
                ),
                onFocusChanged = {}
            )

            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { updateText(TextFieldValue("")) },
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .align(Alignment.CenterVertically)
                        .size(20.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.search_field_clear_button_description),
                        tint = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun FakeBasicSearchTextField(
    modifier: Modifier,
    backgroundColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    hint: String,
    onClick: (Boolean) -> Unit
) {
    Box(
        modifier = modifier
            .clickable { onClick(true) }
    ) {
        BasicSearchTextField(
            modifier = Modifier,
            hint = hint,
            query = "",
            updateQuery = {},
            isSearchEnabled = false,
            backgroundColor = backgroundColor
        )
    }
}
package com.example.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow

/**
 * Single-line URL / search input backed directly by Compose's native single-line horizontal
 * scroller. Removing the conflicting outer horizontalScroll wrapper allows smooth drag-scrolling
 * across long URLs and natural cursor-handle edge auto-scrolling without snapping back.
 */
@Composable
fun ScrollableUrlTextField(
    text: String,
    onTextChange: (String) -> Unit,
    placeholderText: String = "",
    modifier: Modifier = Modifier,
    inputTestTag: String? = null,
    textStyle: TextStyle = LocalTextStyle.current.copy(color = MaterialTheme.colorScheme.onSurface),
    placeholderColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    cursorColor: Color = MaterialTheme.colorScheme.primary,
    imeAction: ImeAction = ImeAction.Go,
    onImeAction: () -> Unit = {},
    onFocusChanged: (Boolean) -> Unit = {}
) {
    var fieldValue by remember {
        mutableStateOf(TextFieldValue(text = text, selection = TextRange(text.length)))
    }
    var lastSyncedText by remember { mutableStateOf(text) }

    // Sync only genuine external updates (Clear button, Voice Search, tab change, suggestion tap)
    LaunchedEffect(text) {
        if (text != lastSyncedText) {
            lastSyncedText = text
            if (fieldValue.text != text) {
                fieldValue = TextFieldValue(
                    text = text,
                    selection = TextRange(text.length)
                )
            }
        }
    }

    BasicTextField(
        value = fieldValue,
        onValueChange = { updated ->
            val textChanged = updated.text != fieldValue.text
            fieldValue = updated
            if (textChanged) {
                lastSyncedText = updated.text
                onTextChange(updated.text)
            }
        },
        singleLine = true,
        maxLines = 1,
        textStyle = textStyle,
        cursorBrush = SolidColor(cursorColor),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Uri,
            autoCorrectEnabled = false,
            imeAction = imeAction
        ),
        keyboardActions = KeyboardActions(
            onGo = { onImeAction() },
            onSearch = { onImeAction() },
            onDone = { onImeAction() }
        ),
        decorationBox = { innerTextField ->
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (fieldValue.text.isEmpty() && placeholderText.isNotEmpty()) {
                    Text(
                        text = placeholderText,
                        style = textStyle.copy(color = placeholderColor),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                innerTextField()
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { state -> onFocusChanged(state.isFocused) }
            .let { base ->
                if (inputTestTag != null) base.testTag(inputTestTag) else base
            }
    )
}

package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Single-line URL / search input that lays out its text at full natural width inside an explicit
 * horizontalScroll viewport. This guarantees smooth, momentum-backed left-to-right and
 * right-to-left touch scrolling across long URLs without Compose's internal TextField scroller
 * trapping drags or snapping back on suggestion recompositions.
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
    val scrollState = rememberScrollState()
    val density = LocalDensity.current

    var fieldValue by remember {
        mutableStateOf(TextFieldValue(text = text, selection = TextRange(text.length)))
    }
    var lastSyncedText by remember { mutableStateOf(text) }
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var pendingCursorReveal by remember { mutableStateOf(false) }

    // Sync only genuine external updates (e.g., Clear button, Voice Search, tab change, suggestion tap)
    LaunchedEffect(text) {
        if (text != lastSyncedText) {
            lastSyncedText = text
            if (fieldValue.text != text) {
                fieldValue = TextFieldValue(
                    text = text,
                    selection = TextRange(text.length)
                )
                pendingCursorReveal = text.isNotEmpty()
            }
        }
    }

    BoxWithConstraints(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
    ) {
        val minFieldWidth = maxWidth
        val viewportPx = with(density) { maxWidth.toPx() }

        // Reveal cursor only after typing/editing changes selection — never fight manual horizontal drags
        LaunchedEffect(fieldValue.text, fieldValue.selection, pendingCursorReveal, viewportPx) {
            if (!pendingCursorReveal) return@LaunchedEffect
            pendingCursorReveal = false
            val layout = textLayout ?: return@LaunchedEffect
            if (fieldValue.text.isEmpty() || viewportPx <= 0f) {
                scrollState.scrollTo(0)
                return@LaunchedEffect
            }
            val safeOffset = fieldValue.selection.end.coerceIn(0, layout.layoutInput.text.length)
            val cursorRect = layout.getCursorRect(safeOffset)
            val padPx = with(density) { 18.dp.toPx() }
            val currentScroll = scrollState.value.toFloat()
            val target = when {
                cursorRect.right > currentScroll + viewportPx - padPx ->
                    (cursorRect.right - viewportPx + padPx).coerceIn(0f, scrollState.maxValue.toFloat())
                cursorRect.left < currentScroll + padPx ->
                    (cursorRect.left - padPx).coerceIn(0f, scrollState.maxValue.toFloat())
                else -> return@LaunchedEffect
            }
            scrollState.scrollTo(target.toInt())
        }

        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState)
        ) {
            BasicTextField(
                value = fieldValue,
                onValueChange = { updated ->
                    val textChanged = updated.text != fieldValue.text
                    val selectionChanged = updated.selection != fieldValue.selection
                    fieldValue = updated
                    if (textChanged) {
                        lastSyncedText = updated.text
                        onTextChange(updated.text)
                    }
                    if (textChanged || selectionChanged) {
                        pendingCursorReveal = true
                    }
                },
                singleLine = true,
                maxLines = 1,
                textStyle = textStyle,
                cursorBrush = SolidColor(cursorColor),
                onTextLayout = { textLayout = it },
                keyboardOptions = KeyboardOptions(imeAction = imeAction),
                keyboardActions = KeyboardActions(
                    onGo = { onImeAction() },
                    onSearch = { onImeAction() },
                    onDone = { onImeAction() }
                ),
                decorationBox = { innerTextField ->
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier.widthIn(min = minFieldWidth)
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
                modifier = Modifier
                    .widthIn(min = minFieldWidth)
                    .onFocusChanged { state -> onFocusChanged(state.isFocused) }
                    .let { base ->
                        if (inputTestTag != null) base.testTag(inputTestTag) else base
                    }
            )
        }
    }
}

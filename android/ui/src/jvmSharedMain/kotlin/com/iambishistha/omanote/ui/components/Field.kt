package com.iambishistha.omanote.ui.components

import com.iambishistha.omanote.platform.typing
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.placeholder
import com.iambishistha.omanote.ui.theme.OmanoteColors

/** The field's edge: red on an error, stronger while typing, else the hairline. */
fun fieldBorderOf(c: OmanoteColors, focused: Boolean, error: Boolean): Color = when {
    error -> c.dangerSolid
    focused -> c.lineFocus
    else -> c.line
}

/**
 * The one text field, like the web's Input: a label above, the field, and a hint or an error under
 * it (never both). Focus strengthens the edge and adds a soft ring. For form fields that stand on
 * their own; the composer and page editor are writing surfaces and keep their own.
 */
@Composable
fun OField(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "",
    placeholder: String = "",
    hint: String = "",
    error: String = "",
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    description: String = label.ifEmpty { placeholder },
) {
    val c = Omanote.colors
    val dark = Omanote.dark
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(6.dp)
    val hasError = error.isNotEmpty()
    val ringColor = (if (hasError) c.dangerSolid else c.ink).copy(alpha = if (dark) 0.15f else 0.12f)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (label.isNotEmpty()) Text(label, color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Box(
            Modifier
                .fillMaxWidth()
                .drawBehind {
                    // The focus ring sits outside the field, so the field lines up with its label.
                    if (focused) {
                        val ring = 3.dp.toPx()
                        drawRoundRect(
                            ringColor,
                            topLeft = androidx.compose.ui.geometry.Offset(-ring, -ring),
                            size = androidx.compose.ui.geometry.Size(size.width + 2 * ring, size.height + 2 * ring),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(9.dp.toPx()),
                        )
                    }
                }
                .clip(shape)
                .background(c.surface)
                .border(1.dp, fieldBorderOf(c, focused, hasError), shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = singleLine,
                textStyle = LocalTextStyle.current.copy(color = c.ink, fontSize = 16.sp),
                cursorBrush = SolidColor(c.ink),
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                modifier = Modifier.typing().fillMaxWidth().onFocusChanged { focused = it.isFocused }.semantics { contentDescription = description },
            )
            if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, color = c.placeholder, fontSize = 16.sp)
        }
        when {
            hasError -> Text(error, color = c.dangerSolid, fontSize = 12.sp)
            hint.isNotEmpty() -> Text(hint, color = c.inkFaint, fontSize = 12.sp)
        }
    }
}

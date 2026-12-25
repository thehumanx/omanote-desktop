package com.iambishistha.omanote.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon

/**
 * The hand, for what opens a link: a card shows it all over, as words that can be selected would
 * otherwise ask for the text cursor. Links inside text have it from Compose.
 */
fun Modifier.linkCursor(): Modifier = pointerHoverIcon(PointerIcon.Hand, overrideDescendants = true)

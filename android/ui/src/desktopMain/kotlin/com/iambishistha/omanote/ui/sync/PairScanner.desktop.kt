package com.iambishistha.omanote.ui.sync

import androidx.compose.runtime.Composable

/** A laptop has no camera to scan with: it shows its own code for the phone to scan. */
@Composable
actual fun rememberPairScanner(onResult: (String?) -> Unit): (() -> Unit)? = null

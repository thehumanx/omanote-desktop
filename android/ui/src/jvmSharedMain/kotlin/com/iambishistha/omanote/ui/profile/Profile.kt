package com.iambishistha.omanote.ui.profile

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The user's avatar: their photo in a circle, or omanote's mark when there isn't one. */
@Composable
expect fun UserAvatar(modifier: Modifier = Modifier)

/**
 * The avatar with a small camera badge and a line beside it, to choose or remove the photo. Used
 * in onboarding and Settings.
 */
@Composable
expect fun ProfilePhotoField(modifier: Modifier = Modifier, size: Dp = 64.dp)

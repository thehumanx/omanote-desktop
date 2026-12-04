package com.iambishistha.omanote.domain

/**
 * Port of src/lib/folder-color.ts. Records store the colour key, never a value; the UI
 * resolves a key to the generated Tokens' folder surface and ink colours.
 */
val FOLDER_COLORS = listOf("rose", "amber", "emerald", "teal", "sky", "indigo", "violet", "pink")

/** An unknown key reads as "no colour" rather than as a colour that doesn't exist. */
fun isFolderColor(value: String?): Boolean = value != null && value in FOLDER_COLORS

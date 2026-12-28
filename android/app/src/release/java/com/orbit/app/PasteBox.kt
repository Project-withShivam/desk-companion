package com.orbit.app

import androidx.compose.runtime.Composable

/** Release builds have no paste box. */
@Composable
@Suppress("UNUSED_PARAMETER")
fun PasteBox(onText: (String) -> Unit) = Unit

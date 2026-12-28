package com.orbit.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Debug builds only: paste the pairing text instead of scanning. */
@Composable
fun PasteBox(onText: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Column {
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Paste pairing text (debug)") }, singleLine = true)
        OutlinedButton(onClick = { onText(text); text = "" }, Modifier.fillMaxWidth().height(48.dp)) { Text("Pair with pasted text") }
    }
}

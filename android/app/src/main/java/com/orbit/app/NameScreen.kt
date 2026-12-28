package com.orbit.app

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import com.orbit.character.PuffyView
import com.orbit.character.Eyes
import com.orbit.character.Coat
import com.orbit.character.Mood
import com.orbit.character.Puffy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Asked once, before anything else. */
@Composable
fun NameScreen(onDone: (String) -> Unit) {
    val colors = LocalPalette.current
    var name by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        Alignment.CenterHorizontally) {
        Puffy(Mood.HELLO, Coat.APRICOT, Eyes.BROWN, PuffyView.CARD, Modifier.size(150.dp).clip(RoundedCornerShape(32.dp)).background(Color(0xFF5A46B4)))
        Text("What should I call you?", style = Title, fontSize = 20.sp, lineHeight = 30.sp, color = colors.ink, textAlign = TextAlign.Center)
        OutlinedTextField(name, { name = it.take(20) }, Modifier.fillMaxWidth(), label = { Text("Your name") }, singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
        Button(onClick = { onDone(name) }, Modifier.fillMaxWidth().height(52.dp), enabled = name.isNotBlank()) { Text("Continue") }
        TextButton(onClick = { onDone("") }, Modifier.height(48.dp)) { Text("Skip", color = colors.soft) }
    }
}

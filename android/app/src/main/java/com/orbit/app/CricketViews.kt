package com.orbit.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Pale = Color(0xFFF7F5FF)
private val Dim = Color(0xFFC6BCEB)

private fun badge(state: String) = when (state) {
    "live" -> "LIVE" to Brand.crimson
    "next" -> "UPCOMING" to Brand.primary
    else -> "RESULT" to Color(0xFF2C2060)
}

/** India's match at the top of Today, with the two after it underneath. */
@Composable
fun ScoreCard(cricket: Cricket, match: Match, now: Long) {
    Column(Modifier.fillMaxWidth().background(Brand.deep, RoundedCornerShape(28.dp))
        .border(1.dp, Color(0xFF3A2C78), RoundedCornerShape(28.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val (word, color) = badge(match.state)
            Text(word, Modifier.background(color, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 3.dp),
                style = Body, fontSize = fixed(12), fontWeight = FontWeight.SemiBold, color = Color.White)
            Spacer(Modifier.weight(1f))
            Text("Cricket, ${match.type}", style = Body, fontSize = fixed(12), color = Dim)
        }
        TeamLine(match.team1, match.score1, Pale)
        TeamLine(match.team2, match.score2, Dim)
        val line = if (match.state == "next") Cricket.time(match.start) else match.status
        if (line.isNotEmpty()) Text(line, style = Body, fontSize = fixed(13), color = Brand.mint)
        Text(Cricket.updated(cricket, now), style = Body, fontSize = fixed(12), color = Dim)
        if (cricket.after.isNotEmpty()) Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            cricket.after.forEach { next ->
                Column(Modifier.weight(1f).fillMaxHeight().background(Color(0xFF2C2060), RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 7.dp)) {
                    Text(Cricket.time(next.start), style = Body, fontSize = fixed(11), color = Color(0xFF5CE6E6))
                    Text("${next.team1} v ${next.team2}", style = Body, fontSize = fixed(12), lineHeight = fixed(16),
                        fontWeight = FontWeight.SemiBold, color = Pale)
                }
            }
        }
    }
}

@Composable
private fun TeamLine(team: String, score: String, color: Color) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(team, Modifier.weight(1f), style = Body, fontSize = fixed(17), fontWeight = FontWeight.SemiBold, color = color)
        Text(score, style = Body, fontSize = fixed(20), fontWeight = FontWeight.SemiBold, color = color, maxLines = 1)
    }
}

/** The Cricket tab: India first, then other live matches, then results. */
@Composable
fun ColumnScope.MatchList(cricket: Cricket) {
    val colors = LocalPalette.current
    val shape = RoundedCornerShape(26.dp)
    Box(Modifier.weight(1f).fillMaxWidth().background(colors.card, shape).border(1.dp, colors.line, shape).clip(shape)) {
        if (cricket.matches.isEmpty()) Text(
            if (cricket.needsKey) "Open Puffy on your PC, press \"Cricket key…\", then tap Refresh here."
            else cricket.problem.ifEmpty { "No matches listed yet. Tap Refresh." },
            Modifier.align(Alignment.Center).padding(20.dp), style = Body, color = colors.soft, textAlign = TextAlign.Center)
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            items(cricket.matches) { match ->
                Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("${match.team1} v ${match.team2}", Modifier.weight(1f), style = Body, fontSize = 14.sp,
                            lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, color = colors.ink)
                        val (word, color) = badge(match.state)
                        Text(word, Modifier.background(color, RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
                            style = Body, fontSize = fixed(11), fontWeight = FontWeight.SemiBold, color = Color.White)
                    }
                    val score = listOf(match.score1, match.score2).filter(String::isNotEmpty).joinToString("  ·  ")
                    if (score.isNotEmpty()) Text(score, style = Body, fontSize = 14.sp, color = colors.ink)
                    Text("${match.type}, ${if (match.state == "next") Cricket.time(match.start) else match.status}",
                        style = Body, fontSize = 12.sp, color = colors.soft)
                }
                HorizontalDivider(color = colors.line)
            }
        }
    }
}

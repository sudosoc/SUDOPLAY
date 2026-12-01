package com.sudosoc.sudoplay.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.sudosoc.sudoplay.*
import com.sudosoc.sudoplay.data.Updates

/** "A new version is here": what it brings, and the choice — update now, later, or stay on this one. */
@Composable
fun UpdateDialog(vm: PlayerViewModel) {
    val release = vm.update ?: return
    val stage = vm.updateStage
    Dialog(onDismissRequest = { if (stage !is UpdateStage.Downloading) vm.remindUpdateLater() }) {
        UpdateCard(
            release, stage, vm.settings.appLogo.value,
            onUpdate = { if (stage is UpdateStage.Ready) vm.installUpdate() else vm.downloadUpdate() },
            onLater = { vm.remindUpdateLater() }, onSkip = { vm.skipUpdate() },
        )
    }
}

@Composable
internal fun UpdateCard(release: Updates.Release, stage: UpdateStage, logo: Int, onUpdate: () -> Unit, onLater: () -> Unit, onSkip: () -> Unit) {
    val t = LocalSudo.current
    val ctx = LocalContext.current
    val arabic = Tr.ar
    val notes = remember(release, arabic) { Updates.parseNotes(release.notes, arabic) }
    val shape = RoundedCornerShape(28.dp)
    val card = t.surface.copy(alpha = 1f).compositeOver(t.bgTop)
    Column(Modifier.fillMaxWidth().heightIn(max = 620.dp).clip(shape).background(card).border(1.dp, t.primary.copy(alpha = 0.35f), shape)) {
        // header: the logo with sound rings going out of it
        val ring by rememberInfiniteTransition(label = "ring").animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "r")
        Column(
            Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(t.primary.copy(alpha = 0.32f), t.secondary.copy(alpha = 0.10f), Color.Transparent))).padding(top = 18.dp, bottom = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(104.dp).drawBehind {
                    for (i in 0 until 3) {
                        val q = (ring + i / 3f) % 1f
                        drawCircle(t.primary.copy(alpha = (1f - q) * 0.55f), size.width * (0.34f + 0.26f * q), Offset(size.width / 2, size.height / 2), style = Stroke(2.dp.toPx()))
                    }
                },
                contentAlignment = Alignment.Center,
            ) { LogoImage(logo, 68.dp) }
            Spacer(Modifier.height(8.dp))
            Text("A new version is here", color = t.text, fontWeight = FontWeight.Bold, fontSize = 21.sp)
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(APP_VERSION, t.text.copy(alpha = 0.08f), t.text.copy(alpha = 0.6f))
                Text(if (arabic) "←" else "→", color = t.text.copy(alpha = 0.5f))
                Chip(release.version, t.primary, t.onAccent)
                if (release.size > 0) Text((if (arabic) "%.1f ميجا" else "%.1f MB").format(java.util.Locale.US, release.size / 1048576f), color = t.text.copy(alpha = 0.55f), fontSize = 12.sp)
            }
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            NoteList("What's new", I.AutoAwesome, t.primary, notes.fresh)
            NoteList("Fixed", I.CheckCircle, t.secondary, notes.fixed)
            if (notes.fresh.isEmpty() && notes.fixed.isEmpty()) {
                Text("Improvements and fixes.", color = t.text.copy(alpha = 0.75f), modifier = Modifier.padding(top = 12.dp))
            }
            TextButton({ openUrl(ctx, release.page) }, contentPadding = PaddingValues(0.dp)) { Text("Read everything about this version", fontSize = 12.sp) }
        }
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 10.dp, top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (stage is UpdateStage.Failed) Text(stage.why, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 8.dp))
            if (stage is UpdateStage.Downloading) {
                Box(Modifier.fillMaxWidth().height(50.dp).clip(CircleShape).background(t.text.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
                    Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(stage.fraction.coerceIn(0f, 1f)).background(Brush.horizontalGradient(listOf(t.primary.copy(alpha = 0.75f), t.secondary.copy(alpha = 0.75f)))))
                    Text((if (arabic) "بيتحمّل… " else "Downloading… ") + "${(stage.fraction * 100).toInt()}%", color = t.text, fontWeight = FontWeight.Bold)
                }
                TextButton(onLater) { Text("Cancel") }
            } else {
                Box(
                    Modifier.fillMaxWidth().height(50.dp).clip(CircleShape).background(Brush.horizontalGradient(listOf(t.primary, t.secondary))).clickable(onClick = onUpdate),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        when (stage) { is UpdateStage.Ready -> "Install"; is UpdateStage.Failed -> "Try again"; else -> "Update now" },
                        color = t.onAccent, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onLater) { Text("Remind me later") }
                    TextButton(onSkip) { Text("Stay on my version", color = t.text.copy(alpha = 0.6f)) }
                }
            }
        }
    }
}

@Composable
private fun Chip(text: String, back: Color, front: Color) {
    Text(text, color = front, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(CircleShape).background(back).padding(horizontal = 12.dp, vertical = 4.dp))
}

@Composable
private fun NoteList(title: String, icon: ImageVector, color: Color, lines: List<String>) {
    if (lines.isEmpty()) return
    val t = LocalSudo.current
    Text(title, color = color, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
    lines.take(8).forEach { line ->
        Row(Modifier.padding(vertical = 4.dp)) {
            Icon(icon, null, tint = color, modifier = Modifier.padding(top = 2.dp).size(16.dp))
            Spacer(Modifier.width(10.dp))
            Text(line, color = t.text.copy(alpha = 0.82f), fontSize = 13.sp, lineHeight = 19.sp)
        }
    }
    if (lines.size > 8) Text("+ ${lines.size - 8}", color = t.text.copy(alpha = 0.5f), fontSize = 12.sp, modifier = Modifier.padding(start = 26.dp))
}

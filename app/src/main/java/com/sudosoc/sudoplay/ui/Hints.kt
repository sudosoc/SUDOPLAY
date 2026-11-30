package com.sudosoc.sudoplay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sudosoc.sudoplay.data.AppSettings

/** Short tips about things that are not visible on screen. Each shows until it is dismissed, once. */
object Hints {
    const val LISTS = "lists"
    const val PLAYER = "player"
    const val QUEUE = "queue"
    const val EDITOR = "editor"
    const val SHARE = "share"
    const val VOICE = "voice"

    fun seen(s: AppSettings, id: String) = id in s.hintsSeen.value.split(',')
    fun dismiss(s: AppSettings, id: String) { if (!seen(s, id)) s.hintsSeen.set((s.hintsSeen.value.split(',').filter { it.isNotBlank() } + id).joinToString(",")) }
    fun showAgain(s: AppSettings) = s.hintsSeen.set("")
}

@Composable
fun HintCard(s: AppSettings, id: String, text: String, modifier: Modifier = Modifier) {
    if (Hints.seen(s, id)) return
    val t = LocalSudo.current
    Row(
        modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(t.surface)
            .background(t.primary.copy(alpha = 0.16f)).padding(start = 14.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(I.AutoAwesome, null, tint = t.primary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, color = t.text, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.weight(1f))
        TextButton({ Hints.dismiss(s, id) }) { Text("Got it", fontSize = 12.sp, color = t.primary) }
    }
}

/** The rarely needed options of a settings page, closed until asked for. */
@Composable
internal fun Advanced(content: @Composable ColumnScope.() -> Unit) {
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    RowCard(onClick = { open = !open }) {
        Icon(I.Tune, null, tint = LocalSudo.current.primary)
        Spacer(Modifier.width(12.dp))
        TitleSub("Advanced", if (open) "Tap to hide" else "More options", Modifier.weight(1f))
        Icon(if (open) I.KeyboardArrowUp else I.KeyboardArrowDown, null, tint = LocalSudo.current.text.copy(alpha = 0.6f))
    }
    if (open) Column(content = content)
}

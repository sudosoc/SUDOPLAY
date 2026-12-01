package com.sudosoc.sudoplay.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.Image
import com.sudosoc.sudoplay.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sudosoc.sudoplay.PlayerViewModel
import com.sudosoc.sudoplay.data.NetState

/** First launch: pick a language and a look, see what the app does, start. Four short pages, can be skipped. */
@Composable
fun Onboarding(vm: PlayerViewModel, onDone: () -> Unit) {
    val t = LocalSudo.current
    val st = vm.settings
    var page by remember { mutableIntStateOf(0) }
    SudoBackground {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onDone) { Text("Skip", color = t.text.copy(alpha = 0.7f)) }
            }
            Spacer(Modifier.weight(1f))
            if (page != 1) {
                LogoImage(st.appLogo.value, 96.dp)
                Spacer(Modifier.height(18.dp))
            }
            when (page) {
                0 -> {
                    Text("SUDOPLAY", color = t.text, fontWeight = FontWeight.Black, fontSize = 30.sp, letterSpacing = androidx.compose.ui.unit.TextUnit(3f, androidx.compose.ui.unit.TextUnitType.Sp))
                    Spacer(Modifier.height(6.dp))
                    Text("Music Player by SUDOSOC", color = t.text.copy(alpha = 0.6f))
                    Spacer(Modifier.height(28.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("en" to "English", "ar" to "العربية").forEach { (code, label) ->
                            val on = (st.language.value == code) || (st.language.value == "auto" && Tr.isArabic("auto") == (code == "ar"))
                            M3Chip(label, on) { st.language.set(code) }
                        }
                    }
                }
                1 -> {
                    Tx(if (Tr.ar) "اختار شكلك" else "Pick your look", 22)
                    Spacer(Modifier.height(6.dp))
                    Tx(if (Tr.ar) "تقدر تغيره في أي وقت، وفيه غيرهم كتير في الإعدادات" else "Change it any time; there are many more in Settings", 13, 0.65f)
                    Spacer(Modifier.height(18.dp))
                    listOf("amoled", "midnight", "burgundy", "emerald", "gold", "ivory").chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { id -> LookChoice(Themes.byId(id), st.theme.value == id, Modifier.weight(1f)) { st.theme.set(id) } }
                        }
                    }
                }
                2 -> {
                    Tx(if (Tr.ar) "كل مزاجك في مكان واحد" else "Everything you listen to, in one place", 22)
                    Spacer(Modifier.height(16.dp))
                    listOf(
                        "Your music, with synced lyrics and a sound studio" to "موسيقى موبايلك، بكلمات متزامنة واستوديو صوت",
                        "Online search and Discover — no account needed" to "بحث أونلاين واكتشاف — من غير حساب",
                        "Download songs with their cover and lyrics" to "حمّل الأغاني بالغلاف والكلمات",
                        "Themes, fonts, icons and a Home you arrange yourself" to "ثيمات وخطوط وأيقونات وصفحة رئيسية ترتّبها بنفسك",
                    ).forEach { (en, ar) -> Tx("• " + if (Tr.ar) ar else en, 15, 0.8f); Spacer(Modifier.height(8.dp)) }
                }
                else -> {
                    Tx(if (Tr.ar) "جاهز تبدأ؟" else "Ready?", 22)
                    Spacer(Modifier.height(12.dp))
                    Tx(
                        if (Tr.ar) "هنطلب صلاحية قراءة الموسيقى على موبايلك. مفيش حاجة بتتبعت لأي حد، ولو حبيت تقفل أي حاجة روح الإعدادات ← الخصوصية."
                        else "Next, Android will ask to read the music on your phone. Nothing is sent anywhere; you can review everything in Settings → Privacy.", 15, 0.75f,
                    )
                    if (!NetState.online) { Spacer(Modifier.height(10.dp)); Tx(if (Tr.ar) "أنت أوفلاين دلوقتي — التطبيق شغال بالأغاني اللي على موبايلك." else "You're offline right now — your own music still works.", 13, 0.6f) }
                }
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 16.dp)) {
                repeat(4) { i -> Box(Modifier.size(if (i == page) 22.dp else 8.dp, 8.dp).clip(RoundedCornerShape(50)).background(if (i == page) t.primary else t.text.copy(alpha = 0.25f))) }
            }
            PillButton(if (page < 3) (if (Tr.ar) "التالي" else "Next") else (if (Tr.ar) "يلا نبدأ" else "Get started"), I.Check, filled = true) { if (page < 3) page++ else onDone() }
        }
    }
}

@Composable
private fun LookChoice(theme: AppTheme, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val t = LocalSudo.current
    val shape = RoundedCornerShape(20.dp)
    val art = rememberThemeArt(theme.art, small = true)
    Column(modifier.clip(shape).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.8f).clip(shape).background(theme.surface).border(if (on) 3.dp else 1.dp, if (on) t.primary else t.text.copy(alpha = 0.15f), shape)) {
            if (art != null) Image(art.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (on) Icon(I.CheckCircle, null, tint = Color.White, modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.45f)))
        }
        Text(theme.name, color = if (on) t.primary else t.text.copy(alpha = 0.75f), fontSize = 11.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp))
    }
}

@Composable
private fun Tx(text: String, size: Int, alpha: Float = 1f) {
    Text(text, color = LocalSudo.current.text.copy(alpha = alpha), fontSize = size.sp, fontWeight = if (size >= 20) FontWeight.Bold else FontWeight.Normal, textAlign = TextAlign.Center)
}

@Composable
private fun M3Chip(label: String, on: Boolean, onClick: () -> Unit) {
    val t = LocalSudo.current
    Text(
        label, color = if (on) t.onAccent else t.text, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .then(if (on) Modifier.background(Brush.horizontalGradient(listOf(t.primary, t.secondary))) else Modifier.border(1.dp, t.text.copy(alpha = 0.3f), RoundedCornerShape(50)))
            .clickable(onClick = onClick).padding(horizontal = 22.dp, vertical = 11.dp),
    )
}

/** Shown once after an update. */
@Composable
fun WhatsNew(version: String, onClose: () -> Unit) {
    val en = listOf("The first release of SUDOPLAY", "A new Home, Library and equalizer, and simpler settings", "40 themes with their own artwork, player designs, logos, progress bars and icons: pick your own mix", "Choose what sits at the top of the player: tap it there, or find it in Appearance", "Hold the app’s icon for shortcuts drawn on your logo", "Drag to arrange the queue, playlists, Home and the player’s buttons")
    val ar = listOf("أول إصدار من SUDOPLAY", "رئيسية ومكتبة وإيكوالايزر بتصميم جديد، وإعدادات أبسط", "40 ثيم بصورهم الخاصة وتصاميم مشغل ولوجوهات وشرايط تقديم وأيقونات: اختار تركيبتك", "اختار اللي يظهر أعلى المشغل: دوس عليه هناك، أو من المظهر", "دوس مطول على أيقونة التطبيق هتلاقي اختصارات على اللوجو بتاعك", "اسحب ورتّب الدور والقوايم والرئيسية وأزرار المشغل")
    AlertDialog(
        onDismissRequest = onClose, title = { Text(if (Tr.ar) "الجديد في $version" else "What's new in $version") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) { (if (Tr.ar) ar else en).forEach { Text("• $it") } } },
        confirmButton = { TextButton(onClose) { Text("Got it") } },
    )
}

/** A thin bar when the phone has no internet. */
@Composable
fun OfflineBanner() {
    val t = LocalSudo.current
    Text(
        if (com.sudosoc.sudoplay.data.NetState.online) "Offline mode — only songs on this phone will play" else "No internet — only songs on this phone will play", color = t.onAccent, fontSize = 12.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.Medium,
        modifier = Modifier.fillMaxWidth().background(t.primary.copy(alpha = 0.9f)).padding(vertical = 4.dp),
    )
}

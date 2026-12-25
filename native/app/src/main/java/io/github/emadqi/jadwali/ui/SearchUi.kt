package io.github.emadqi.jadwali.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.emadqi.jadwali.data.Search
import org.json.JSONObject
import java.time.LocalDate

/** نافذة البحث (مثل openSearch في القديم): النتائج تتحدث مع الكتابة */
@Composable
fun SearchSheet(s: JSONObject, today: LocalDate, now: Int, onDismiss: () -> Unit, onPick: (Search.Hit) -> Unit) {
    val p = LocalPalette.current
    var q by remember { mutableStateOf("") }
    val list = remember(s, q) { Search.all(s, q, today, now) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Sheet("بحث", onDismiss, tall = true) {
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().focusRequester(focus),
            placeholder = { Text("ابحث عن مهمة أو دواء أو موعد") },
            leadingIcon = { Icon(Ic.Search, null) }, singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search))
        Column(Modifier.fillMaxWidth().heightIn(min = 200.dp, max = 520.dp).verticalScroll(rememberScrollState())
            .semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                q.isBlank() -> Text("اكتب كلمة من العنوان أو الملاحظة أو التصنيف.", color = p.muted)
                list.isEmpty() -> Text("لا توجد نتائج عن «${q.trim()}».", color = p.muted)
                else -> for (r in list) {
                    val c = hex(r.color)
                    val (kind, icon) = when (r.kind) { "task" -> "مهمة" to Ic.Calendar; "med" -> "دواء" to Ic.Pill; else -> "موعد" to Ic.Pin }
                    Row(Modifier.fillMaxWidth().testTag("search-hit").clip(RoundedCornerShape(12.dp)).background(p.surface)
                        .clickable(role = Role.Button) { onPick(r) }.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(34.dp).background(mix(p.surface, c, .15f), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                            Icon(icon, null, Modifier.size(18.dp), tint = c)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(r.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (r.sub.isNotEmpty()) Text(r.sub, style = MaterialTheme.typography.bodySmall, color = p.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Text(kind, Modifier.background(p.surface2, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

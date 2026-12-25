package io.github.emadqi.jadwali.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.emadqi.jadwali.data.Counts

/** رسائل قصيرة تحت الشاشة */
val LocalToast = staticCompositionLocalOf { SnackbarHostState() }

/** «#2563EB» → لون */
fun hex(s: String?, fallback: Color = Color(0xFF64748B)): Color =
    runCatching { Color(android.graphics.Color.parseColor(s)) }.getOrDefault(fallback)

fun mix(a: Color, b: Color, f: Float) = lerp(a, b, f)

/** اهتزاز خفيف (بعد ما ينحفظ «أخذتها») */
fun haptic(view: View) {
    view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
}

/** علامة المعيّن (سدو) */
@Composable
fun Diamond(color: Color, size: Int = 9, modifier: Modifier = Modifier) {
    Box(modifier.size(size.dp).rotate(45f).background(color, RoundedCornerShape(1.dp)))
}

@Composable
fun Panel(title: String?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    Column(
        modifier.fillMaxWidth().background(p.surface, RoundedCornerShape(14.dp))
            .border(1.dp, p.line, RoundedCornerShape(14.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (title != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionMark(p.accent)
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        content()
    }
}

@Composable
fun Step(n: Int, text: String) {
    val p = LocalPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 2.dp)) {
        Box(Modifier.size(24.dp).background(p.surface2, RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
            Text("$n", style = MaterialTheme.typography.labelLarge, color = p.accent)
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

/** جدول أعداد: عمود لكل مجموعة (مثلاً «في الملف» و«الحين») */
@Composable
fun CountsTable(cols: List<Pair<String, List<Pair<String, Int>>>>) {
    val p = LocalPalette.current
    val labels = cols.first().second.map { it.first }
    Column {
        if (cols.size > 1) Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
            Spacer(Modifier.weight(1.6f))
            cols.forEach { Text(it.first, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = p.muted) }
        }
        labels.forEachIndexed { i, label ->
            val values = cols.map { it.second[i].second }
            val differs = values.distinct().size > 1
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1.6f), style = MaterialTheme.typography.bodyMedium)
                values.forEach {
                    Text("$it", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold, color = if (differs && cols.size > 1) p.accent else p.text)
                }
            }
        }
    }
}

/** شريط أحمر واضح لو فشل الحفظ */
@Composable
fun SaveErrorBar(text: String, onRetry: () -> Unit, onBackup: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Column(
        modifier.fillMaxWidth().background(p.danger, RoundedCornerShape(14.dp)).padding(14.dp)
            .semantics { liveRegion = LiveRegionMode.Assertive },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text, color = p.onDanger, style = MaterialTheme.typography.titleMedium)
        Text("لا تغلق التطبيق قبل أن تحاول مرة أخرى أو تحفظ نسخة.", color = p.onDanger, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onRetry, colors = ButtonDefaults.buttonColors(containerColor = p.onDanger, contentColor = p.danger)) {
                Text("حاول مرة أخرى")
            }
            OutlinedButton(onClick = onBackup, colors = ButtonDefaults.outlinedButtonColors(contentColor = p.onDanger)) {
                Text("حفظ نسخة")
            }
        }
    }
}

/** نتيجة نقل البيانات من التطبيق القديم (تطلع مرة وحدة) */
@Composable
fun SwitchDialog(text: String, onOk: () -> Unit) = AlertDialog(
    onDismissRequest = {}, title = { Text("أهلاً بك في جدولي") }, text = { Text(text) },
    confirmButton = { Button(onClick = onOk) { Text("حسناً") } },
)

/** عناصر فيها تاريخ أو وقت تالف: ما ننبّه عليها، ولازم المستخدم يعرف */
@Composable
fun IssuesBar(items: List<String>) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).background(mix(p.bg, p.danger, .12f), RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("يوجد تاريخ أو وقت غير صحيح، وقد لا تصل تنبيهاته", color = p.danger, style = MaterialTheme.typography.titleMedium)
        Text(items.take(3).joinToString("\n") + if (items.size > 3) "\nو${items.size - 3} غيرها" else "", style = MaterialTheme.typography.bodyMedium)
        Text("افتحها وصحّح التاريخ أو الوقت. بقية التنبيهات تعمل.", color = p.muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun PasswordDialog(
    title: String, message: String, confirm: Boolean, error: String?,
    onCancel: () -> Unit, onOk: (String) -> Unit,
) {
    var p1 by remember { mutableStateOf("") }
    var p2 by remember { mutableStateOf("") }
    var err by remember(error) { mutableStateOf(error) }
    val kb = KeyboardOptions(keyboardType = KeyboardType.Password)
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(message)
                OutlinedTextField(p1, { p1 = it }, label = { Text("كلمة السر") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb)
                if (confirm) OutlinedTextField(p2, { p2 = it }, label = { Text("أعد كتابة كلمة السر") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb)
                if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Button(onClick = {
                when {
                    // النسخ القديمة ممكن كلمتها 4 خانات، فتنفتح. الجديدة 8 أو أكثر
                    confirm && p1.length < 8 -> err = "يجب أن تكون كلمة السر 8 خانات أو أكثر"
                    p1.isEmpty() -> err = "اكتب كلمة السر"
                    confirm && p1 != p2 -> err = "كلمتا السر غير متطابقتين"
                    else -> onOk(p1)
                }
            }) { Text("حسناً") }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("إلغاء") } },
    )
}

/** اختيار من خيارات (مثل choose في التطبيق القديم) */
data class Choice(val label: String, val danger: Boolean = false, val action: () -> Unit)

@Composable
fun ChoiceDialog(title: String, message: String, choices: List<Choice>, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                choices.forEach { c ->
                    TextButton(onClick = { onDismiss(); c.action() }) {
                        Text(c.label, color = if (c.danger) p.danger else p.accent, fontWeight = FontWeight.Bold)
                    }
                }
                TextButton(onClick = onDismiss) { Text("إلغاء", color = p.muted) }
            }
        },
    )
}

/** سطر فيه نص ومفتاح تشغيل */
@Composable
fun SwitchRow(title: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Switch) { onChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = p.muted)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** زر صغير بخيار (Chip) */
@Composable
fun Chip(label: String, selected: Boolean, color: Color? = null, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalPalette.current
    val bg = if (selected) p.text else p.surface
    val fg = if (selected) p.bg else p.text
    Row(
        Modifier.background(bg, RoundedCornerShape(10.dp)).border(1.5.dp, if (selected) p.text else p.line, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, role = Role.Checkbox, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(16.dp), tint = fg)
        if (color != null) Box(Modifier.size(9.dp).background(color, RoundedCornerShape(5.dp)))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = if (enabled) fg else p.muted.copy(alpha = .5f))
    }
}

/** عنوان حقل في النماذج */
@Composable
fun FieldLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = LocalPalette.current.muted, modifier = Modifier.padding(top = 6.dp))
}

@Composable
fun SectionGap() = Spacer(Modifier.height(4.dp))

/**
 * بديل height(IntrinsicSize.Min) لصف فيه spacedBy: الصف ما يحسب المسافات بين عناصره وهو يقدّر الارتفاع،
 * فالنص اللي ينزل سطر زيادة كان ينقص. spacing = مجموع المسافات بين العناصر.
 */
internal fun Modifier.fitHeight(spacing: Dp) = layout { m, c ->
    val h = m.minIntrinsicHeight((c.maxWidth - spacing.roundToPx()).coerceAtLeast(0)).coerceIn(c.minHeight, c.maxHeight)
    val box = m.measure(c.copy(minHeight = h, maxHeight = h))
    layout(box.width, h) { box.place(0, 0) }
}

/**
 * صف فيه عنصر أساسي (main) ياخذ العرض الباقي، والعناصر الثانية تمتد بطوله (fillMaxHeight).
 * الأساسي ينقاس قياس حقيقي أول، فما ينقص منه شي: IntrinsicSize مع FlowRow يقدّر الارتفاع غلط لما ينزل سطر ثاني.
 */
@Composable
internal fun MatchRow(main: Int, modifier: Modifier = Modifier, spacing: Dp = 0.dp, center: Boolean = false, content: @Composable () -> Unit) {
    Layout(content, modifier) { items, c ->
        val gap = spacing.roundToPx()
        val widths = items.mapIndexed { i, m -> if (i == main) 0 else m.maxIntrinsicWidth(c.maxHeight) }
        val room = (c.maxWidth - widths.sum() - gap * (items.size - 1)).coerceAtLeast(0)
        val body = items[main].measure(Constraints(minWidth = room, maxWidth = room))
        val h = maxOf(body.height, items.indices.filter { it != main }.maxOfOrNull { items[it].minIntrinsicHeight(widths[it]) } ?: 0)
        val placed = items.mapIndexed { i, m -> if (i == main) body else m.measure(Constraints(maxWidth = widths[i], maxHeight = h)) }
        layout(c.maxWidth, h) {
            var x = 0
            for (b in placed) { b.placeRelative(x, if (center) (h - b.height) / 2 else 0); x += b.width + gap }
        }
    }
}

package dev.photosync

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Always dark, with square corners and thin borders, after the Render dashboard. */
object Palette {
    val background = Color(0xFF0D0D0D)
    val panel = Color(0xFF141414)
    val border = Color(0xFF606060)
    val divider = Color(0xFF3E3E3E)
    val text = Color(0xFFFFFFFF)
    val muted = Color(0xFFB0B0B0)
    val selected = Color(0xFF26034F)
    val accent = Color(0xFFB794F6)
    val okFill = Color(0xFF153824)
    val okText = Color(0xFFD2FBE6)
    val badFill = Color(0xFF4A1519)
    val badText = Color(0xFFFFDADA)
    val neutralFill = Color(0xFF282828)
}

private val scheme = darkColorScheme(
    primary = Palette.accent,
    background = Palette.background,
    onBackground = Palette.text,
    surface = Palette.background,
    onSurface = Palette.text,
    onSurfaceVariant = Palette.muted,
    outline = Palette.border,
    error = Color(0xFFFF8A8A),
)

@Composable
fun Theme(content: @Composable () -> Unit) = MaterialTheme(scheme, content = content)

val square = RoundedCornerShape(0.dp)

@Composable
fun Label(text: String) = Text(
    text.uppercase(),
    color = Palette.muted,
    style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, letterSpacing = 0.8.sp),
)

enum class Tone(val fill: Color, val text: Color, @param:DrawableRes val icon: Int?) {
    OK(Palette.okFill, Palette.okText, R.drawable.ic_check),
    BAD(Palette.badFill, Palette.badText, R.drawable.ic_warning),
    NEUTRAL(Palette.neutralFill, Palette.text, null),
}

@Composable
fun Chip(text: String, tone: Tone) = Row(
    Modifier.background(tone.fill).padding(horizontal = 12.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    tone.icon?.let { Icon(painterResource(it), null, Modifier.size(18.dp), tint = tone.text) }
    Text(text, color = tone.text, style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().border(1.dp, Palette.border).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    content = content,
)

@Composable
fun SquareButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    filled: Boolean = false,
    enabled: Boolean = true,
) = Surface(
    onClick = onClick,
    modifier = modifier.heightIn(min = 48.dp).alpha(if (enabled) 1f else 0.4f)
        .semantics { role = Role.Button },
    enabled = enabled,
    shape = RectangleShape,
    color = if (filled) Palette.selected else Color.Transparent,
    contentColor = Palette.text,
    border = BorderStroke(1.dp, if (filled) Palette.accent else Palette.border),
) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Icon(painterResource(it), null, Modifier.size(24.dp)) }
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

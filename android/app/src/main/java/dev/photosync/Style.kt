package dev.photosync

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** "Quiet dark, rows": grouped cards on near-black with one indigo action. Always dark. */
object Palette {
    val background = Color(0xFF101113)
    val card = Color(0xFF17181B)
    val border = Color(0xFF26282D)
    val tile = Color(0xFF2C2E35)
    val button = Color(0xFF202227)
    val accent = Color(0xFF5A63D8)
    val text = Color(0xFFECECEE)
    val muted = Color(0xFFA4A6AD)
    val ok = Color(0xFF58C48A)
    val warn = Color(0xFFE9B44C)
    val bad = Color(0xFFF0787C)
    val danger = Color(0xFF8F2F36)
}

val cardShape = RoundedCornerShape(14.dp)

@OptIn(ExperimentalTextApi::class)
private val inter = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map {
        Font(R.font.inter, it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight)))
    }
)

/** Body text in Inter. The size sets the line height. */
fun type(size: Int, weight: FontWeight = FontWeight.Normal, color: Color = Palette.text) = TextStyle(
    color = color, fontFamily = inter, fontSize = size.sp, fontWeight = weight,
    lineHeight = 1.3.em, letterSpacing = (-0.01).em,
)

@Composable
fun Theme(content: @Composable () -> Unit) = MaterialTheme(
    darkColorScheme(
        primary = Palette.accent, background = Palette.background, onBackground = Palette.text,
        surface = Palette.background, onSurface = Palette.text,
    )
) {
    CompositionLocalProvider(LocalTextStyle provides type(17), content = content)
}

@Composable
fun Title(text: String) = Text(
    text, Modifier.padding(horizontal = 4.dp),
    style = type(34, FontWeight.Bold).copy(letterSpacing = (-0.02).em),
)

/** A group of rows. */
@Composable
fun Group(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().clip(cardShape).background(Palette.card)
        .border(1.dp, Palette.border, cardShape),
    content = content,
)

/** A card holding free-form content. */
@Composable
fun Card(content: @Composable ColumnScope.() -> Unit) = Group {
    Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(12.dp), content = content)
}

@Composable
fun Line() = HorizontalDivider(color = Palette.border)

/** One row in a [Group]: an icon tile, then the content. */
@Composable
fun Item(
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    minHeight: Int = 52,
    content: @Composable RowScope.() -> Unit,
) = Row(
    modifier.fillMaxWidth().heightIn(min = minHeight.dp).padding(horizontal = 16.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(14.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Tile(icon, 30, 7)
    content()
}

@Composable
fun Tile(@DrawableRes icon: Int, size: Int, corner: Int) = Box(
    Modifier.size(size.dp).background(Palette.tile, RoundedCornerShape(corner.dp)),
    contentAlignment = Alignment.Center,
) { Glyph(icon, size * 5 / 8, Color.White) }

@Composable
fun Glyph(@DrawableRes icon: Int, size: Int, tint: Color = Palette.text) =
    Icon(painterResource(icon), null, Modifier.size(size.dp), tint)

@Composable
fun PlainButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    primary: Boolean = false,
    fill: Color = if (primary) Palette.accent else Palette.button,
    ink: Color = if (primary) Color.White else Palette.text,
    enabled: Boolean = true,
) = Surface(
    onClick = onClick,
    modifier = modifier.heightIn(min = 48.dp).alpha(if (enabled) 1f else 0.45f)
        .semantics { role = Role.Button },
    enabled = enabled,
    shape = RoundedCornerShape(8.dp),
    color = fill,
) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Glyph(it, 18, ink) }
        Text(text, style = type(15, FontWeight.Medium, ink))
    }
}

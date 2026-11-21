@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.finman.ui.fresh

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.finman.ui.theme.FinMonoFamily
import app.finman.ui.theme.FinSpacing
import app.finman.ui.theme.nudgeBg
import app.finman.ui.theme.nudgeText
import app.finman.ui.theme.pressScale
import app.finman.ui.theme.rememberPressScale
import androidx.compose.ui.unit.TextUnit

/* ---------- Token helpers ---------- */

@Composable fun ink(): Color = MaterialTheme.colorScheme.onSurface
@Composable fun ink2(): Color = MaterialTheme.colorScheme.onSurfaceVariant
@Composable fun hairline(): Color = MaterialTheme.colorScheme.outlineVariant
@Composable fun fill(): Color = MaterialTheme.colorScheme.surfaceVariant
@Composable fun cardBg(): Color = MaterialTheme.colorScheme.surfaceContainerLowest
@Composable fun emerald(): Color = MaterialTheme.colorScheme.primary
@Composable fun chipHi(): Color = MaterialTheme.colorScheme.primaryContainer

val CardShape = RoundedCornerShape(24.dp)
val FieldShape = RoundedCornerShape(16.dp)
val PillShape = RoundedCornerShape(24.dp)

/** Root background for every fresh screen. */
@Composable
fun Modifier.screenBg(): Modifier = this.background(MaterialTheme.colorScheme.background)

/* ---------- Brand / top bars ---------- */

/** Shared card-and-lock artwork used by headers, unlock and About. */
@Composable
fun BrandMark(modifier: Modifier = Modifier, size: Dp = 40.dp) {
    androidx.compose.foundation.Image(
        painter = androidx.compose.ui.res.painterResource(app.finman.R.drawable.brand_mark),
        contentDescription = null,
        modifier = modifier.size(size).clip(RoundedCornerShape(size * 0.23f)),
    )
}

/** Circle with the profile initial, chip-hi background. */
@Composable
fun AvatarCircle(initial: String, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(chipHi()),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial.take(1).uppercase().ifEmpty { "?" },
            style = MaterialTheme.typography.titleMedium,
            color = emerald(),
        )
    }
}

/**
 * Top bar for the three tabs: brand mark left, icon actions + avatar right.
 * The edit (pencil) action is only shown on Home.
 */
@Composable
fun TabTopBar(
    profileInitial: String,
    onLock: () -> Unit,
    onProfile: () -> Unit,
    lockIcon: ImageVector,
    modifier: Modifier = Modifier,
    onEditHome: (() -> Unit)? = null,
    editIcon: ImageVector? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = FinSpacing.lg, vertical = FinSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BrandMark()
        Spacer(Modifier.weight(1f))
        if (onEditHome != null && editIcon != null) {
            IconButton(onClick = onEditHome) {
                Icon(editIcon, contentDescription = "Customise Home", tint = ink())
            }
        }
        IconButton(onClick = onLock) {
            Icon(lockIcon, contentDescription = "Lock vault", tint = ink())
        }
        IconButton(onClick = onProfile) {
            AvatarCircle(profileInitial)
        }
    }
}

/** Top bar for drill-in screens: back chevron + optional crumb + trailing actions. */
@Composable
fun BackTopBar(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    crumb: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = FinSpacing.sm, vertical = FinSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.Filled.KeyboardArrowLeft, contentDescription = "Back", tint = ink())
        }
        if (crumb != null) {
            Text(crumb, style = MaterialTheme.typography.titleMedium, color = ink())
        }
        Spacer(Modifier.weight(1f))
        actions()
    }
}

/** Big screen title, with an optional ink2 count and subtitle line. */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    count: Int? = null,
    subtitle: String? = null,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = title,
                style = MaterialTheme.typography.displayMedium,
                color = ink(),
            )
            if (count != null) {
                Spacer(Modifier.width(FinSpacing.md))
                Text(
                    text = "$count",
                    style = MaterialTheme.typography.headlineMedium,
                    color = ink2(),
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
        }
        if (subtitle != null) {
            Spacer(Modifier.height(FinSpacing.xs))
            Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = ink2())
        }
    }
}

/* ---------- Search ---------- */

/** Static pill that opens search. */
@Composable
fun SearchPill(hint: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(PillShape)
            .background(fill())
            .clickable(onClick = onClick)
            .padding(horizontal = FinSpacing.lg, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, contentDescription = null, tint = ink2(), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(FinSpacing.md))
        Text(hint, style = MaterialTheme.typography.bodyLarge, color = ink2())
    }
}

/** Active search field: pill, emerald border when focused, clear X. */
@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    focused: Boolean = true,
) {
    val borderColor = if (focused) emerald() else hairline()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(PillShape)
            .background(cardBg())
            .border(BorderStroke(1.5.dp, borderColor), PillShape)
            .padding(horizontal = FinSpacing.lg, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, contentDescription = null, tint = ink2(), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(FinSpacing.md))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(hint, style = MaterialTheme.typography.bodyLarge, color = ink2())
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = ink()),
                cursorBrush = SolidColor(emerald()),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            IconButton(onClick = { onValueChange("") }, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Filled.Close, contentDescription = "Clear", tint = ink2(), modifier = Modifier.size(18.dp))
            }
        }
    }
}

/* ---------- Cards and rows ---------- */

/** White grouped card with a hairline border, 24 radius. */
@Composable
fun ListCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CardShape,
        color = cardBg(),
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, hairline()),
        content = { Column(content = content) },
    )
}

@Composable
fun RowDivider(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(hairline())
    )
}

/** Rounded-square tile holding an icon (list rows, quick add, settings). */
@Composable
fun IconTile(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    background: Color = fill(),
    tint: Color = ink(),
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(14.dp))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

/**
 * Standard list row: leading content, title + optional subtitle (mono
 * capable), trailing content. Whole row is tappable with press feedback.
 */
@Composable
fun ItemRow(
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    title: @Composable () -> Unit,
    subtitle: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressState = rememberPressScale(interactionSource)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .pressScale(pressState)
            .then(
                if (onClick != null) {
                    Modifier.clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
                } else Modifier
            )
            .padding(horizontal = FinSpacing.lg, vertical = FinSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(FinSpacing.md))
        }
        Column(Modifier.weight(1f)) {
            title()
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                subtitle()
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(FinSpacing.md))
            trailing()
        }
    }
}

@Composable
fun RowTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = ink(),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun RowSubtitle(text: String, modifier: Modifier = Modifier, mono: Boolean = false) {
    Text(
        text,
        modifier = modifier,
        style = if (mono) {
            MaterialTheme.typography.bodyMedium.copy(fontFamily = FinMonoFamily)
        } else {
            MaterialTheme.typography.bodyMedium
        },
        color = ink2(),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun RowChevron(tint: Color = ink2()) {
    Icon(
        Icons.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(22.dp),
    )
}

/* ---------- Section headers ---------- */

@Composable
fun SectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = ink2(),
            modifier = Modifier.weight(1f),
        )
        action?.invoke()
    }
}

@Composable
fun SectionAction(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = emerald(),
        )
        Icon(
            Icons.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = emerald(),
            modifier = Modifier.size(18.dp),
        )
    }
}

/* ---------- Nudge ---------- */

/** Amber recommendation card on Home. */
@Composable
fun NudgeCard(
    icon: ImageVector,
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = nudgeBg(),
        tonalElevation = 0.dp,
    ) {
        Column(Modifier.padding(FinSpacing.lg)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = nudgeText(), modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(FinSpacing.md))
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = nudgeText(),
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Dismiss", tint = nudgeText(), modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(FinSpacing.xs))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = nudgeText())
            Spacer(Modifier.height(FinSpacing.sm))
            Row(
                modifier = Modifier.clickable(onClick = onAction),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    actionLabel,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Icon(
                    Icons.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/* ---------- Quick add ---------- */

@Composable
fun QuickAddTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    /** Item total for this kind; shown under the label only when > 0. */
    count: Int = 0,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressState = rememberPressScale(interactionSource)
    Column(
        modifier = modifier
            .pressScale(pressState)
            .clip(RoundedCornerShape(20.dp))
            .background(if (highlighted) chipHi() else fill())
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .heightIn(min = 108.dp)
            .padding(vertical = FinSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = ink(), modifier = Modifier.size(30.dp))
        Spacer(Modifier.height(FinSpacing.sm))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = ink())
        if (count > 0) {
            Spacer(Modifier.height(2.dp))
            Text(
                "$count item" + (if (count == 1) "" else "s"),
                style = MaterialTheme.typography.bodySmall,
                color = ink2(),
            )
        }
    }
}

/* ---------- Chips ---------- */

/** Segmented choice chip: selected = chip-hi fill, emerald border + text. */
@Composable
fun SegmentChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (selected) chipHi() else Color.Transparent
    val borderColor = if (selected) emerald() else hairline()
    val textColor = if (selected) emerald() else ink()
    Text(
        label,
        modifier = modifier
            .clip(PillShape)
            .background(bg)
            .border(BorderStroke(1.dp, borderColor), PillShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        style = MaterialTheme.typography.titleSmall,
        color = textColor,
    )
}

/** Filter chip row item (Vault filters): filled chip, selected = chip-hi. */
@Composable
fun FilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    Row(
        modifier = modifier
            .clip(PillShape)
            .background(if (selected) chipHi() else MaterialTheme.colorScheme.secondaryContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = ink(), modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, style = MaterialTheme.typography.bodyMedium, color = ink())
    }
}

/* ---------- Buttons ---------- */

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp),
        shape = RoundedCornerShape(28.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = emerald(),
            contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = fill(),
            disabledContentColor = ink2(),
        ),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(FinSpacing.sm))
        }
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

/** chip-hi background, emerald text (e.g. "Lock now" on Profile). */
@Composable
fun TonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp),
        shape = RoundedCornerShape(28.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = chipHi(),
            contentColor = emerald(),
        ),
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun EmeraldTextAction(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        label,
        modifier = modifier
            .clip(PillShape)
            .clickable(onClick = onClick)
            .padding(horizontal = FinSpacing.md, vertical = FinSpacing.sm),
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = emerald(),
    )
}

/* ---------- Switch ---------- */

@Composable
fun FreshSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedTrackColor = emerald(),
            checkedThumbColor = Color.White,
            checkedBorderColor = emerald(),
            uncheckedTrackColor = fill(),
            uncheckedThumbColor = Color.White,
            uncheckedBorderColor = hairline(),
        ),
    )
}

/* ---------- FAB ---------- */

@Composable
fun FabAdd(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(60.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(emerald())
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Add, contentDescription = "Add", tint = Color.White, modifier = Modifier.size(28.dp))
    }
}

/* ---------- Bottom bar ---------- */

enum class FreshTab(val title: String, val icon: ImageVector) {
    HOME("Home", Icons.Outlined.Home),
    VAULT("Vault", Icons.Outlined.Shield),
    SETTINGS("Settings", Icons.Outlined.Tune),
}

/** Three-tab bottom bar: active tab icon sits in a chip-hi pill. */
@Composable
fun FreshBottomBar(
    current: FreshTab,
    onSelect: (FreshTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
    ) {
        Column {
            Box(Modifier.fillMaxWidth().height(1.dp).background(hairline()))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = FinSpacing.xl, vertical = FinSpacing.sm),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                FreshTab.entries.forEach { tab ->
                    val active = tab == current
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelect(tab) }
                            .padding(horizontal = FinSpacing.lg, vertical = FinSpacing.xs),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .widthIn(min = 52.dp)
                            .height(32.dp)
                                .clip(PillShape)
                                .background(if (active) chipHi() else Color.Transparent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                tab.icon,
                                contentDescription = tab.title,
                                tint = ink(),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            tab.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = ink(),
                        )
                    }
                }
            }
        }
    }
}

/* ---------- Form fields ---------- */

@Composable
fun FieldLabel(text: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(modifier = modifier.fillMaxWidth()) {
        Text(
            text,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = ink(),
        )
        if (trailing != null) {
            Text(
                "  $trailing",
                style = MaterialTheme.typography.bodyMedium,
                color = ink2(),
            )
        }
    }
}

/** Filled pill text field, no visible border. */
@Composable
fun FreshField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    minHeight: Dp = 54.dp,
    secret: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    var secretRevealed by remember { mutableStateOf(false) }
    val style = MaterialTheme.typography.bodyLarge.copy(
        color = ink(),
        fontFamily = if (mono) FinMonoFamily else null,
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .clip(FieldShape)
            .background(fill())
            .padding(horizontal = FinSpacing.lg, vertical = 14.dp),
        verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
    ) {
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    placeholder,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = if (mono) FinMonoFamily else null,
                    ),
                    color = ink2(),
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                textStyle = style,
                cursorBrush = SolidColor(emerald()),
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (secret) KeyboardType.Password else keyboardType,
                ),
                visualTransformation = if (secret && !secretRevealed) {
                    PasswordVisualTransformation()
                } else {
                    VisualTransformation.None
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (secret) {
            Spacer(Modifier.width(FinSpacing.sm))
            Icon(
                if (secretRevealed) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                contentDescription = if (secretRevealed) "Hide" else "Show",
                tint = ink2(),
                modifier = Modifier
                    .size(22.dp)
                    .clip(PillShape)
                    .clickable { secretRevealed = !secretRevealed },
            )
        } else if (trailing != null) {
            Spacer(Modifier.width(FinSpacing.sm))
            trailing()
        }
    }
}

/** Filled pill that behaves like a dropdown/select. */
@Composable
fun SelectField(
    value: String?,
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clip(FieldShape)
            .background(fill())
            .clickable(onClick = onClick)
            .padding(horizontal = FinSpacing.lg, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            value ?: placeholder,
            style = MaterialTheme.typography.bodyLarge,
            color = if (value != null) ink() else ink2(),
            modifier = Modifier.weight(1f),
        )
        Icon(Icons.Filled.KeyboardArrowRight, contentDescription = null, tint = ink2())
    }
}

/* ---------- Form sheet scaffold ---------- */

/**
 * Modal add/edit form: X close, big title, scrollable fields, pinned
 * primary action at the bottom.
 */
@Composable
fun FormScaffold(
    title: String,
    onClose: () -> Unit,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    actionEnabled: Boolean = true,
    actionIcon: ImageVector? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .screenBg()
            .statusBarsPadding()
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = FinSpacing.lg),
        ) {
            Spacer(Modifier.height(FinSpacing.sm))
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = "Close", tint = ink())
            }
            Spacer(Modifier.height(FinSpacing.xs))
            Text(
                title,
                style = MaterialTheme.typography.displayMedium,
                color = ink(),
            )
            Spacer(Modifier.height(FinSpacing.lg))
            content()
            Spacer(Modifier.height(FinSpacing.xl))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = FinSpacing.lg)
                .padding(bottom = FinSpacing.lg, top = FinSpacing.sm)
                .navigationBarsPadding(),
        ) {
            PrimaryButton(actionLabel, onAction, enabled = actionEnabled, icon = actionIcon)
        }
    }
}

/* ---------- Info pill / empty state / misc ---------- */

/** Neutral filled pill with an icon and ink2 text (detail screens). */
@Composable
fun InfoPill(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(fill())
            .padding(horizontal = FinSpacing.lg, vertical = FinSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = ink2(), modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(FinSpacing.md))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = ink2())
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp, horizontal = FinSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconTile(icon, size = 64.dp)
        Spacer(Modifier.height(FinSpacing.lg))
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            color = ink(),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(FinSpacing.sm))
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = ink2(),
            textAlign = TextAlign.Center,
        )
        if (action != null) {
            Spacer(Modifier.height(FinSpacing.lg))
            action()
        }
    }
}

/** Small centred ink2 metadata line ("Added … · Updated …"). */
@Composable
fun MetadataFooter(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.fillMaxWidth(),
        style = MaterialTheme.typography.bodySmall,
        color = ink2(),
        textAlign = TextAlign.Center,
    )
}

/** Letter group header ("A", "B") inside category lists. */
@Composable
fun LetterHeader(letter: String, modifier: Modifier = Modifier) {
    Text(
        letter,
        modifier = modifier.padding(horizontal = FinSpacing.xs, vertical = FinSpacing.xs),
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        color = ink2(),
    )
}

/* ---------- Card art ---------- */

/** Card-art background: the selected accent's saturated tone in every
 *  mode. Dark mode's `primary` is the pastel on-container tone, which
 *  white card text cannot sit on, so dark/deep-black use
 *  `inversePrimary` (the accent's light-mode tone) instead. Reading the
 *  colour scheme keeps the art in sync when the accent changes. */
@Composable
fun cardArtColor(): Color =
    if (MaterialTheme.colorScheme.background.luminance() > 0.5f) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.inversePrimary
    }

/** Small card-art thumbnail used in list rows. [label] is kept for the
 *  shared call sites; the art colour follows the selected accent. */
@Composable
fun CardArtThumb(
    label: String,
    networkLabel: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(cardArtColor()),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 6.dp, top = 6.dp)
                .size(width = 12.dp, height = 9.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.35f)),
        )
        AutoShrinkText(
            networkLabel.uppercase(),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 6.dp, bottom = 4.dp),
            style = TextStyle(
                fontFamily = FinMonoFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 8.sp,
            ),
            color = Color.White,
            minSize = 5.sp,
        )
    }
}

/**
 * Large card-art hero for the card detail screen. Shows network + type,
 * a chip, the masked number (last 4 in clear) and holder / expires.
 */
@Composable
fun CardArtLarge(
    label: String,
    networkLabel: String,
    typeLabel: String,
    maskedNumber: String,
    holder: String,
    expires: String,
    modifier: Modifier = Modifier,
    bank: String? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(cardArtColor())
            .padding(FinSpacing.lg),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    networkLabel.uppercase(),
                    style = TextStyle(
                        fontFamily = FinMonoFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 15.sp,
                        letterSpacing = 2.sp,
                    ),
                    color = Color.White,
                )
                if (!bank.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        bank,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                typeLabel.uppercase(),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
            )
        }
        Spacer(Modifier.height(FinSpacing.sm))
        Box(
            modifier = Modifier
                .size(width = 38.dp, height = 28.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.White.copy(alpha = 0.35f)),
        )
        Spacer(Modifier.height(FinSpacing.lg))
        MaskedSecretText(
            full = maskedNumber,
            compact = "••• " + maskedNumber.takeLast(4),
            style = TextStyle(
                fontFamily = FinMonoFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 20.sp,
                letterSpacing = 2.sp,
            ),
            color = Color.White,
        )
        Spacer(Modifier.height(FinSpacing.lg))
        Row {
            Column(Modifier.weight(1f)) {
                Text(
                    "CARD HOLDER",
                    style = TextStyle(
                        fontFamily = FinMonoFamily,
                        fontSize = 10.sp,
                        letterSpacing = 1.sp,
                    ),
                    color = Color.White.copy(alpha = 0.7f),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    holder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "EXPIRES",
                    style = TextStyle(
                        fontFamily = FinMonoFamily,
                        fontSize = 10.sp,
                        letterSpacing = 1.sp,
                    ),
                    color = Color.White.copy(alpha = 0.7f),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    expires,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White,
                )
            }
        }
    }
}

/**
 * Masked secret that keeps its natural font size: renders [full]
 * ("•••• •••• •••• 1111") when it fits one line, otherwise swaps to the
 * compact [compact] form ("••• 1111"), always keeping the last 4 readable.
 * Never shrinks text, so larger system font scales stay accessible.
 */
@Composable
fun MaskedSecretText(
    full: String,
    compact: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    var candidate by remember(full, compact) { mutableStateOf(full) }
    Text(
        candidate,
        modifier = modifier,
        style = style,
        color = color,
        maxLines = 1,
        softWrap = false,
        onTextLayout = { result ->
            if (result.didOverflowWidth && candidate != compact) {
                candidate = compact
            }
        },
    )
}

/**
 * Single-line text that steps its font size down (1sp at a time, to
 * [minSize]) until it fits its width. Used only for tiny decorative
 * labels (card-art thumbs); secrets use MaskedSecretText instead.
 */
@Composable
fun AutoShrinkText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    minSize: TextUnit = 10.sp,
) {
    val baseSize = style.fontSize
    var size by remember(text, baseSize) { mutableStateOf(baseSize) }
    Text(
        text,
        modifier = modifier,
        style = style.copy(fontSize = size),
        color = color,
        maxLines = 1,
        softWrap = false,
        onTextLayout = { result ->
            if (result.didOverflowWidth && size > minSize) {
                size = (size.value - 1f).coerceAtLeast(minSize.value).sp
            }
        },
    )
}

/** Padding for a full screen's scrollable content column. */
val ScreenContentPadding = PaddingValues(horizontal = FinSpacing.lg)

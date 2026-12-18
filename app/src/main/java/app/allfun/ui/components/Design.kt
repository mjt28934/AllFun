package app.allfun.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.allfun.ui.theme.AllFun
import app.allfun.ui.theme.AllFunType
import app.allfun.ui.theme.LocalAllFunRadii
import app.allfun.ui.theme.LocalReduceMotion
import app.allfun.ui.theme.Motion

/**
 * One button, four shapes. Primary is a solid ink block with a faint top highlight, secondary
 * is a hairline outline on the page, compact is a tonal accent tab for dense rows and text is
 * the bare link-style action. Flat fills rather than gradients and glows keep them printed
 * rather than lit.
 */
enum class AllFunButtonVariant { PRIMARY, SECONDARY, COMPACT, TEXT }

/**
 * The one button. [fullWidth] makes the visible pill fill its slot, which is what "a button
 * across the row" means: a caller's own `fillMaxWidth` or `Modifier.weight` only sizes this
 * composable, and the pill would still hug its label inside it. Paired dialog buttons and
 * single full-width actions must pass [fullWidth]; otherwise they render as small centred
 * pills.
 *
 * [danger] colours the action as destructive without changing its shape or weight. Before
 * this, a "Remove"/"Delete"/"Uninstall" action was drawn exactly like its neutral neighbour,
 * so the safe choice carried no visual preference.
 */
@Composable
fun AllFunButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: AllFunButtonVariant = AllFunButtonVariant.PRIMARY,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    fullWidth: Boolean = false,
    danger: Boolean = false
) {
    val colors = AllFun.colors
    val radii = LocalAllFunRadii.current
    val height = if (variant == AllFunButtonVariant.COMPACT) 36.dp else 46.dp
    val shape = RoundedCornerShape(
        if (variant == AllFunButtonVariant.COMPACT) radii.chip else radii.button
    )
    val fill = if (danger) colors.danger else colors.accent
    // On a filled red button the label is the page colour: dark on the pale dark-theme red,
    // light on the deep light-theme red. The palette test pins that pair at 4.5:1 or better.
    val onFill = if (danger) colors.bg else colors.onAccent
    val outline = if (danger) colors.danger.copy(alpha = 0.60f) else colors.hairline
    val secondaryFill =
        if (danger) colors.danger.copy(alpha = 0.10f) else Color.Transparent
    val compactFill = if (danger) colors.danger.copy(alpha = 0.14f) else colors.accentContainer
    val label = when {
        variant == AllFunButtonVariant.PRIMARY -> onFill
        variant == AllFunButtonVariant.TEXT -> if (danger) colors.danger else colors.accent
        variant == AllFunButtonVariant.COMPACT -> if (danger) colors.danger else colors.accent
        danger -> colors.danger
        else -> colors.textPrimary
    }
    val visual = Modifier
        .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier)
        .heightIn(min = height)
        .then(if (variant == AllFunButtonVariant.COMPACT) Modifier.widthIn(min = 72.dp) else Modifier)
        .clip(shape)
        .then(
            when (variant) {
                // Solid fill and a single hairline of top light: the letterpress look of an
                // inked block, with no drop shadow lifting it off the page.
                AllFunButtonVariant.PRIMARY -> Modifier
                    .background(fill)
                    .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
                AllFunButtonVariant.SECONDARY ->
                    Modifier
                        .background(secondaryFill)
                        .border(1.dp, outline, shape)
                AllFunButtonVariant.COMPACT -> Modifier.background(compactFill)
                AllFunButtonVariant.TEXT -> Modifier
            }
        )
        .clickable(
            enabled = enabled,
            role = Role.Button,
            onClick = onClick
        )
        .padding(
            horizontal = when (variant) {
                AllFunButtonVariant.TEXT -> 6.dp
                AllFunButtonVariant.COMPACT -> 14.dp
                else -> 20.dp
            },
            vertical = 0.dp
        )
        .alpha(if (enabled) 1f else 0.45f)
    val content: @Composable RowScope.() -> Unit = {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = label,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = if (variant == AllFunButtonVariant.COMPACT) {
                MaterialTheme.typography.labelMedium
            } else {
                MaterialTheme.typography.labelLarge
            },
            fontWeight = FontWeight.SemiBold,
            color = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
    // The 48 dp touch target is the outer box; the visible button keeps its own height.
    Box(
        modifier = modifier.minimumInteractiveComponentSize(),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = visual,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            content = content
        )
    }
}

/**
 * A 34 dp filter chip with a padded hit area and softly squared corners. The selected chip
 * is a solid accent fill; unselected chips are an outline on the page, so a row of them
 * reads as a tidy set of index tabs rather than a wall of buttons.
 *
 * [leading] is an optional mark before the label - a colour swatch on the Appearance
 * screen - so a chip can show what it chooses rather than only name it.
 */
@Composable
fun AllFunChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null
) {
    val colors = AllFun.colors
    val radii = LocalAllFunRadii.current
    val shape = RoundedCornerShape(radii.chip)
    Box(
        modifier = modifier.minimumInteractiveComponentSize(),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 34.dp)
                .clip(shape)
                .then(
                    if (selected) Modifier.background(colors.accent)
                    else Modifier.border(1.dp, colors.hairline, shape)
                )
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                leading?.invoke()
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) colors.onAccent else colors.textSecondary,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * A row of choice chips, optionally each carrying a painted dot of its colour. The one
 * picker used wherever a theme colour or tone is chosen (first-run setup and Appearance),
 * so the same decision looks the same in both places.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> SwatchChoiceChips(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    swatch: ((T) -> Color)? = null
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            AllFunChip(
                label = label(option),
                selected = isSelected,
                onClick = { onSelect(option) },
                leading = swatch?.let { colorOf ->
                    { ColorSwatchDot(color = colorOf(option), selected = isSelected) }
                }
            )
        }
    }
}

/**
 * The app's own switch: a hairline track and a squarer thumb that fills with the accent
 * when on, so toggles carry the same printed shapes as the rest of the UI instead of the
 * stock pill. It takes its own toggle semantics when [onCheckedChange] is supplied; pass
 * null when an enclosing row already holds the [Role.Switch] semantics, as the settings
 * rows do, so the control is never announced twice.
 */
@Composable
fun AllFunSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = AllFun.colors
    val spec = tween<Color>(if (LocalReduceMotion.current) 0 else Motion.FAST)
    val trackColor by animateColorAsState(
        targetValue = if (checked) colors.accent else colors.surface2,
        animationSpec = spec,
        label = "switchTrack"
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) colors.accent else colors.hairline,
        animationSpec = spec,
        label = "switchBorder"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) colors.onAccent else colors.textTertiary,
        animationSpec = spec,
        label = "switchThumb"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 24.dp else 4.dp,
        animationSpec = tween(if (LocalReduceMotion.current) 0 else Motion.FAST),
        label = "switchThumbOffset"
    )
    val trackShape = RoundedCornerShape(9.dp)
    val thumbShape = RoundedCornerShape(5.dp)
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .then(
                if (onCheckedChange != null) {
                    Modifier.toggleable(
                        value = checked,
                        enabled = enabled,
                        role = Role.Switch,
                        onValueChange = onCheckedChange
                    )
                } else {
                    Modifier
                }
            )
            .then(if (enabled) Modifier else Modifier.alpha(0.45f)),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            Modifier
                .size(width = 46.dp, height = 26.dp)
                .clip(trackShape)
                .background(trackColor)
                .border(1.dp, borderColor, trackShape)
        )
        Box(
            Modifier
                .padding(start = thumbOffset)
                .size(18.dp)
                .clip(thumbShape)
                .background(thumbColor)
        )
    }
}

/** A small painted dot inside a choice chip: the colour is the mark, the label confirms it. */
@Composable
fun ColorSwatchDot(color: Color, selected: Boolean) {
    val colors = AllFun.colors
    Box(
        modifier = Modifier
            .size(11.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) colors.surface1 else colors.hairline,
                shape = CircleShape
            )
    )
}

/** Search field: 50 dp printed field, lifted surface, accent rim on focus. */
@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    onSearch: (() -> Unit)? = null
) {
    val colors = AllFun.colors
    val radii = LocalAllFunRadii.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(radii.field)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .clip(shape)
            .background(colors.surface1)
            .border(
                width = if (focused) 1.5.dp else 1.dp,
                color = if (focused) colors.accent else colors.hairline,
                shape = shape
            )
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        } else {
            Icon(
                Icons.Outlined.Search,
                contentDescription = null,
                tint = if (focused) colors.accent else colors.textTertiary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.accent),
            interactionSource = interaction,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 12.dp)
                .then(
                    if (focusRequester != null) Modifier.focusRequester(focusRequester)
                    else Modifier
                ),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.textTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    inner()
                }
            }
        )
        if (value.isNotEmpty()) {
            IconButton(onClick = { onValueChange("") }) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = "Clear search",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/** A lifted form field: surface fill, hairline border, accent rim on focus, label above. */
@Composable
fun AllFunTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None
) {
    val colors = AllFun.colors
    val radii = LocalAllFunRadii.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(radii.field)
    Column(modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
            modifier = Modifier.padding(bottom = 6.dp)
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.accent),
            interactionSource = interaction,
            keyboardOptions = keyboardOptions,
            visualTransformation = visualTransformation,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .clip(shape)
                .background(colors.surface1)
                .border(
                    width = if (focused) 1.5.dp else 1.dp,
                    color = if (focused) colors.accent else colors.hairline,
                    shape = shape
                )
                .padding(horizontal = 14.dp, vertical = 13.dp),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty() && placeholder != null) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.textTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    inner()
                }
            }
        )
    }
}

/**
 * Underlined text tabs; used for Installed / Discover / Updates. The selected tab is set in
 * the accent colour with a short accent rule beneath it, the way a printed index marks the
 * open section; the rest sit on the page as plain labels.
 *
 * The row scrolls horizontally and keeps the selected tab in view, so a tab at the end of a
 * five-item set (Installed / Discover / Updates / Repositories / Disabled) is never selected
 * while off-screen. When more labels exist than fit, the trailing edge fades so a half-visible
 * label reads as "there is more to the right" rather than as a truncated word.
 */
@Composable
fun AllFunTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AllFun.colors
    val listState = rememberLazyListState()
    // Bring the active tab into view after a programmatic change (a deep link, a restored
    // screen, or a selection made past the right edge). A tab that is already fully visible
    // is left where it is: calling scrollToItem on every selection would left-align the row
    // under the user's finger on each tap.
    LaunchedEffect(selectedIndex) {
        if (selectedIndex !in labels.indices) return@LaunchedEffect
        val visible = listState.layoutInfo.visibleItemsInfo
        val target = visible.firstOrNull { it.index == selectedIndex }
        val fullyVisible = target != null &&
            target.offset >= listState.layoutInfo.viewportStartOffset &&
            target.offset + target.size <= listState.layoutInfo.viewportEndOffset
        if (!fullyVisible && !listState.isScrollInProgress) {
            listState.animateScrollToItem(selectedIndex)
        }
    }
    val canScrollForward by remember {
        derivedStateOf { listState.canScrollForward }
    }
    val edgeAlpha by animateFloatAsState(
        targetValue = if (canScrollForward) 1f else 0f,
        animationSpec = tween(if (LocalReduceMotion.current) 0 else Motion.FAST),
        label = "tabsEdge"
    )
    // Painted over the row instead of as a sibling box: a sibling's fillMaxHeight() would
    // resolve against the enclosing column's remaining space and smear the gradient down the
    // whole screen, and drawing on the row itself keeps it exactly as tall as the tabs.
    val fade = if (edgeAlpha > 0f) {
        Brush.horizontalGradient(
            listOf(Color.Transparent, colors.bg.copy(alpha = edgeAlpha))
        )
    } else {
        null
    }
    LazyRow(
        state = listState,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (fade == null) Modifier else Modifier.drawWithContent {
                    drawContent()
                    val fadeWidth = FADE_WIDTH.toPx()
                    drawRect(
                        brush = fade,
                        topLeft = Offset(size.width - fadeWidth, 0f),
                        size = Size(fadeWidth, size.height)
                    )
                }
            ),
        // 18 dp between labels: five counted tabs still fit one row at phone widths, and
        // the rules under the selected one never crowd its neighbour.
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        items(labels.size) { index ->
            val label = labels[index]
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(role = Role.Tab, onClick = { onSelect(index) }),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(top = 10.dp, bottom = 8.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) colors.accent else colors.textSecondary,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .height(2.dp)
                            .width(if (selected) 22.dp else 0.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(colors.accent)
                    )
                }
            }
        }
    }
}

/** Width of the trailing "there is more to the right" fade. */
private val FADE_WIDTH = 28.dp

/**
 * Section label: a short accent rule followed by small tracked caps in the quiet
 * secondary ink. The rule is the app's printer's mark for "a section starts here", so it
 * lives in the one composable every section label goes through rather than being redrawn
 * by each caller.
 */
@Composable
fun Overline(text: String, modifier: Modifier = Modifier) {
    val colors = AllFun.colors
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .width(12.dp)
                .height(2.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(colors.accent)
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = text.uppercase(),
            style = AllFunType.overline,
            color = colors.textSecondary
        )
    }
}

/**
 * Screen header: optional eyebrow, serif title, one meta line, and a short action row on
 * the right. Three 48 dp actions is the most a 360 dp screen can hold before the title and
 * meta start ellipsizing; anything beyond that belongs in an overflow menu.
 * The shell adds the status-bar inset; this adds the rhythm below it.
 */
@Composable
fun AppTopBar(
    title: String,
    modifier: Modifier = Modifier,
    meta: String? = null,
    /** Small caps above the title, e.g. "YOUR SHELF". Rendered as passed. */
    eyebrow: String? = null,
    onBack: (() -> Unit)? = null,
    /** True once the screen has scrolled: the title drops from 36 sp to 20 sp. */
    collapsed: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val colors = AllFun.colors
    // A flat page header: no wash or glow behind the title. The serif title, the small
    // accent eyebrow above it and the open space below carry the header on their own.
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (collapsed) 56.dp else 0.dp)
            .padding(
                start = if (onBack != null) 4.dp else 20.dp,
                end = 8.dp,
                top = if (collapsed) 6.dp else 16.dp,
                bottom = if (collapsed) 4.dp else 8.dp
            )
    ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            tint = colors.textPrimary
                        )
                    }
                }
                Column(Modifier.weight(1f)) {
                    if (!eyebrow.isNullOrBlank() && !collapsed) {
                        Text(
                            text = eyebrow,
                            style = AllFunType.eyebrow,
                            color = colors.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    Text(
                        text = title,
                        style = when {
                            collapsed -> MaterialTheme.typography.titleLarge
                            onBack != null -> MaterialTheme.typography.headlineMedium
                            else -> MaterialTheme.typography.displaySmall
                        },
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!meta.isNullOrBlank() && !collapsed) {
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = meta,
                            style = AllFunType.mono,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions
                )
            }
    }
}

@Composable
fun TopBarAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    tint: Color = AllFun.colors.textSecondary,
    enabled: Boolean = true
) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier
                .size(23.dp)
                .alpha(if (enabled) 1f else 0.4f)
        )
    }
}

/** A grouped list on surface2 with 1 dp hairlines inset from the start. */
@Composable
fun SettingsGroup(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = AllFun.colors
    val radii = LocalAllFunRadii.current
    Column(modifier = modifier.fillMaxWidth()) {
        if (title != null) {
            Overline(
                text = title,
                modifier = Modifier.padding(start = 20.dp, top = 24.dp, bottom = 8.dp)
            )
        }
        val shape = RoundedCornerShape(radii.group)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(shape)
                .background(colors.surface1)
                .border(1.dp, colors.hairline.copy(alpha = 0.9f), shape),
            content = content
        )
    }
}

@Composable
fun SettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    divider: Boolean = true,
    onClick: (() -> Unit)? = null
) {
    val colors = AllFun.colors
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .heightIn(min = 58.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (!value.isNullOrBlank()) {
                Spacer(Modifier.width(12.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    maxLines = 1,
                    // A long value ("Vertical scroll", a version) must not clip mid-glyph
                    // when a large font scale squeezes the title column.
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = colors.textTertiary,
                modifier = Modifier.size(18.dp)
            )
        }
        if (divider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp),
                thickness = 1.dp,
                color = colors.hairline.copy(alpha = 0.7f)
            )
        }
    }
}

/**
 * The shared bottom sheet: one surface tone, one rim radius, one drag handle and one scrim.
 *
 * [title] is optional because a sheet that draws its own header (an avatar, a name and a
 * close button, as the extension details sheet does) must not also get a second heading
 * above it. Passing `null` keeps the chrome identical while leaving the header to the caller.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllFunSheet(
    onDismiss: () -> Unit,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = AllFun.colors
    val radii = LocalAllFunRadii.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface3,
        contentColor = colors.textPrimary,
        scrimColor = Color.Black.copy(alpha = 0.50f),
        shape = RoundedCornerShape(topStart = radii.sheet, topEnd = radii.sheet),
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 8.dp, bottom = 4.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.outlineStrong.copy(alpha = 0.7f))
            )
        }
    ) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            if (title != null) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }
            content()
            Spacer(Modifier.height(24.dp))
        }
    }
}

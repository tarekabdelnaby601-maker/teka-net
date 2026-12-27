package com.tarek.tekanet.ui.components

import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material3.TextButton
import com.tarek.tekanet.ui.theme.LocalPalette
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tarek.tekanet.R
import com.tarek.tekanet.core.Formatters
import com.tarek.tekanet.ui.theme.Azure
import com.tarek.tekanet.ui.theme.Hairline
import com.tarek.tekanet.ui.theme.InkCardBottom
import com.tarek.tekanet.ui.theme.InkCardMid
import com.tarek.tekanet.ui.theme.InkCardSmallBottom
import com.tarek.tekanet.ui.theme.InkCardSmallTop
import com.tarek.tekanet.ui.theme.InkCardTop
import com.tarek.tekanet.ui.theme.LocalDarkTheme
import com.tarek.tekanet.ui.theme.Mint
import com.tarek.tekanet.ui.theme.MintBright
import com.tarek.tekanet.ui.theme.MintDeep
import com.tarek.tekanet.ui.theme.StatusOffline
import com.tarek.tekanet.ui.theme.StatusOnline

/** Standard page frame: glows behind everything, optional back arrow, title, body. */
/**
 * Asks for POST_NOTIFICATIONS on Android 13 and later, once per install.
 *
 * Every notice this app shows - quota stages, a blocked app, the parent's alerts, the
 * weekly report - goes through notify(), which silently returns when the
 * permission was never granted. On 33+ it is denied by default, so without this the whole
 * notification side of the product is dead on a fresh phone.
 */
@Composable
fun AskForNotificationPermission(
    onOpen: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    if (android.os.Build.VERSION.SDK_INT < 33) return
    val context = androidx.compose.ui.platform.LocalContext.current
    var asked by remember { mutableStateOf(false) }
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { onClose() }
    // Asked once per install, not once per visit: this ran on every arrival at the child
    // home, so a person who said no was asked again on every visit until Android stopped
    // showing the dialog at all - and the answer could never change on its own.
    val askPrefs = remember {
        context.getSharedPreferences("notification-ask", android.content.Context.MODE_PRIVATE)
    }
    LaunchedEffect(Unit) {
        if (asked) return@LaunchedEffect
        asked = true
        if (askPrefs.getBoolean("asked", false)) return@LaunchedEffect
        askPrefs.edit().putBoolean("asked", true).apply()
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.POST_NOTIFICATIONS,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!granted) {
            // The dialog pauses the activity, and the parent's re-lock fires on pause: the
            // graph popped to the code screen while the dialog was still up, so the parent
            // typed the code, saw the dashboard, got the dialog, and landed back on the
            // code. The caller raises its own hold for the dialog, separate from the file
            // picker's, and the app locks again as soon as it resumes.
            onOpen()
            launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

/** Tabs a host screen puts under the header of the screen it shows. */
val LocalHeaderTabs = androidx.compose.runtime.staticCompositionLocalOf<(@Composable () -> Unit)?> { null }

@Composable
fun ScreenScaffold(
    title: String?,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    /**
     * False when the screen scrolls itself, for a list of a hundred rows that must only
     * compose what is on screen. A LazyColumn inside this scaffold's own scroll would be
     * measured with no height limit, which is why the choice lives here.
     */
    scrollable: Boolean = true,
    /** Chrome pinned under the scrolling area: the app's one bottom bar lives here. */
    bottomBar: (@Composable () -> Unit)? = null,
    /** Present: pulling down from the top re-reads the screen. */
    onRefresh: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val refresh by androidx.compose.runtime.rememberUpdatedState(onRefresh)
    var pulled by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var refreshing by remember { mutableStateOf(false) }
    val threshold = with(androidx.compose.ui.platform.LocalDensity.current) { 90.dp.toPx() }
    androidx.compose.runtime.LaunchedEffect(refreshing) {
        if (refreshing) {
            kotlinx.coroutines.delay(1200)
            refreshing = false
        }
    }
    val pull = remember(threshold) {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: androidx.compose.ui.input.nestedscroll.NestedScrollSource,
            ): Offset {
                if (source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.Drag) {
                    pulled = if (available.y > 0f) pulled + available.y else 0f
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(
                available: androidx.compose.ui.unit.Velocity,
            ): androidx.compose.ui.unit.Velocity {
                if (pulled > threshold && !refreshing) {
                    refresh?.let {
                        refreshing = true
                        it()
                    }
                }
                pulled = 0f
                return androidx.compose.ui.unit.Velocity.Zero
            }
        }
    }
    val reduceMotion = rememberReduceMotion()
    val stagger = remember { CardStaggerState() }
    val dark = LocalDarkTheme.current

    CompositionLocalProvider(
        LocalReduceMotion provides reduceMotion,
        LocalCardStagger provides stagger,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .drawBehind { drawScreenGlow(dark) },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    var showHelp by remember { mutableStateOf(false) }
                    if (title == null && onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                        }
                    }
                    if (title != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.common_back),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                        BrandMark()
                        Spacer(Modifier.width(8.dp))
                        Text(
                            modifier = Modifier.weight(1f),
                            text = title,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontSize = 18.sp,
                                lineHeight = 26.sp,
                                fontWeight = FontWeight.ExtraBold,
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        if (onRefresh != null) {
                            IconButton(onClick = {
                                if (!refreshing) {
                                    refreshing = true
                                    refresh?.invoke()
                                }
                            }) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = stringResource(R.string.top_refresh),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        // Light or dark, from any screen.
                        val context = androidx.compose.ui.platform.LocalContext.current
                        val dark = com.tarek.tekanet.ui.theme.ThemeChoice.dark
                            ?: androidx.compose.foundation.isSystemInDarkTheme()
                        TextButton(onClick = { com.tarek.tekanet.ui.theme.ThemeChoice.set(context, !dark) }) {
                            Text(if (dark) "☀" else "☾", style = MaterialTheme.typography.titleLarge)
                        }
                        if (subtitle != null) {
                            TextButton(onClick = { showHelp = !showHelp }) {
                                Text("؟", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        }
                    }
                    if (subtitle != null && (showHelp || title == null)) {
                        Text(
                            text = subtitle,
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                LocalHeaderTabs.current?.invoke()
                // Outside the scrolling column, so it stays put on every child sub-screen.
                if (PreviewFlag.on && onBack != null) {
                    androidx.compose.runtime.LaunchedEffect(PreviewFlag.leaving) {
                        if (PreviewFlag.leaving) onBack()
                    }
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        NoticeCard(text = stringResource(R.string.preview_strip), tone = NoticeTone.Info)
                        TextButton(onClick = { PreviewFlag.leaving = true }) {
                            Text(stringResource(R.string.preview_back))
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))

                if (onRefresh != null && (refreshing || pulled > threshold / 3)) {
                    androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .then(if (onRefresh != null) Modifier.nestedScroll(pull) else Modifier)
                        .padding(horizontal = 16.dp)
                        .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    content()
                }

                if (bottomBar != null) {
                    bottomBar()
                }
            }
        }
    }
}

private fun DrawScope.drawScreenGlow(dark: Boolean) {
    if (!dark) return
    drawRect(
        Brush.radialGradient(
            colors = listOf(Mint.copy(alpha = 0.20f), Color.Transparent),
            center = Offset(size.width * 0.78f, size.height * 0.02f),
            radius = size.width * 1.15f,
        ),
    )
    drawRect(
        Brush.radialGradient(
            colors = listOf(Azure.copy(alpha = 0.14f), Color.Transparent),
            center = Offset(size.width * 0.05f, size.height * 0.98f),
            radius = size.width * 0.95f,
        ),
    )
}

/** Paints the card gradient, its top highlight and its bottom teal glow. */
private fun DrawScope.drawCardSurface(dark: Boolean, small: Boolean) {
    if (!dark) {
        drawRect(Color.White)
        return
    }
    val colors = if (small) {
        listOf(InkCardSmallTop, InkCardSmallBottom)
    } else {
        listOf(InkCardTop, InkCardMid, InkCardBottom)
    }
    drawRect(
        Brush.linearGradient(
            colors = colors,
            start = Offset(0f, 0f),
            end = Offset(size.width * 0.35f, size.height),
        ),
    )
    drawRect(
        Brush.verticalGradient(
            colors = listOf(Color.White.copy(alpha = 0.03f), Color.Transparent),
            startY = 0f,
            endY = size.height * 0.30f,
        ),
    )
    drawRect(
        Brush.radialGradient(
            colors = listOf(Mint.copy(alpha = 0.10f), Color.Transparent),
            center = Offset(size.width / 2f, size.height),
            radius = size.height * 0.85f,
        ),
    )
}

@Composable
fun SectionCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val dark = LocalDarkTheme.current
    val stagger = LocalCardStagger.current
    val index = remember { stagger?.take() ?: 0 }
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .cardEntrance(index)
            .shadow(if (dark) 0.dp else 2.dp, shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, if (dark) Hairline else MaterialTheme.colorScheme.outlineVariant, shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        content()
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = MaterialTheme.shapes.medium

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .pressScale(interaction)
            .clip(shape)
            .background(
                if (enabled && !loading) MaterialTheme.colorScheme.primary
                else LocalPalette.current.sunken,
            )
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = enabled && !loading,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled && !loading) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = MaterialTheme.shapes.medium
    val dark = LocalDarkTheme.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .pressScale(interaction)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

enum class NoticeTone { Info, Warning, Error }

@Composable
fun NoticeCard(text: String, tone: NoticeTone = NoticeTone.Info, modifier: Modifier = Modifier) {
    val background = when (tone) {
        NoticeTone.Info -> MaterialTheme.colorScheme.surfaceVariant
        NoticeTone.Warning -> MaterialTheme.colorScheme.tertiaryContainer
        NoticeTone.Error -> MaterialTheme.colorScheme.errorContainer
    }
    val foreground = when (tone) {
        NoticeTone.Info -> MaterialTheme.colorScheme.onSurfaceVariant
        NoticeTone.Warning -> MaterialTheme.colorScheme.onTertiaryContainer
        NoticeTone.Error -> MaterialTheme.colorScheme.onErrorContainer
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(background)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(text = text, style = MaterialTheme.typography.bodyMedium, color = foreground)
    }
}

/** Online dot: the glow breathes, the dot itself never does. */
@Composable
fun StatusDot(online: Boolean, modifier: Modifier = Modifier) {
    val reduce = LocalReduceMotion.current
    val transition = rememberInfiniteTransition(label = "dot")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "dotPulse",
    )
    val glow = when {
        reduce -> if (online) 0.6f else 0.2f
        online -> pulse
        else -> 0.2f
    }
    val color = if (online) StatusOnline else StatusOffline

    Canvas(modifier = modifier.size(14.dp)) {
        drawCircle(color = color.copy(alpha = glow * 0.35f), radius = size.minDimension / 2f)
        drawCircle(color = color, radius = size.minDimension / 5f)
    }
}

@Composable
fun CodeDisplay(code: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(
                Brush.linearGradient(
                    colors = listOf(Mint.copy(alpha = 0.16f), MintDeep.copy(alpha = 0.08f)),
                ),
            )
            .border(1.dp, Hairline, MaterialTheme.shapes.large)
            .padding(vertical = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = Formatters.groupedCode(code),
            // Forced LTR: "123 456" inside an RTL paragraph would otherwise render as
            // "456 123", because the space between the two digit runs takes RTL direction.
            style = MaterialTheme.typography.displaySmall.copy(
                letterSpacing = 4.sp,
                textDirection = TextDirection.Ltr,
            ),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun RoleChip(label: String, highlighted: Boolean, modifier: Modifier = Modifier) {
    val background = if (highlighted) {
        Mint.copy(alpha = 0.16f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val foreground = if (highlighted) Mint else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(background)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    ) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = foreground)
    }
}

@Composable
fun KeyValueRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * The shape of something that is still loading.
 *
 * A quiet block where the number will be, not a spinner: the page keeps its layout, so
 * nothing jumps when the value lands, and nothing here animates or ticks.
 */
@Composable
fun SkeletonBlock(
    height: Dp,
    modifier: Modifier = Modifier,
    widthFraction: Float = 1f,
    small: Boolean = false,
) {
    Box(
        modifier = modifier
            .fillMaxWidth(widthFraction)
            .height(height)
            .clip(if (small) MaterialTheme.shapes.small else MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
    )
}

@Composable
fun LoadingScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun DividerLine(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
}

/** A labelled switch row. */
@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        TekaSwitch(checked, onCheckedChange, enabled)
    }
}

/** The 50x28 pill switch with a 22dp knob. */
@Composable
private fun TekaSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, enabled: Boolean) {
    val colors = MaterialTheme.colorScheme
    val shift by androidx.compose.animation.core.animateDpAsState(if (checked) 22.dp else 0.dp, label = "knob")
    Box(
        modifier = Modifier
            .padding(start = 8.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .size(width = 50.dp, height = 28.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(if (checked) colors.primary else colors.outlineVariant)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = androidx.compose.ui.semantics.Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .offset(x = shift)
                .size(22.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(androidx.compose.ui.graphics.Color.White),
        )
    }
}

/** Plus / minus control for a number, with the value in the middle. */
@Composable
fun NumberStepper(
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    step: Int = 15,
    min: Int = 0,
    max: Int = 24 * 60,
    label: String = "",
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (label.isNotBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
        OutlinedButton(
            onClick = { onValueChange((value - step).coerceAtLeast(min)) },
            modifier = Modifier.size(44.dp),
            contentPadding = PaddingValues(0.dp),
        ) { Text("−") }
        // The number can be typed, not only stepped: a 200 GB quota is 200 taps
        // otherwise, and a stepper that only moves in 1000 MB jumps cannot express a
        // figure the parent already knows.
        // The field keeps its own text while it has the caret, and takes the real value
        // whenever it does not. Re-keying it on every change (remember(value)) rewrote
        // what the person was typing and moved the cursor under them.
        var draft by remember { mutableStateOf(value.toString()) }
        var focused by remember { mutableStateOf(false) }
        LaunchedEffect(value, focused) {
            if (!focused) draft = value.toString()
        }
        OutlinedTextField(
            value = draft,
            onValueChange = { text ->
                val digits = text.filter(Char::isDigit).take(9)
                draft = digits
                digits.toIntOrNull()?.let { typed ->
                    val clamped = typed.coerceIn(min, max)
                    // Out of range, the field snapped to the limit as well: it used to keep
                    // the number that was typed while the value was clamped, so what the
                    // parent read was not what would be saved.
                    if (clamped != typed) draft = clamped.toString()
                    onValueChange(clamped)
                }
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center),
            modifier = Modifier
                // Wide enough for a six-digit quota (500000) at this text size.
                .width(120.dp)
                .padding(horizontal = 8.dp)
                .onFocusChanged { focused = it.isFocused },
        )
        OutlinedButton(
            onClick = { onValueChange((value + step).coerceAtMost(max)) },
            modifier = Modifier.size(44.dp),
            contentPadding = PaddingValues(0.dp),
        ) { Text("+") }
    }
}

/** The big card's colour: calm, orange from 80% of the quota, red once it is used up. */
fun heroBrush(used: Long, total: Long): androidx.compose.ui.graphics.Brush {
    val fraction = if (total > 0L) used.toDouble() / total else 0.0
    val colors = when {
        fraction >= 1.0 -> listOf(0xFFA3201D, 0xFF6E1210)
        fraction >= 0.8 -> listOf(0xFF8A4B00, 0xFFB45F06)
        else -> listOf(0xFF0E5F52, 0xFF1546B0)
    }.map { androidx.compose.ui.graphics.Color(it) }
    return androidx.compose.ui.graphics.Brush.linearGradient(colors)
}

/** A hero card's surface: the state gradient and a soft glow in its top corner. */
fun Modifier.heroSurface(used: Long, total: Long): Modifier = this
    .clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
    .background(heroBrush(used, total))
    .drawBehind {
        drawRect(
            Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.18f), Color.Transparent),
                center = Offset(size.width * 0.85f, 0f),
                radius = size.width * 0.7f,
            ),
        )
    }

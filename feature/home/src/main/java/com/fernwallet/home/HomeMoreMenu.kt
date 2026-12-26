package com.fernwallet.home

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.material3.Icon
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import com.fernwallet.design.system.appearance.controlBorder
import com.fernwallet.design.system.motion.pressScale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.fernwallet.design.system.appearance.contentColor
import com.fernwallet.design.system.motion.FernHaptics
import com.fernwallet.design.system.motion.FernMotion
import com.fernwallet.design.system.motion.MotionPreferences
import kotlinx.coroutines.delay
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.fernwallet.base.legacy.Theme
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.get
import com.fernwallet.domain.RootScreen
import com.fernwallet.legacy.fernWalletCtx
import com.fernwallet.legacy.utils.clickableNoIndication
import com.fernwallet.legacy.utils.lerp
import com.fernwallet.legacy.utils.navigationBarInset
import com.fernwallet.legacy.utils.rememberInteractionSource
import com.fernwallet.legacy.utils.rememberSwipeListenerState
import com.fernwallet.legacy.utils.statusBarInset
import com.fernwallet.legacy.utils.toDensityPx
import com.fernwallet.legacy.utils.verticalSwipeListener
import com.fernwallet.navigation.BudgetScreen
import com.fernwallet.navigation.CategoriesScreen
import com.fernwallet.navigation.FernPreview
import com.fernwallet.navigation.LoansScreen
import com.fernwallet.navigation.PlannedPaymentsScreen
import com.fernwallet.navigation.ReportScreen
import com.fernwallet.navigation.SearchScreen
import com.fernwallet.navigation.SettingsScreen
import com.fernwallet.navigation.SupportScreen
import com.fernwallet.navigation.navigation
import com.fernwallet.ui.R
import com.fernwallet.wallet.ui.theme.components.BufferBattery
import com.fernwallet.wallet.ui.theme.components.FernIcon
import com.fernwallet.wallet.ui.theme.modal.AddModalBackHandling
import com.fernwallet.wallet.ui.theme.wallet.AmountCurrencyB1
import java.util.UUID
import kotlin.math.roundToInt
import androidx.compose.ui.semantics.Role

private const val SWIPE_UP_THRESHOLD_CLOSE_MORE_MENU = 300

@Composable
fun BoxWithConstraintsScope.MoreMenu(
    expanded: Boolean,

    balance: Double,
    buffer: Double,
    currency: String,
    theme: Theme,

    setExpanded: (Boolean) -> Unit,
    onSwitchTheme: () -> Unit,
    onBufferClick: () -> Unit,
    onCurrencyClick: () -> Unit,
    modifier: Modifier = Modifier,
    // Left to spend is balance minus the goal, and the battery's fill is their ratio: both give the balance away.
    hideBalance: Boolean = false,
    plannedDue: Int = 0,
    topCategory: TopCategory? = null,
    supportCards: SupportCardsUi = SupportCardsUi.Hidden,
    onDismissHelpCard: () -> Unit = {},
    onDismissSupportCard: () -> Unit = {},
    celebrateGoal: Boolean = false,
    onGoalCelebrated: () -> Unit = {},
    // False on tabs the hub doesn't belong to: the chevron fades out and takes no input.
    available: Boolean = true,
) {
    val fernContext = fernWalletCtx()

    // Follows the finger while the chevron is dragged, springs otherwise; read only in
    // layout/draw lambdas, so the reveal never recomposes the menu per frame.
    val scope = rememberCoroutineScope()
    val hub = remember { HubExpansion(if (expanded) 1f else 0f, scope) }
    LaunchedEffect(expanded) {
        if (!hub.dragging && hub.target != expanded) hub.settle(expanded)
    }
    val percentExpanded = hub.progressState
    val onScreen by remember { derivedStateOf { percentExpanded.value > 0.01f } }
    // The tile wave greets an opening; a menu that is already open (restored, screenshots) just shows.
    val startedOpen = remember { expanded }

    val buttonSizePx = 40.dp.toDensityPx()
    val touchPaddingPx = HubTouchPadding.toDensityPx()

    val xBase = fernContext.screenWidth - 24.dp.toDensityPx()
    val yBaseCollapsed = 20.dp.toDensityPx() + statusBarInset()
    val yBaseExpanded = fernContext.screenHeight - 48.dp.toDensityPx() - navigationBarInset()

    // Background
    val colorMedium = UI.colors.medium
    if (onScreen) {
        Canvas(
            modifier = modifier
                .fillMaxSize()
                .clickableNoIndication(rememberInteractionSource()) {
                    // do nothing
                }
                .zIndex(500f)
        ) {
            val radiusCollapsed = buttonSizePx / 2f
            val radiusExpanded = fernContext.screenHeight * 1.5f
            val progress = percentExpanded.value
            val radius = lerp(radiusCollapsed, radiusExpanded, progress)

            val yBackground = lerp(
                start = yBaseCollapsed + radius,
                end = yBaseExpanded,
                fraction = progress
            )

            drawCircle(
                color = colorMedium,
                center = Offset(
                    x = xBase - buttonSizePx / 2f,
                    y = yBackground
                ),
                radius = radius
            )
        }
    }

    if (onScreen) {
        Column(
            modifier = modifier
                .statusBarsPadding()
                .navigationBarsPadding()
                .fillMaxSize()
                .graphicsLayer { alpha = percentExpanded.value.coerceIn(0f, 1f) }
                .verticalScroll(rememberScrollState())
                .zIndex(510f)
                .verticalSwipeListener(
                    sensitivity = SWIPE_UP_THRESHOLD_CLOSE_MORE_MENU,
                    state = rememberSwipeListenerState(),
                    onSwipeUp = {
                        setExpanded(false)
                    }
                )
        ) {
            val modalId = remember {
                UUID.randomUUID()
            }

            AddModalBackHandling(
                modalId = modalId,
                visible = expanded
            ) {
                setExpanded(false)
            }

            Content(
                theme = theme,
                onSwitchTheme = onSwitchTheme,
                balance = balance,
                buffer = buffer,
                currency = currency,
                hideBalance = hideBalance,
                onBufferClick = onBufferClick,
                onCurrencyClick = onCurrencyClick,
                plannedDue = plannedDue,
                topCategory = topCategory,
                supportCards = supportCards,
                onDismissHelpCard = onDismissHelpCard,
                onDismissSupportCard = onDismissSupportCard,
                celebrateGoal = celebrateGoal,
                onGoalCelebrated = onGoalCelebrated,
                tileWave = !startedOpen,
            )
        }
    }

    val view = LocalView.current
    val travelPx = (yBaseExpanded - buttonSizePx - yBaseCollapsed).coerceAtLeast(1f)
    val shown by animateFloatAsState(
        targetValue = if (available) 1f else 0f,
        animationSpec = FernMotion.standard(FernMotion.Duration.Short),
        label = "hub_button_visibility",
    )
    QuickAccessHubToggleButton(
        modifier = Modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val yButton = lerp(
                    start = yBaseCollapsed,
                    end = yBaseExpanded - buttonSizePx,
                    fraction = percentExpanded.value
                )

                layout(placeable.width, placeable.height) {
                    // Once faded out it isn't placed, so whatever is underneath gets the touches.
                    if (available || shown > 0f) {
                        placeable.placeWithLayer(
                            x = xBase.roundToInt() - buttonSizePx.roundToInt() - touchPaddingPx.roundToInt(),
                            y = yButton.roundToInt() - touchPaddingPx.roundToInt(),
                        ) {
                            alpha = shown
                            val scale = lerp(HiddenScale, 1f, shown)
                            scaleX = scale
                            scaleY = scale
                        }
                    }
                }
            }
            // Above the tab content (zIndex 1): the Home root used to take every touch here.
            .zIndex(if (expanded || hub.dragging) 520f else QuickAccessHubToggleButtonZIndex)
            .testTag("home_more_menu_arrow"),
        expanded = expanded,
        enabled = available,
        progress = { percentExpanded.value },
        onDragStart = { hub.grab() },
        onDrag = { delta -> hub.drag(delta, travelPx) },
        onDragEnd = { velocity ->
            val target = hub.release(velocity, travelPx)
            hub.settle(target, velocity / travelPx) { FernHaptics.tick(view) }
            if (target != expanded) setExpanded(target)
        },
    ) {
        FernHaptics.tick(view)
        setExpanded(!expanded)
    }
}

/**
 * A tap toggles the hub; dragging moves the chevron and settles it on release.
 */
@Suppress("LongParameterList")
@Composable
private fun QuickAccessHubToggleButton(
    expanded: Boolean,
    enabled: Boolean,
    progress: () -> Float,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: (velocity: Float) -> Unit,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interactionSource = rememberInteractionSource()
    val medium = UI.colors.medium
    val pure = UI.colors.pure
    val label = stringResource(if (expanded) R.string.close else R.string.quick_access)
    Box(
        modifier = modifier
            .draggable(
                state = rememberDraggableState(onDrag),
                orientation = Orientation.Vertical,
                enabled = enabled,
                interactionSource = interactionSource,
                onDragStarted = { onDragStart() },
                onDragStopped = { velocity -> onDragEnd(velocity) },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClickLabel = label,
                onClick = onClick,
            )
            .semantics { contentDescription = label }
            .padding(HubTouchPadding),
    ) {
        Icon(
            modifier = Modifier
                .pressScale(interactionSource)
                .clip(CircleShape)
                .drawBehind { drawCircle(lerpColor(medium, pure, progress())) }
                .graphicsLayer { rotationZ = HubOpenRotation * progress() }
                .padding(8.dp),
            painter = painterResource(R.drawable.ic_expandarrow),
            contentDescription = null,
            tint = UI.colors.pureInverse,
        )
    }
}

/**
 * Expansion of the Quick-access hub, 0 = closed, 1 = open. Written directly while the chevron is
 * dragged; otherwise a critically damped spring that starts from the value and velocity on
 * screen, so a tap or drag mid-animation reverses it without a jump.
 */
@Stable
private class HubExpansion(initial: Float, private val scope: CoroutineScope) {
    val progressState = mutableFloatStateOf(initial)
    var dragging by mutableStateOf(false)
        private set

    /** Where the running (or last) settle goes. */
    var target: Boolean? = null
        private set
    private var job: Job? = null

    fun grab() {
        dragging = true
        job?.cancel()
        target = null
    }

    fun drag(deltaPx: Float, rangePx: Float) {
        progressState.floatValue = (progressState.floatValue + deltaPx / rangePx).coerceIn(0f, 1f)
    }

    /** @return whether the hub should end open, judged from where the fling would land. */
    fun release(velocityPx: Float, rangePx: Float): Boolean {
        dragging = false
        return progressState.floatValue + FernMotion.projectedDistance(velocityPx) / rangePx >= HalfOpen
    }

    fun settle(open: Boolean, velocity: Float = 0f, onSettled: () -> Unit = {}) {
        job?.cancel()
        target = open
        job = scope.launch {
            animate(
                initialValue = progressState.floatValue,
                targetValue = if (open) 1f else 0f,
                initialVelocity = velocity,
                animationSpec = FernMotion.Springs.surface(),
            ) { value, _ -> progressState.floatValue = value.coerceIn(0f, 1f) }
            onSettled()
        }
    }
}

private const val HalfOpen = 0.5f
private const val HiddenScale = 0.8f
private const val HubOpenRotation = -180f
private const val QuickAccessHubToggleButtonZIndex = 2f
private val HubTouchPadding = 4.dp

@Suppress("LongParameterList")
@Composable
private fun ColumnScope.Content(
    balance: Double,
    buffer: Double,
    currency: String,
    hideBalance: Boolean,
    theme: Theme,

    onSwitchTheme: () -> Unit,
    onBufferClick: () -> Unit,
    onCurrencyClick: () -> Unit,
    plannedDue: Int,
    topCategory: TopCategory?,
    supportCards: SupportCardsUi,
    onDismissHelpCard: () -> Unit,
    onDismissSupportCard: () -> Unit,
    celebrateGoal: Boolean,
    onGoalCelebrated: () -> Unit,
    tileWave: Boolean,
) {
    Spacer(Modifier.height(24.dp))

    val nav = navigation()
    SearchButton {
        nav.navigateTo(
            screen = SearchScreen
        )
    }

    Spacer(Modifier.height(16.dp))

    QuickAccess(
        theme = theme,
        onSwitchTheme = onSwitchTheme,
        plannedDue = plannedDue,
        tileWave = tileWave,
    )

    Spacer(Modifier.height(40.dp))

    Buffer(
        buffer = buffer,
        currency = currency,
        balance = balance,
        hideBalance = hideBalance,
        onBufferClick = onBufferClick,
        celebrate = celebrateGoal,
        onCelebrated = onGoalCelebrated,
        animateIn = tileWave,
    )

    Spacer(Modifier.height(16.dp))

    // Each card carries its own 12dp gap below it, so a hidden card leaves no empty space.
    SupportCards(
        ui = supportCards,
        onDismissHelp = onDismissHelpCard,
        onDismissSupport = onDismissSupportCard,
    )

    if (topCategory != null) {
        MonthlyTopCategoryInsightCard(topCategory)
    }

    Spacer(Modifier.weight(1f))
}

@Composable
private fun SearchButton(
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(UI.shapes.rFull)
            .background(UI.colors.pure)
            .border(1.dp, FernTheme.palette.controlBorder(), UI.shapes.rFull)
            .clickable {
                onClick()
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(12.dp))

        FernIcon(icon = R.drawable.ic_search)

        Spacer(Modifier.width(12.dp))

        Text(
            modifier = Modifier.padding(
                vertical = 12.dp,
            ),
            text = stringResource(R.string.search_transactions),
            style = UI.typo.b2.style(
                fontWeight = FontWeight.SemiBold,
                color = UI.colors.pureInverse
            )
        )

        Spacer(Modifier.width(16.dp))
    }
}

// Shortcut to the in-app Support My Work screen, the same one Settings → Help & Support opens.
@Composable
internal fun SupportMyWork() {
    val nav = navigation()
    LinkCard(
        content = LinkCardData(
            icon = R.drawable.ic_chrome_support_heart,
            iconTint = SupportHeart,
            title = stringResource(R.string.support_my_work),
            subtitle = stringResource(R.string.support_my_work_home_description),
            subtitleColor = UI.colors.gray,
            trailingIcon = null,
            pulseIcon = true,
        ),
        modifier = Modifier.testTag(SupportCardTag),
    ) {
        nav.navigateTo(SupportScreen)
    }
}

// A tappable row card of the more menu; the open-source and support cards share it.
@Immutable
private data class LinkCardData(
    @DrawableRes val icon: Int,
    val iconTint: Color,
    val title: String,
    val subtitle: String,
    val subtitleColor: Color,
    /** e.g. an "opens" arrow for a card that leaves the app; null for none. */
    @DrawableRes val trailingIcon: Int?,
    /** One gentle beat each time the card appears. */
    val pulseIcon: Boolean,
)

@Composable
private fun LinkCard(
    content: LinkCardData,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interactionSource = rememberInteractionSource()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .pressScale(interactionSource)
            .clip(UI.shapes.r4)
            .background(UI.colors.pure)
            .clickable(interactionSource = interactionSource, indication = LocalIndication.current, onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(16.dp))

        val beat = remember { Animatable(1f) }
        if (content.pulseIcon) {
            LaunchedEffect(Unit) {
                if (MotionPreferences.reduceMotion) return@LaunchedEffect
                delay(FernMotion.Duration.Long.toLong()) // after the menu has opened
                beat.animateTo(HeartBeatScale, FernMotion.standard(FernMotion.Duration.Short))
                beat.animateTo(1f, FernMotion.Springs.bouncy())
            }
        }
        FernIcon(
            modifier = Modifier.graphicsLayer {
                scaleX = beat.value
                scaleY = beat.value
            },
            icon = content.icon,
            tint = content.iconTint,
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 16.dp, end = 16.dp)
        ) {
            Text(
                text = content.title,
                style = UI.typo.b2.style(
                    fontWeight = FontWeight.ExtraBold
                )
            )

            Spacer(Modifier.height(4.dp))

            Text(
                text = content.subtitle,
                style = UI.typo.c.style(
                    fontWeight = FontWeight.ExtraBold,
                    color = content.subtitleColor
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (content.trailingIcon != null) {
            FernIcon(icon = content.trailingIcon, tint = UI.colors.gray)
        }
        Spacer(Modifier.width(16.dp))
    }
}

private const val HeartBeatScale = 1.25f

/** Shows the most frequent category for this month. */
@Composable
private fun MonthlyTopCategoryInsightCard(topCategory: TopCategory) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(UI.shapes.r4)
            .background(UI.colors.pure)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FernIcon(icon = R.drawable.home_more_menu_reports, tint = FernTheme.palette[ColorToken.Accent])
        Spacer(Modifier.width(16.dp))
        Column {
            Text(
                text = stringResource(R.string.insight_top_category_title),
                style = UI.typo.c.style(fontWeight = FontWeight.ExtraBold, color = UI.colors.gray),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = pluralStringResource(
                    R.plurals.insight_top_category,
                    topCategory.count,
                    topCategory.name,
                    topCategory.count,
                ),
                style = UI.typo.b2.style(fontWeight = FontWeight.ExtraBold),
            )
        }
    }
}

/** Test tag of the Home menu's "Support My Work" card. */
const val SupportCardTag = "home_support_card"

// Warm red that sets the donation card apart from the wallet actions around it.
private val SupportHeart = Color(0xFFFF5E5B)

@Composable
private fun ColumnScope.Buffer(
    buffer: Double,
    currency: String,
    balance: Double,
    hideBalance: Boolean,
    onBufferClick: () -> Unit,
    celebrate: Boolean,
    onCelebrated: () -> Unit,
    animateIn: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickableNoIndication(rememberInteractionSource(), role = Role.Button) {
                onBufferClick()
            }
            .testTag("savings_goal_row"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(24.dp))

        Text(
            text = stringResource(R.string.savings_goal),
            style = UI.typo.b1.style(
                color = UI.colors.pureInverse,
                fontWeight = FontWeight.ExtraBold
            )
        )

        Spacer(Modifier.weight(1f))

        AmountCurrencyB1(
            amount = buffer,
            currency = currency,
            amountFontWeight = FontWeight.ExtraBold
        )

        Spacer(Modifier.width(32.dp))
    }

    Spacer(Modifier.height(12.dp))

    Box {
        BufferBattery(
            modifier = Modifier.padding(horizontal = 16.dp),
            buffer = buffer,
            currency = currency,
            balance = balance,
            hidden = hideBalance,
            animateIn = animateIn,
        ) {
            onBufferClick()
        }
        // Confetti means the goal was reached, which says something about the balance: it waits until shown.
        if (celebrate && !hideBalance) {
            Confetti(modifier = Modifier.matchParentSize(), onFinished = onCelebrated)
        }
    }
}

@Composable
private fun QuickAccess(
    theme: Theme,
    onSwitchTheme: () -> Unit,
    plannedDue: Int,
    tileWave: Boolean,
) {
    CompositionLocalProvider(LocalTileWave provides tileWave) {
        QuickAccessGrid(theme, onSwitchTheme, plannedDue)
    }
}

// Whether tiles may play their entrance wave; read by every tile of the grid.
private val LocalTileWave = staticCompositionLocalOf { false }

@Composable
private fun QuickAccessGrid(
    theme: Theme,
    onSwitchTheme: () -> Unit,
    plannedDue: Int,
) {
    Column {
        Text(
            modifier = Modifier.padding(start = 24.dp),
            text = stringResource(R.string.quick_access),
            style = UI.typo.b2.style()
        )

        Spacer(Modifier.height(16.dp))
        QuickAccessMainRow(theme, onSwitchTheme, plannedDue)
        Spacer(Modifier.height(16.dp))
        QuickAccessSecondaryRow()
    }
}

@Composable
private fun QuickAccessMainRow(
    theme: Theme,
    onSwitchTheme: () -> Unit,
    plannedDue: Int,
) {
    val nav = navigation()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        Spacer(Modifier.weight(1f))

        MoreMenuButton(
            wave = 0,
            icon = R.drawable.home_more_menu_settings,
            label = stringResource(R.string.settings)
        ) {
            nav.navigateTo(SettingsScreen)
        }

        Spacer(Modifier.weight(1f))

        MoreMenuButton(
            wave = 1,
            icon = R.drawable.home_more_menu_categories,
            label = stringResource(R.string.categories)
        ) {
            nav.navigateTo(CategoriesScreen)
        }

        Spacer(Modifier.weight(1f))

        QuickAccessThemeButton(theme, onSwitchTheme)

        Spacer(Modifier.weight(1f))

        MoreMenuButton(
            wave = 3,
            icon = R.drawable.home_more_menu_planned_payments,
            label = stringResource(R.string.planned_payments),
            badge = plannedDue,
        ) {
            nav.navigateTo(PlannedPaymentsScreen)
        }

        Spacer(Modifier.weight(1f))
    }
}

private data class QuickAccessThemeStyle(
    val icon: Int,
    val label: String,
    val backgroundColor: Color,
    val tint: Color,
)

@Composable
private fun QuickAccessThemeButton(
    theme: Theme,
    onSwitchTheme: () -> Unit,
) {
    val style = when (theme) {
        Theme.LIGHT -> QuickAccessThemeStyle(
            R.drawable.home_more_menu_light_mode,
            stringResource(R.string.light_mode),
            UI.colors.pure,
            UI.colors.pureInverse,
        )
        Theme.DARK -> QuickAccessThemeStyle(
            R.drawable.home_more_menu_dark_mode,
            stringResource(R.string.dark_mode),
            UI.colors.pureInverse,
            UI.colors.pure,
        )
        Theme.AMOLED_DARK -> QuickAccessThemeStyle(
            R.drawable.home_more_menu_amoled_dark_mode,
            stringResource(R.string.amoled_mode),
            UI.colors.pureInverse,
            UI.colors.pure,
        )
        Theme.AUTO -> QuickAccessThemeStyle(
            R.drawable.home_more_menu_auto_mode,
            stringResource(R.string.auto_mode),
            UI.colors.pure,
            UI.colors.pureInverse,
        )
    }
    MoreMenuButton(
        wave = 2,
        icon = style.icon,
        label = style.label,
        backgroundColor = style.backgroundColor,
        tint = style.tint,
    ) {
        onSwitchTheme()
    }
}

@Composable
private fun QuickAccessSecondaryRow() {
    val nav = navigation()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        Spacer(Modifier.weight(1f))

        val context = LocalContext.current
//        MoreMenuButton(
//            icon = R.drawable.home_more_menu_reports,
//            label = "Charts"
//        ) {
//            fernContext.navigateTo(Screen.Charts)
//        }

        // Resolve the RootScreen lazily so the menu can render in previews/screenshots.
        MoreMenuButton(
            wave = 1,
            icon = R.drawable.home_more_menu_share,
            label = stringResource(R.string.share_fern)
        ) {
            (context as? RootScreen)?.shareFernWallet()
        }

        Spacer(Modifier.weight(1f))

        MoreMenuButton(
            wave = 2,
            icon = R.drawable.home_more_menu_reports,
            label = stringResource(R.string.reports),
        ) {
            nav.navigateTo(ReportScreen)
        }

        Spacer(Modifier.weight(1f))

        MoreMenuButton(
            wave = 3,
            icon = R.drawable.home_more_menu_budgets,
            label = stringResource(R.string.budgets),
        ) {
            nav.navigateTo(BudgetScreen)
        }

        Spacer(Modifier.weight(1f))

        MoreMenuButton(
            wave = 4,
            icon = R.drawable.home_more_menu_loans,
            label = stringResource(R.string.loans),
        ) {
            nav.navigateTo(LoansScreen)
        }

        Spacer(Modifier.weight(1f))
    }
}

/**
 * A Quick-access tile: icon and label are one 48dp+ target that shrinks under the finger with a
 * light tick. On the menu's first opening per app start, tiles fade in as a diagonal wave.
 *
 * @param wave row + column: tiles on the same diagonal enter together, 30ms apart.
 */
@Composable
private fun MoreMenuButton(
    wave: Int,
    @DrawableRes icon: Int,
    label: String,

    backgroundColor: Color = UI.colors.pure,
    tint: Color = UI.colors.pureInverse,
    badge: Int = 0,

    onClick: () -> Unit
) {
    val interactionSource = rememberInteractionSource()
    val view = LocalView.current
    val waveAllowed = LocalTileWave.current
    val enter = remember {
        Animatable(if (!waveAllowed || quickAccessWavePlayed || MotionPreferences.reduceMotion) 1f else 0f)
    }
    LaunchedEffect(Unit) {
        if (enter.value < 1f) {
            delay(wave * QuickAccessWaveStepMillis)
            enter.animateTo(1f, FernMotion.standard(FernMotion.Duration.Medium))
        }
        quickAccessWavePlayed = true
    }
    val badgeText = if (badge > 0) pluralStringResource(R.plurals.planned_due_badge, badge, badge) else null
    Column(
        modifier = Modifier
            .graphicsLayer {
                alpha = enter.value
                translationY = (1f - enter.value) * FernMotion.Stagger.OffsetDp.dp.toPx()
            }
            .pressScale(interactionSource, pressedScale = TilePressedScale)
            .clickable(
                interactionSource = interactionSource,
                // The press scale and haptic tick are the feedback; a ripple draws a box around icon and label.
                indication = null,
                role = Role.Button,
            ) {
                FernHaptics.tick(view)
                onClick()
            }
            .semantics(mergeDescendants = true) {
                if (badgeText != null) stateDescription = badgeText
            }
            .defaultMinSize(minWidth = 80.dp)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box {
            FernIcon(
                modifier = Modifier
                    .background(backgroundColor, CircleShape)
                    .padding(14.dp),
                icon = icon,
                tint = tint,
            )
            if (badge > 0) {
                val badgeColor = FernTheme.palette[ColorToken.Overdue]
                Text(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .defaultMinSize(minWidth = 20.dp)
                        .background(badgeColor, CircleShape)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    text = if (badge > MaxBadge) "$MaxBadge+" else badge.toString(),
                    style = UI.typo.nC.style(
                        color = badgeColor.contentColor(),
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    ),
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Text(
            modifier = Modifier.defaultMinSize(minWidth = 80.dp),
            text = label,
            style = UI.typo.c.style(
                color = UI.colors.pureInverse,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
        )
    }
}

private const val TilePressedScale = 0.92f
private const val QuickAccessWaveStepMillis = 30L
private const val MaxBadge = 9

// shortcut: process-wide, so the wave plays on the menu's first opening per app start only.
private var quickAccessWavePlayed = false

@Preview
@Composable
private fun BoxWithConstraintsScope.Preview_Expanded() {
    FernPreview {
        MoreMenu(
            expanded = true,
            balance = 7523.43,
            buffer = 5000.0,
            currency = "BGN",
            theme = Theme.LIGHT,
            setExpanded = {
            },
            onSwitchTheme = {},
            onBufferClick = {},
            onCurrencyClick = {}
        )
    }
}

@Preview
@Composable
private fun BoxWithConstraintsScope.Preview() {
    FernPreview {
        var expanded by remember { mutableStateOf(false) }

        MoreMenu(
            expanded = expanded,
            balance = 7523.43,
            buffer = 5000.0,
            currency = "BGN",
            theme = Theme.LIGHT,
            setExpanded = {
                expanded = it
            },
            onSwitchTheme = {},
            onBufferClick = {},
            onCurrencyClick = {}
        )
    }
}

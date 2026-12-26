package com.fernwallet.main

import androidx.annotation.DrawableRes
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import com.fernwallet.design.system.motion.MotionPreferences
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.fernwallet.base.legacy.Theme
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.design.utils.thenIf
import com.fernwallet.home.HomeSampleUi
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.data.model.MainTab
import com.fernwallet.legacy.fernWalletCtx
import com.fernwallet.legacy.utils.clickableNoIndication
import com.fernwallet.legacy.utils.lerp
import com.fernwallet.legacy.utils.navigationBarInset
import com.fernwallet.legacy.utils.rememberInteractionSource
import com.fernwallet.legacy.utils.toDensityDp
import com.fernwallet.legacy.utils.toDensityPx
import com.fernwallet.ui.R
import com.fernwallet.wallet.ui.theme.Gradient
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.contentColor
import com.fernwallet.design.system.appearance.expenseInk
import com.fernwallet.design.system.appearance.get
import com.fernwallet.wallet.ui.theme.gradientIncome
import com.fernwallet.wallet.ui.theme.paletteGradient
import com.fernwallet.wallet.ui.theme.GradientTransfer
import com.fernwallet.wallet.ui.theme.components.FernCircleButton
import com.fernwallet.wallet.ui.theme.components.FernIcon
import com.fernwallet.wallet.ui.theme.components.FernOutlinedButton
import com.fernwallet.wallet.ui.theme.gradientExpenses
import com.fernwallet.wallet.ui.theme.modal.AddModalBackHandling
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import com.fernwallet.design.system.motion.FernHaptics
import com.fernwallet.design.system.motion.FernMotion
import com.fernwallet.design.system.motion.pressScale
import com.fernwallet.ui.glass.FloatingBarMetrics
import com.fernwallet.ui.glass.GlassState
import com.fernwallet.ui.glass.ProvideGlassAppearance
import com.fernwallet.ui.glass.lensFocusable
import com.fernwallet.ui.glass.rememberGlassBrushes
import com.fernwallet.ui.glass.GlassTier
import com.fernwallet.ui.glass.barLensFill
import com.fernwallet.ui.glass.drawGlassLens
import com.fernwallet.ui.glass.glassLens
import com.fernwallet.ui.glass.isDarkTone
import com.fernwallet.ui.glass.glassSurface
import com.fernwallet.ui.glass.lensSegment
import com.fernwallet.ui.glass.lensSelectable
import com.fernwallet.ui.glass.lensTrack
import com.fernwallet.ui.glass.rememberGlassState
import com.fernwallet.ui.glass.rememberGlassTier
import com.fernwallet.ui.glass.rememberLensSelectionState
import kotlinx.coroutines.launch

private const val MenuVisibleThreshold = 0.01f
private const val NavBarZIndex = 50f
private const val TabIconPressedScale = 0.8f

// The floating capsule: its size, the gap under it (above the system bar) and the side margins.
private val BarHeight = FloatingBarMetrics.BarHeight
private val BarBottomMargin = FloatingBarMetrics.BottomMargin
private val BarSideMargin = 20.dp
private val BarMaxWidth = 420.dp

// The + sits on the capsule's top edge, a little above, so the "Add" label (first session) clears the tabs.
private val FabRaise = FloatingBarMetrics.FabRaise
private val FabGap = 72.dp
private const val FabSquash = 0.06f
private const val FabSheen = 0.5f
private const val StaggerSteps = 4

private const val TabCount = 2
private val BarLensInset = 6.dp

// An add action is only touchable and readable once it has flown most of the way out (and until it has flown most of
// the way back): before that it is parked under the + or fading, and must not take taps meant for something else.
private const val ActionLiveProgress = 0.5f

private fun Modifier.hiddenUntil(live: Boolean): Modifier =
    if (live) this else semantics { invisibleToUser() }

private fun Modifier.liveClickable(
    source: MutableInteractionSource,
    live: Boolean,
    role: Role? = null,
    onClick: () -> Unit,
): Modifier = if (live) clickableNoIndication(source, role, onClick) else hiddenUntil(false)

// What the FAB does right now, for screen readers.
private fun fabLabel(tab: MainTab, expanded: Boolean): Int = when {
    tab == MainTab.ACCOUNTS -> R.string.add_account_or_card
    expanded -> R.string.close
    else -> R.string.add_transaction
}

// Apple's rubber-band curve: the further past the rest position, the less the element follows,
// so a pull reads as "responsive, but tethered" instead of stopping hard.
private fun rubberBand(distance: Float, range: Float, constant: Float = 0.55f): Float =
    distance * range * constant / (range + constant * abs(distance))

val TRN_BUTTON_CLICK_AREA_HEIGHT = 150.dp
val FAB_BUTTON_SIZE = FloatingBarMetrics.FabSize

/** @param initiallyExpanded only used by screenshot tests to render the add menu open. */
@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
fun BoxWithConstraintsScope.BottomBar(
    tab: MainTab,
    selectTab: (MainTab) -> Unit,

    onAddIncome: () -> Unit,
    onAddExpense: () -> Unit,
    onAddTransfer: () -> Unit,
    onAddPlannedPayment: () -> Unit,

    showAddAccountModal: () -> Unit,
    initiallyExpanded: Boolean = false,
    barsVisible: Boolean = true,
    fabExtended: Boolean = false,
    onFabLabelSeen: () -> Unit = {},
    glass: GlassState = rememberGlassState(),
    glassTier: GlassTier = rememberGlassTier(),
) {
    val fernContext = fernWalletCtx()

    var expanded by remember { mutableStateOf(initiallyExpanded) }

    // Hidden while scrolling down Home; never while the add menu is open or TalkBack is on
    // (a screen-reader user can't scroll up to bring back controls they can't see).
    val touchExploration = rememberTouchExplorationEnabled()
    val hideProgress = animateFloatAsState(
        targetValue = if (!barsVisible && !expanded && !touchExploration) 1f else 0f,
        animationSpec = FernMotion.standard(FernMotion.Duration.Medium),
        label = "bars_hide",
    )

    val modalId = remember { UUID.randomUUID() }

    AddModalBackHandling(
        modalId = modalId,
        visible = expanded
    ) {
        expanded = false
    }

    // Animated values are kept as State and read only inside layout/draw lambdas, so the menu
    // opening moves and fades things without recomposing the bar on every frame.
    val fabRotation = animateFloatAsState(
        targetValue = if (expanded) 45f else 0f,
        animationSpec = FernMotion.Springs.landing(FernMotion.Springs.Stiffness.Fast),
        label = "fab_rotation",
    )

    val buttonsShown = animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = FernMotion.Springs.landing(FernMotion.Springs.Stiffness.Fast),
        label = "fab_menu",
    )
    val menuOnScreen by remember { derivedStateOf { buttonsShown.value > MenuVisibleThreshold } }

    val navBarColor = FernTheme.palette[ColorToken.NavBar]
    val selectedColor = FernTheme.palette[ColorToken.NavSelected]
    val tabIndex = if (tab == MainTab.HOME) 0 else 1
    val lens = rememberLensSelectionState(tabIndex)
    val darkBar = navBarColor.isDarkTone()
    val onSelectTab = { index: Int -> selectTab(if (index == 0) MainTab.HOME else MainTab.ACCOUNTS) }
    // Haze chooses its glass from the system's night mode: follow the app's theme (forced light or dark) instead.
    ProvideGlassAppearance(dark = FernTheme.palette[ColorToken.Background].isDarkTone()) {
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                // Above the tabs (zIndex 1), below their sheets and menus (500+).
                .zIndex(NavBarZIndex)
                .graphicsLayer {
                    translationY = hideProgress.value * (size.height + BarBottomMargin.toPx())
                    alpha = (1f - buttonsShown.value).coerceIn(0f, 1f)
                }
                .navigationBarsPadding()
                .padding(start = BarSideMargin, end = BarSideMargin, bottom = BarBottomMargin)
                .widthIn(max = BarMaxWidth)
                .fillMaxWidth()
                .height(BarHeight)
                // One touch handler for the whole capsule (lensSelectable): it takes every tap and drag on the bar, so
                // nothing under it reacts, and nothing else on the bar competes for the same touches.
                .glassSurface(glass, glassTier, navBarColor, cornerRadius = BarHeight / 2)
                .lensTrack(lens)
                .glassLens(
                    fill = barLensFill(navBarColor, FernTheme.palette[ColorToken.Elevated]),
                    dark = darkBar,
                    lift = { lens.held },
                    rect = { lens.rect(size.height, BarLensInset.toPx()) },
                )
                .lensSelectable(lens, tabIndex, TabCount, onSelectTab)
                .testTag("floating_bar"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Tab(
                icon = R.drawable.ic_home,
                name = stringResource(R.string.home),
                selected = tab == MainTab.HOME,
                selectedColor = selectedColor,
                modifier = Modifier.lensSegment(lens, 0, TabCount),
            ) {
                selectTab(MainTab.HOME)
            }

            Spacer(Modifier.width(FabGap))

            Tab(
                icon = R.drawable.ic_accounts,
                name = stringResource(R.string.accounts),
                selected = tab == MainTab.ACCOUNTS,
                selectedColor = selectedColor,
                modifier = Modifier.lensSegment(lens, 1, TabCount),
            ) {
                selectTab(MainTab.ACCOUNTS)
            }
        }
    }

    if (menuOnScreen) {
        val closeLabel = stringResource(R.string.close)
        // The backdrop fades in place (it used to sweep the whole screen up) while the actions
        // fly out of the FAB, so the motion stays anchored to the button that opened it.
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = buttonsShown.value.coerceIn(0f, 1f) }
                .background(UI.colors.pure.copy(alpha = 0.95f))
                .semantics { contentDescription = closeLabel } // a node here hides what's behind from screen readers
                .clickableNoIndication(rememberInteractionSource()) {
                    // Tapping outside the actions closes the menu, like every other overlay.
                    expanded = false
                }
                .zIndex(100f)
        )
    }

    // ------------------------------------ BUTTONS--------------------------------------------------
    val fabStartX = fernContext.screenWidth / 2 - FAB_BUTTON_SIZE.toDensityPx() / 2
    val fabStartY = fernContext.screenHeight - navigationBarInset() - BarBottomMargin.toDensityPx() -
            BarHeight.toDensityPx() - FAB_BUTTON_SIZE.toDensityPx() / 2 - FabRaise.toDensityPx()

    TransactionButtons(
        visible = menuOnScreen,
        buttonsShownPercent = { buttonsShown.value },

        fabStartX = fabStartX,
        fabStartY = fabStartY,

        onAddIncome = onAddIncome,
        onAddExpense = onAddExpense,
        onAddTransfer = onAddTransfer,
        onAddPlannedPayment = onAddPlannedPayment
    )

    var dragOffset by remember {
        mutableStateOf(Offset.Zero)
    }
    // Where the FAB is drawn while the user swipes it: it follows the finger with resistance,
    // so the swipe shortcuts (up: expense, up-left: income, up-right: transfer) feel physical.
    val fabPull = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var swipeCommitted by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val fabPullRangePx = FAB_BUTTON_SIZE.toDensityPx()
    // + & x button. A pill that shows "Add" in the first session, then a round button.
    val fabInteraction = remember { MutableInteractionSource() }
    val fabGradient = if (tab == MainTab.HOME && expanded) {
        Gradient.solid(UI.colors.gray)
    } else {
        paletteGradient(ColorToken.Fab)
    }
    val fabTint = if (expanded) UI.colors.gray.contentColor() else FernTheme.palette[ColorToken.Fab].contentColor()
    val fabDark = fabGradient.startColor.isDarkTone()
    val fabBrushes = rememberGlassBrushes()
    val fabDescription = stringResource(fabLabel(tab, expanded))
    val fabHiddenOffset = fernContext.screenHeight - fabStartY
    Row(
        modifier = Modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    placeable.place(
                        // Centred on its own width, so the pill grows to both sides.
                        x = (fernContext.screenWidth - placeable.width) / 2,
                        y = fabStartY.roundToInt()
                    )
                }
            }
            .height(FAB_BUTTON_SIZE)
            .widthIn(min = FAB_BUTTON_SIZE)
            .graphicsLayer {
                translationX = fabPull.value.x
                translationY = fabPull.value.y + hideProgress.value * fabHiddenOffset
            }
            .zIndex(200f)
            .thenIf(tab == MainTab.HOME) {
                pointerInput(Unit) {
                    fun settle() {
                        dragOffset = Offset.Zero
                        swipeCommitted = false
                        scope.launch { fabPull.animateTo(Offset.Zero, FernMotion.Springs.release()) }
                    }
                    detectDragGestures(
                        onDragCancel = { settle() },
                        onDragEnd = { settle() },
                        onDrag = { _, dragAmount ->
                            if (swipeCommitted || expanded) return@detectDragGestures
                            dragOffset += dragAmount
                            val pull = Offset(
                                x = rubberBand(dragOffset.x, fabPullRangePx),
                                y = rubberBand(dragOffset.y, fabPullRangePx),
                            )
                            scope.launch { fabPull.snapTo(pull) }

                            val horizontalThreshold = 16.dp.toPx()
                            val verticalThreshold = 24.dp.toPx()

                            when {
                                abs(dragOffset.x) < horizontalThreshold &&
                                        dragOffset.y < -verticalThreshold -> {
                                    // swipe up
                                    // One action per swipe: ignore the rest of this drag.
                                    swipeCommitted = true
                                    FernHaptics.gestureCommit(view)
                                    onAddExpense()
                                }

                                dragOffset.x < -horizontalThreshold &&
                                        dragOffset.y < -verticalThreshold -> {
                                    // swipe up left
                                    // One action per swipe: ignore the rest of this drag.
                                    swipeCommitted = true
                                    FernHaptics.gestureCommit(view)
                                    onAddIncome()
                                }

                                dragOffset.x > horizontalThreshold &&
                                        dragOffset.y < -verticalThreshold -> {
                                    // swipe up right
                                    // One action per swipe: ignore the rest of this drag.
                                    swipeCommitted = true
                                    FernHaptics.gestureCommit(view)
                                    onAddTransfer()
                                }
                            }
                        }
                    )
                }
            }
            // Pushed down by the finger: smaller, a little wider and flatter, with its shadow lowered; the spring
            // brings it back. The shadow is neutral: glass has a rim and depth, never a coloured glow (plan 6.1).
            .pressScale(
                fabInteraction,
                elevation = if (expanded) 0.dp else 8.dp,
                shape = UI.shapes.rFull,
                squash = FabSquash,
            )
            .clip(UI.shapes.rFull)
            .background(fabGradient.asHorizontalBrush(), UI.shapes.rFull)
            // A drawn lens: the accent stays the surface, a sheen and the lit rim make it glass. Nothing is captured.
            .drawBehind {
                drawGlassLens(
                    rect = Rect(0f, 0f, size.width, size.height),
                    fill = Color.Transparent,
                    // The sheen and rim follow the FAB's own colour: a light accent gets the light response.
                    dark = fabDark,
                    shadow = false,
                    sheen = FabSheen,
                    brushes = fabBrushes,
                )
            }
            .clickable(
                interactionSource = fabInteraction,
                indication = LocalIndication.current,
                role = Role.Button,
            ) {
                onFabLabelSeen()
                when (tab) {
                    MainTab.HOME -> {
                        expanded = !expanded
                    }

                    MainTab.ACCOUNTS -> {
                        showAddAccountModal()
                    }
                }
            }
            .semantics { contentDescription = fabDescription }
            .testTag("fab_add")
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        FernIcon(
            modifier = Modifier
                .size(FAB_BUTTON_SIZE - 16.dp)
                .graphicsLayer { rotationZ = fabRotation.value },
            icon = R.drawable.ic_add,
            tint = fabTint,
        )
        AnimatedVisibility(
            visible = fabExtended && tab == MainTab.HOME && !expanded,
            enter = fadeIn(FernMotion.standard(FernMotion.Duration.Medium)) +
                expandHorizontally(FernMotion.standard(FernMotion.Duration.Medium)),
            exit = fadeOut(FernMotion.standard(FernMotion.Duration.Short)) +
                shrinkHorizontally(FernMotion.standard(FernMotion.Duration.Medium)),
            label = "fab_label",
        ) {
            Text(
                // The button's description already says what it does.
                modifier = Modifier
                    .padding(end = 16.dp)
                    .clearAndSetSemantics { },
                text = stringResource(R.string.home_add_short),
                style = UI.typo.b2.style(fontWeight = FontWeight.ExtraBold, color = fabTint),
            )
        }
    }
}

@Composable
private fun rememberTouchExplorationEnabled(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    var enabled by remember(manager) { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { enabled = it }
        manager?.addTouchExplorationStateChangeListener(listener)
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    return enabled
}

@Composable
private fun TransactionButtons(
    visible: Boolean,
    buttonsShownPercent: () -> Float,

    fabStartX: Float,
    fabStartY: Float,

    onAddIncome: () -> Unit,
    onAddExpense: () -> Unit,
    onAddTransfer: () -> Unit,
    onAddPlannedPayment: () -> Unit,
) {
    val fernContext = fernWalletCtx()

    val bH = 48.dp
    val bV = 20.dp // 24.dp
    val bCenterV = 74.dp // 80.dp

    if (visible) {
        val buttonLeftX = bH.toDensityPx()
        val buttonRightX = fernContext.screenWidth - bH.toDensityPx() - FAB_BUTTON_SIZE.toDensityPx()

        val sideButtonsY = fabStartY - bV.toDensityPx() - FAB_BUTTON_SIZE.toDensityPx()
        val buttonCenterY = fabStartY - bCenterV.toDensityPx() - FAB_BUTTON_SIZE.toDensityPx()

        val clickAreaWidth = fernContext.screenWidth / 3

        // One animated value drives all four; each starts a little later than the one before (the same
        // function runs backwards on close), so grabbing the menu mid-flight needs no extra state.
        fun staggered(order: Int): () -> Float = {
            if (MotionPreferences.reduceMotion) {
                buttonsShownPercent()
            } else {
                FernMotion.staggered(buttonsShownPercent(), order, StaggerSteps)
            }
        }

        val expenseStep = staggered(0)
        val incomeStep = staggered(1)
        val transferStep = staggered(2)
        val plannedStep = staggered(3)
        val expenseLive by remember { derivedStateOf { expenseStep() >= ActionLiveProgress } }
        val incomeLive by remember { derivedStateOf { incomeStep() >= ActionLiveProgress } }
        val transferLive by remember { derivedStateOf { transferStep() >= ActionLiveProgress } }
        val plannedLive by remember { derivedStateOf { plannedStep() >= ActionLiveProgress } }

        FernOutlinedButton(
            modifier = Modifier
                .layout { measurable, constraints ->
                    val placealbe = measurable.measure(constraints)
                    layout(placealbe.width, placealbe.height) {
                        placealbe.place(
                            x = fernContext.screenWidth / 2 - placealbe.width / 2,
                            y = buttonCenterY.roundToInt() - 48.dp.roundToPx() - placealbe.height - FAB_BUTTON_SIZE.roundToPx()
                        )
                    }
                }
                .padding(horizontal = 8.dp)
                .graphicsLayer { alpha = plannedStep().coerceIn(0f, 1f) }
                .hiddenUntil(plannedLive)
                .zIndex(200f),
            iconStart = R.drawable.ic_planned_payments,
            text = stringResource(R.string.add_planned_payment),
            solidBackground = true,
            // Fading in or out it is not a button yet (or any more): no taps, no reader focus.
            enabled = plannedLive,
        ) {
            onAddPlannedPayment()
        }

        // Add INCOME ------------------------------------------------------------------------------
        AddIncomeButton(
            buttonsShownPercent = incomeStep,
            live = incomeLive,
            fabStartX = fabStartX,
            fabStartY = fabStartY,
            buttonLeftX = buttonLeftX,
            sideButtonsY = sideButtonsY,
            clickAreaWidth = clickAreaWidth,
            onAddIncome = onAddIncome
        )
        // Add INCOME ------------------------------------------------------------------------------

        // Add EXPENSE ------------------------------------------------------------------------------
        AddExpenseButton(
            buttonsShownPercent = expenseStep,
            live = expenseLive,
            fabStartX = fabStartX,
            fabStartY = fabStartY,
            buttonCenterY = buttonCenterY,
            clickAreaWidth = clickAreaWidth,
            onAddExpense = onAddExpense
        )
        // Add EXPENSE ------------------------------------------------------------------------------

        // Add TRANSFER ----------------------------------------------------------------------------
        AddTransferButton(
            buttonsShownPercent = transferStep,
            live = transferLive,
            fabStartX = fabStartX,
            fabStartY = fabStartY,
            buttonRightX = buttonRightX,
            sideButtonsY = sideButtonsY,
            clickAreaWidth = clickAreaWidth,
            onAddTransfer = onAddTransfer
        )
        // Add TRANSFER ----------------------------------------------------------------------------
    }
}

@Composable
private fun AddIncomeButton(
    buttonsShownPercent: () -> Float,
    fabStartX: Float,
    fabStartY: Float,
    buttonLeftX: Float,
    sideButtonsY: Float,
    clickAreaWidth: Int,
    // False while the action is still parked under the +, or fading away: it can't be tapped or read then.
    live: Boolean,
    onAddIncome: () -> Unit,
) {
    FernCircleButton(
        modifier = Modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)

                val x = lerp(fabStartX, buttonLeftX, buttonsShownPercent())
                val y = lerp(
                    fabStartY,
                    sideButtonsY - FAB_BUTTON_SIZE.roundToPx(),
                    buttonsShownPercent()
                )

                layout(placeable.width, placeable.height) {
                    placeable.place(
                        x = x.roundToInt(),
                        y = y.roundToInt()
                    )
                }
            }
            .size(FAB_BUTTON_SIZE)
            .hiddenUntil(live)
            .zIndex(200f),
        icon = R.drawable.ic_income,
        contentDescription = stringResource(R.string.add_income),
        backgroundGradient = gradientIncome(),
        tint = FernTheme.palette[ColorToken.Income].contentColor(),
        onClick = {
            if (live) onAddIncome()
        }
    )

    Text(
        modifier = Modifier
            .width(FAB_BUTTON_SIZE + 16.dp)
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    placeable.place(
                        x = buttonLeftX.roundToInt() - 8.dp.roundToPx(),
                        y = (sideButtonsY + 12.dp.toPx()).roundToInt()
                    )
                }
            }
            .graphicsLayer { alpha = buttonsShownPercent().coerceIn(0f, 1f) }
            .liveClickable(rememberInteractionSource(), live, Role.Button) {
                onAddIncome()
            }
            .zIndex(200f),
        text = stringResource(R.string.add_income_uppercase),
        style = UI.typo.c.style(
            color = UI.colors.pureInverse,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center
        )
    )

    // Click area
    Spacer(
        modifier = Modifier
            .size(
                width = clickAreaWidth.toDensityDp(),
                height = TRN_BUTTON_CLICK_AREA_HEIGHT
            )
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)

                layout(placeable.width, placeable.height) {
                    placeable.place(
                        x = 0,
                        y = sideButtonsY.roundToInt() - FAB_BUTTON_SIZE.roundToPx() - 16.dp.roundToPx()
                    )
                }
            }
            .zIndex(199f)
            .clearAndSetSemantics {} // a larger touch area only; the button and its label are what's read
            .liveClickable(rememberInteractionSource(), live) {
                onAddIncome()
            }
    )
}

@Composable
private fun AddExpenseButton(
    buttonsShownPercent: () -> Float,
    fabStartX: Float,
    fabStartY: Float,
    buttonCenterY: Float,
    clickAreaWidth: Int,
    // False while the action is still parked under the +, or fading away: it can't be tapped or read then.
    live: Boolean,
    onAddExpense: () -> Unit,
) {
    FernCircleButton(
        modifier = Modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)

                val y =
                    lerp(
                        fabStartY,
                        buttonCenterY - FAB_BUTTON_SIZE.roundToPx(),
                        buttonsShownPercent()
                    )

                layout(placeable.width, placeable.height) {
                    placeable.place(
                        x = fabStartX.roundToInt(),
                        y = y.roundToInt()
                    )
                }
            }
            .size(FAB_BUTTON_SIZE)
            .hiddenUntil(live)
            .zIndex(200f),
        icon = R.drawable.ic_expense,
        contentDescription = stringResource(R.string.add_expense),
        backgroundGradient = gradientExpenses(),
        horizontalGradient = false,
        tint = FernTheme.palette.let { it[it.expenseInk()] }.contentColor(),
        onClick = {
            if (live) onAddExpense()
        }
    )

    Text(
        modifier = Modifier
            .width(FAB_BUTTON_SIZE + 16.dp)
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    placeable.place(
                        x = fabStartX.roundToInt() - 8.dp.roundToPx(),
                        y = (buttonCenterY + 12.dp.toPx()).roundToInt()
                    )
                }
            }
            .graphicsLayer { alpha = buttonsShownPercent().coerceIn(0f, 1f) }
            .liveClickable(rememberInteractionSource(), live, Role.Button) {
                onAddExpense()
            }
            .zIndex(200f),
        text = stringResource(R.string.add_expense_uppercase),
        style = UI.typo.c.style(
            color = UI.colors.pureInverse,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center
        )
    )

    // Click area
    Spacer(
        modifier = Modifier
            .size(
                width = clickAreaWidth.toDensityDp(),
                height = TRN_BUTTON_CLICK_AREA_HEIGHT
            )
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)

                layout(placeable.width, placeable.height) {
                    placeable.place(
                        x = clickAreaWidth,
                        y = buttonCenterY.roundToInt() - FAB_BUTTON_SIZE.roundToPx() - 16.dp.roundToPx()
                    )
                }
            }
            .zIndex(199f)
            .clearAndSetSemantics {} // a larger touch area only; the button and its label are what's read
            .liveClickable(rememberInteractionSource(), live) {
                onAddExpense()
            }
    )
}

@Composable
private fun AddTransferButton(
    buttonsShownPercent: () -> Float,
    fabStartX: Float,
    fabStartY: Float,
    buttonRightX: Float,
    sideButtonsY: Float,
    clickAreaWidth: Int,
    // False while the action is still parked under the +, or fading away: it can't be tapped or read then.
    live: Boolean,
    onAddTransfer: () -> Unit,
) {
    FernCircleButton(
        modifier = Modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)

                val x = lerp(fabStartX, buttonRightX, buttonsShownPercent())
                val y = lerp(
                    fabStartY,
                    sideButtonsY - FAB_BUTTON_SIZE.roundToPx(),
                    buttonsShownPercent()
                )

                layout(placeable.width, placeable.height) {
                    placeable.place(
                        x = x.roundToInt(),
                        y = y.roundToInt()
                    )
                }
            }
            .size(FAB_BUTTON_SIZE)
            .hiddenUntil(live)
            .zIndex(200f),
        icon = R.drawable.ic_transfer,
        contentDescription = stringResource(R.string.transfer),
        backgroundGradient = GradientTransfer,
        tint = FernTheme.palette[ColorToken.Transfer].contentColor(),
        onClick = {
            if (live) onAddTransfer()
        }
    )

    Text(
        modifier = Modifier
            .width(FAB_BUTTON_SIZE + 16.dp)
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    placeable.place(
                        x = buttonRightX.roundToInt() - 8.dp.roundToPx(),
                        y = (sideButtonsY + 12.dp.toPx()).roundToInt()
                    )
                }
            }
            .graphicsLayer { alpha = buttonsShownPercent().coerceIn(0f, 1f) }
            .liveClickable(rememberInteractionSource(), live, Role.Button) {
                onAddTransfer()
            }
            .zIndex(200f),
        text = stringResource(R.string.account_transfer),
        style = UI.typo.c.style(
            color = UI.colors.pureInverse,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center
        )
    )

    // Click area
    Spacer(
        modifier = Modifier
            .size(
                width = clickAreaWidth.toDensityDp(),
                height = TRN_BUTTON_CLICK_AREA_HEIGHT
            )
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)

                layout(placeable.width, placeable.height) {
                    placeable.place(
                        x = 2 * clickAreaWidth,
                        y = sideButtonsY.roundToInt() - FAB_BUTTON_SIZE.roundToPx() - 16.dp.roundToPx()
                    )
                }
            }
            .zIndex(199f)
            .clearAndSetSemantics {} // a larger touch area only; the button and its label are what's read
            .liveClickable(rememberInteractionSource(), live) {
                onAddTransfer()
            }
    )
}

@Composable
private fun RowScope.Tab(
    @DrawableRes icon: Int,
    name: String,
    selected: Boolean,
    selectedColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val tint by animateColorAsState(
        targetValue = if (selected) selectedColor else FernTheme.palette[ColorToken.NavUnselected],
        animationSpec = FernMotion.standard(FernMotion.Duration.Short),
        label = "tab_tint",
    )
    Row(
        modifier = modifier
            .weight(1f)
            .fillMaxHeight()
            // Touches go to the bar's lens, which also picks the tab. A keyboard or D-pad focuses a tab and
            // Enter, Space or the centre key picks it; TalkBack and switch access use the click action below.
            // Announced as "<name>, Tab, Selected/Not selected"; descendants are merged.
            .lensFocusable { onClick() }
            .semantics(mergeDescendants = true) {
                role = Role.Tab
                this.selected = selected
                this.onClick {
                    onClick()
                    true
                }
            }
            .testTag(name.lowercase()),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // A small spring bounce when this tab becomes selected (not on first show).
        val iconScale = remember { Animatable(1f) }
        var wasSelected by remember { mutableStateOf(selected) }
        LaunchedEffect(selected) {
            if (selected && !wasSelected && !MotionPreferences.reduceMotion) {
                iconScale.snapTo(TabIconPressedScale)
                iconScale.animateTo(1f, FernMotion.Springs.bouncy())
            }
            wasSelected = selected
        }
        FernIcon(
            modifier = Modifier.graphicsLayer {
                scaleX = iconScale.value
                scaleY = iconScale.value
            },
            icon = icon,
            tint = tint,
            // The label text is only visible when selected; otherwise the icon carries the name.
            contentDescription = if (selected) null else name
        )

        // The label grows out of the icon instead of popping in and shifting the icon sideways.
        AnimatedVisibility(
            visible = selected,
            enter = fadeIn(FernMotion.standard(FernMotion.Duration.Medium)) +
                expandHorizontally(FernMotion.standard(FernMotion.Duration.Medium)),
            exit = fadeOut(FernMotion.standard(FernMotion.Duration.Short)) +
                shrinkHorizontally(FernMotion.standard(FernMotion.Duration.Medium)),
            label = "tab_label",
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(modifier = Modifier.width(4.dp))

                Text(
                    text = name,
                    style = UI.typo.c.style(
                        fontWeight = FontWeight.Bold,
                        color = selectedColor
                    )
                )
            }
        }
    }
}

/** For screenshot testing: Home with the add-transaction menu expanded (sample data). */
@Composable
fun MainFabMenuUiTest(isDark: Boolean) {
    FernWalletPreview(if (isDark) Theme.DARK else Theme.LIGHT) {
        HomeSampleUi()
        BottomBar(
            tab = MainTab.HOME,
            selectTab = {},
            onAddIncome = {},
            onAddExpense = {},
            onAddTransfer = {},
            onAddPlannedPayment = {},
            showAddAccountModal = {},
            initiallyExpanded = true,
        )
    }
}

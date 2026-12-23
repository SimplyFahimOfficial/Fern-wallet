package com.fernwallet.navigation

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fernwallet.base.legacy.Transaction
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import java.util.concurrent.ConcurrentHashMap
import java.util.Stack
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One visit of a [Screen] on the back stack.
 *
 * The same screen can be visited more than once (e.g. two transaction lists), so screen-scoped state
 * such as ViewModels is keyed by [id], not by the screen. Ids only grow, which also tells the
 * transition whether a navigation goes forward (newer entry) or back (older entry).
 */
@Immutable
class NavEntry internal constructor(
    val screen: Screen,
    val id: Long,
) {
    override fun toString(): String = "NavEntry(id=$id, screen=$screen)"
}

@Stable
@Singleton
class Navigation @Inject constructor() {
  var currentEntry: NavEntry? by mutableStateOf(null)
    private set

  val currentScreen: Screen?
    get() = currentEntry?.screen

  /**
   * How far a predictive back gesture has gone (0 at rest) while it is going to close the topmost modal
   * ([lastModalBackHandlerId]). That modal follows it (shrinks) and springs back when the gesture is cancelled;
   * nothing is dismissed until the gesture commits.
   */
  var modalBackProgress by mutableFloatStateOf(0f)
    internal set

  // Bumped whenever something that decides how back behaves changes (read by [handlesBack]).
  private var backStateVersion by mutableIntStateOf(0)

  @Deprecated("Legacy code. Don't use it, please.")
  val modalBackHandling: Stack<ModalBackHandler> = ObservableStack { backStateVersion++ }

  /**
   * Side effects to run when the user goes back from a screen (e.g. restore the status bar).
   * Unlike [onBackPressed] they can't consume back, so the screen keeps the predictive back
   * gesture.
   */
  val beforeBack: MutableMap<Screen, () -> Unit> = mutableMapOf()

  private val backStack: Stack<NavEntry> = ObservableStack { backStateVersion++ }
  private var lastEntry: NavEntry? = null
  private var nextId = 0L

  val lastScreen: Screen?
    get() = lastEntry?.screen

  @Deprecated("Legacy code. Don't use it, please.")
  data class ModalBackHandler(
    val id: UUID,
    val onBackPressed: () -> Boolean
  )

  /**
   * Lets an open modal handle back until the returned function is called. Each registration is
   * removed by identity, so modals may close in any order: removing only the top one leaked the
   * others, and a leaked handler kept swallowing back on every screen.
   */
  @Suppress("DEPRECATION")
  @Synchronized
  fun registerModalBack(id: UUID, onBack: () -> Unit): () -> Unit {
    val handler = ModalBackHandler(id) {
      onBack()
      true
    }
    modalBackHandling.add(handler)
    return { synchronized(this) { modalBackHandling.remove(handler) } }
  }

  @Deprecated("Legacy code. Don't use it, please.")
  fun lastModalBackHandlerId(): UUID? {
    return if (modalBackHandling.isEmpty()) {
      null
    } else {
      modalBackHandling.peek().id
    }
  }

  @Synchronized
  fun navigateTo(screen: Screen) {
    lastEntry?.let { backStack.push(it) }
    val current = currentEntry
    // Navigating to the screen that's already shown keeps it as it is (no new visit, no
    // transition), like before entries existed; back from it is then a visual no-op too.
    switchTo(if (current?.screen == screen) current else NavEntry(screen = screen, id = nextId++))
  }

  @Synchronized
  fun backStackEmpty(): Boolean = backStack.empty()

  @Deprecated("Legacy code. Don't use it, please.")
  fun onBackPressed(): Boolean {
    if (modalBackHandling.isNotEmpty()) {
      return modalBackHandling.peek().onBackPressed()
    }
    return back()
  }

  @Synchronized
  fun back(): Boolean {
    if (!backStack.empty()) {
      currentScreen?.let { beforeBack[it]?.invoke() }
      switchTo(backStack.pop())
      return true
    }
    return false
  }

  /**
   * True when back is handled inside the app (a modal, a screen override or the back stack);
   * false when it should go to the system (leave the app). Observable from composition.
   */
  @Suppress("DEPRECATION")
  fun handlesBack(): Boolean {
    backStateVersion // subscribe
    return modalBackHandling.isNotEmpty() || !backStack.empty()
  }

  /** True while a legacy modal handles back. Observable from composition. */
  @Suppress("DEPRECATION")
  fun hasOpenModal(): Boolean {
    backStateVersion // subscribe
    return modalBackHandling.isNotEmpty()
  }

  /**
   * The entry back would return to, when back simply pops the stack: no modal and no screen
   * override can intercept it. Only then can the back gesture preview the previous screen.
   */
  @Suppress("DEPRECATION")
  @Synchronized
  fun predictiveBackTarget(): NavEntry? {
    if (modalBackHandling.isNotEmpty()) return null
    return if (backStack.empty()) null else backStack.peek()
  }

  /**
   * True while [entry] is shown or can still be returned to.
   * Screen-scoped state of entries for which this is false can be released.
   */
  @Synchronized
  fun isAlive(entry: NavEntry): Boolean =
    entry === currentEntry || entry === lastEntry || backStack.any { it === entry }

  private fun switchTo(entry: NavEntry) {
    lastEntry = entry
    currentEntry = entry
    pruneSelections()
  }

  @Synchronized
  fun resetBackStack() {
    backStack.clear()
    lastEntry = null
    pruneSelections()
  }

  /** Ids of the entries that are shown or can still be returned to. */
  @Synchronized
  fun liveEntryIds(): Set<Long> =
    (backStack.map { it.id } + listOfNotNull(currentEntry?.id, lastEntry?.id)).toSet()

  // --- Transaction selections (ARCH-03) ---

  private val selections = ConcurrentHashMap<UUID, List<Transaction>>()

  /**
   * Keeps a list of transactions chosen on the Reports or pie chart screen for the screen being
   * opened, and returns the small key that goes into its arguments instead of the list. The list
   * is held while a screen using the key is on the back stack, and is not saved: after the process
   * died the screens that needed it are not restored.
   */
  fun holdTransactions(transactions: List<Transaction>): UUID {
    // The key comes from the transactions' ids, so opening the same selection twice (a repeated tap)
    // gives equal screens, which [navigateTo] treats as one visit.
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    transactions.forEach { digest.update(it.id.toString().toByteArray()) }
    val id = UUID.nameUUIDFromBytes(digest.digest())
    selections[id] = transactions
    return id
  }

  fun heldTransactions(id: UUID?): List<Transaction> = id?.let { selections[it] }.orEmpty()

  @Synchronized
  private fun pruneSelections() {
    val used = (backStack.map { it.screen } + listOfNotNull(currentScreen)).mapNotNull { it.selectionId() }.toSet()
    selections.keys.retainAll(used)
  }

  // --- Saved back stack (ARCH-03) ---

  @Serializable
  private class SavedEntry(val id: Long, val screen: Screen)

  @Serializable
  private class SavedStack(val entries: List<SavedEntry>, val nextId: Long)

  /** The back stack as text of ids and primitives, for the Activity's saved state. Null when empty. */
  @Synchronized
  fun saveState(): String? {
    val entries = (backStack.toList() + listOfNotNull(currentEntry)).takeLast(MAX_SAVED_ENTRIES)
    if (entries.isEmpty()) return null
    return ScreenJson.encodeToString(SavedStack(entries.map { SavedEntry(it.id, it.screen) }, nextId))
  }

  /**
   * Replaces the back stack with a saved one, keeping the entries' ids so their saved state is
   * found again. Everything from the first screen whose selection is gone is dropped. Returns
   * false (and changes nothing) when the text is unusable or nothing is left.
   */
  @Synchronized
  @Suppress("TooGenericExceptionCaught")
  fun restoreState(saved: String): Boolean {
    val stack = try {
      ScreenJson.decodeFromString<SavedStack>(saved)
    } catch (e: Exception) {
      null
    }
    val usable = stack?.entries.orEmpty().takeWhile { entry ->
      entry.screen.selectionId()?.let { selections.containsKey(it) } ?: true
    }
    if (stack == null || usable.isEmpty()) return false
    backStack.clear()
    usable.dropLast(1).forEach { backStack.push(NavEntry(it.screen, it.id)) }
    nextId = maxOf(nextId, stack.nextId, usable.maxOf { it.id } + 1)
    switchTo(usable.last().let { NavEntry(it.screen, it.id) })
    pruneSelections()
    return true
  }

  private fun Screen.selectionId(): UUID? = when (this) {
    is TransactionsScreen -> selectionId
    is PieChartStatisticScreen -> selectionId
    else -> null
  }

  private companion object {
    const val MAX_SAVED_ENTRIES = 50
  }
}

/** A [Stack] that reports every change, so back-handling state can be observed. */
private class ObservableStack<T>(private val onChange: () -> Unit) : Stack<T>() {
  override fun push(item: T): T = super.push(item).also { onChange() }

  @Synchronized
  override fun pop(): T = super.pop().also { onChange() }

  @Synchronized
  override fun add(element: T): Boolean = super.add(element).also { onChange() }

  override fun remove(element: T): Boolean = super.remove(element).also { onChange() }

  @Synchronized
  override fun removeAt(index: Int): T = super.removeAt(index).also { onChange() }

  override fun clear() {
    super.clear()
    onChange()
  }
}

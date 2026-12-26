/*
 * Controller input for desktop.
 *
 * The canonical event model (XboxButton / ControllerDirection / ControllerEvent) comes from
 * NuvioDeck (https://github.com/kllakm/NuvioDeck, GPLv3). Poll Xbox and XInput-compatible pads
 * through XInput 1.4 / 1.3 / 9.1.0 and feed the events to [ControllerManager].
 *
 * XInput reports the pad to every process, so input is dropped while
 * another application is in front (see [ForegroundGate]).
 */
package com.nuvio.app.controller

import co.touchlab.kermit.Logger
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.ptr.IntByReference
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

internal object DesktopControllerInput {
    private val log = Logger.withTag("ControllerInput")

    private const val POLL_INTERVAL_MS = 8L
    private const val FOREGROUND_CHECK_INTERVAL_MS = 100L
    private const val RESCAN_INTERVAL_MS = 1_000L
    private const val REPEAT_FIRST_DELAY_MS = 320L
    private const val REPEAT_INTERVAL_MS = 105L

    /**
     * Left stick -> focus direction. Two thresholds give the stick hysteresis: a direction starts
     * once the axis crosses [STICK_ENTER_DEADZONE] and only stops below [STICK_EXIT_DEADZONE], so a
     * stick resting near the threshold cannot chatter between two items.
     */
    private const val STICK_ENTER_DEADZONE = 0.50f
    private const val STICK_EXIT_DEADZONE = 0.32f
    private const val ANALOG_SCROLL_DEADZONE = 0.28f

    private val started = AtomicBoolean(false)

    @Volatile
    private var running = false

    private var worker: Thread? = null

    fun start() {
        if (!started.compareAndSet(false, true)) return
        running = true
        worker = Thread(
            {
                runCatching {
                    runXInputLoop()
                }.onFailure { log.e(it) { "controller poller failed" } }
            },
            "NuvioControllerInput",
        ).apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY - 1
            start()
        }
    }

    fun stop() {
        running = false
        worker?.interrupt()
        worker = null
        started.set(false)
    }

    // ------------------------------------------------------------------ shared state machine

    /**
     * Edge detection + auto-repeat for a single pad.
     *
     * Each connected pad keeps its own state: merging raw button/direction sets before edge
     * detection would let a held input on one pad mask the same input on another, which made a
     * second controller look dead until the first one was touched.
     */
    internal class PadState(
        private val dispatch: (ControllerEvent) -> Unit = ControllerManager::dispatchEvent,
    ) {
        private val heldDirections = HashMap<ControllerDirection, Long>()
        private val repeatAt = HashMap<ControllerDirection, Long>()
        private val heldButtons = HashSet<XboxButton>()

        // Input that was already held when the app came back to the front. It is ignored until
        // released, so a button pressed for another app does not fire here on the way back.
        private val suppressedDirections = HashSet<ControllerDirection>()
        private val suppressedButtons = HashSet<XboxButton>()

        fun update(
            directions: Set<ControllerDirection>,
            buttons: Set<XboxButton>,
            now: Long,
        ) {
            for (direction in ControllerDirection.entries) {
                val pressed = direction in directions
                if (direction in suppressedDirections) {
                    if (!pressed) suppressedDirections.remove(direction)
                    continue
                }
                val previous = heldDirections[direction]
                if (pressed) {
                    if (previous == null) {
                        heldDirections[direction] = now
                        repeatAt[direction] = now + REPEAT_FIRST_DELAY_MS
                        dispatch(ControllerEvent.Navigate(direction, isRepeat = false))
                    } else if (now >= (repeatAt[direction] ?: Long.MAX_VALUE)) {
                        repeatAt[direction] = now + REPEAT_INTERVAL_MS
                        dispatch(ControllerEvent.Navigate(direction, isRepeat = true))
                    }
                } else {
                    heldDirections.remove(direction)
                    repeatAt.remove(direction)
                }
            }

            for (button in XboxButton.entries) {
                val pressed = button in buttons
                if (button in suppressedButtons) {
                    if (!pressed) suppressedButtons.remove(button)
                    continue
                }
                if (pressed && heldButtons.add(button)) {
                    dispatch(ControllerEvent.ButtonPressed(button))
                } else if (!pressed && heldButtons.remove(button)) {
                    dispatch(ControllerEvent.ButtonReleased(button))
                }
            }
        }

        /** Releases every button the app was told is held, so nothing stays pressed, then resets. */
        fun releaseAll() {
            heldButtons.forEach { dispatch(ControllerEvent.ButtonReleased(it)) }
            reset()
        }

        /** Ignores the given held input until it is released. */
        fun suppressHeld(directions: Set<ControllerDirection>, buttons: Set<XboxButton>) {
            reset()
            suppressedDirections += directions
            suppressedButtons += buttons
        }

        fun reset() {
            heldDirections.clear()
            repeatAt.clear()
            heldButtons.clear()
            suppressedDirections.clear()
            suppressedButtons.clear()
        }

        /** Directions currently held from the previous poll, used for stick hysteresis. */
        fun activeDirections(): Set<ControllerDirection> = heldDirections.keys + suppressedDirections
    }

    /** Right-stick scrolling, shared by all pads (the strongest deflection wins). */
    internal class AnalogScrollState(
        private val dispatch: (ControllerEvent) -> Unit = ControllerManager::dispatchEvent,
    ) {
        private var lastSentAt = 0L
        private var waitForCenter = false

        fun update(analogDx: Float, analogDy: Float, now: Long) {
            val moving = abs(analogDx) > 0.01f || abs(analogDy) > 0.01f
            if (waitForCenter) {
                if (!moving) waitForCenter = false
                return
            }
            if (moving) {
                dispatch(ControllerEvent.AnalogScroll(analogDx, analogDy))
                lastSentAt = now
            } else if (now - lastSentAt < 120L) {
                dispatch(ControllerEvent.AnalogScroll(0f, 0f))
            }
        }

        /** Ends a scroll in progress. */
        fun stop() {
            if (lastSentAt != 0L) dispatch(ControllerEvent.AnalogScroll(0f, 0f))
            lastSentAt = 0L
        }

        /** Ignores the stick until it has been back at rest once. */
        fun suppressUntilCentered() {
            waitForCenter = true
        }
    }

    /**
     * Keeps a pad from driving the app while another application is in front, where a game would
     * otherwise also pause, seek or close the player.
     */
    internal class ForegroundGate {
        private var inForeground = true

        fun pauseIfDisabled(pads: Collection<PadState>, analog: AnalogScrollState): Boolean {
            if (controllerInputEnabled) return false
            onBackground(pads, analog)
            if (ControllerManager.isControllerActive.value) ControllerManager.forceDeactivateController()
            return true
        }

        /** Returns whether this poll's input should reach the app. */
        fun allow(
            foreground: Boolean,
            pad: PadState,
            analog: AnalogScrollState,
            directions: Set<ControllerDirection>,
            buttons: Set<XboxButton>,
        ): Boolean {
            if (!foreground) {
                if (inForeground) {
                    pad.releaseAll()
                    analog.stop()
                    inForeground = false
                }
                return false
            }
            if (!inForeground) {
                pad.suppressHeld(directions, buttons)
                analog.suppressUntilCentered()
                inForeground = true
            }
            return true
        }

        /**
         * Transitions the gate into the background, releasing held buttons across every connected
         * pad and stopping right-stick scroll once.
         */
        fun onBackground(pads: Collection<PadState>, analog: AnalogScrollState) {
            if (!inForeground) return
            pads.forEach { it.releaseAll() }
            analog.stop()
            inForeground = false
        }

        /**
         * Transitions the gate back into the foreground. Returns true on the transition tick so
         * each connected pad can suppress inputs that were already held for another app.
         */
        fun onForeground(analog: AnalogScrollState): Boolean {
            if (inForeground) return false
            analog.suppressUntilCentered()
            inForeground = true
            return true
        }
    }

    private fun directionsFromAxes(
        x: Float,
        y: Float,
        active: Set<ControllerDirection> = emptySet(),
    ): Set<ControllerDirection> {
        val result = HashSet<ControllerDirection>(2)
        // Held axes get the lower release threshold so the direction does not flicker at the edge.
        val thresholdX = if (ControllerDirection.Left in active || ControllerDirection.Right in active) {
            STICK_EXIT_DEADZONE
        } else {
            STICK_ENTER_DEADZONE
        }
        val thresholdY = if (ControllerDirection.Up in active || ControllerDirection.Down in active) {
            STICK_EXIT_DEADZONE
        } else {
            STICK_ENTER_DEADZONE
        }
        if (y <= -thresholdY) result += ControllerDirection.Up
        if (y >= thresholdY) result += ControllerDirection.Down
        if (x <= -thresholdX) result += ControllerDirection.Left
        if (x >= thresholdX) result += ControllerDirection.Right
        return result
    }

    private fun sleepQuietly() {
        try {
            Thread.sleep(POLL_INTERVAL_MS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    // ------------------------------------------------------------------ Windows: XInput

    @Structure.FieldOrder(
        "wButtons",
        "bLeftTrigger",
        "bRightTrigger",
        "sThumbLX",
        "sThumbLY",
        "sThumbRX",
        "sThumbRY",
    )
    class XInputGamepad : Structure() {
        @JvmField var wButtons: Short = 0
        @JvmField var bLeftTrigger: Byte = 0
        @JvmField var bRightTrigger: Byte = 0
        @JvmField var sThumbLX: Short = 0
        @JvmField var sThumbLY: Short = 0
        @JvmField var sThumbRX: Short = 0
        @JvmField var sThumbRY: Short = 0
    }

    @Structure.FieldOrder("dwPacketNumber", "gamepad")
    class XInputState : Structure() {
        @JvmField var dwPacketNumber: Int = 0
        @JvmField var gamepad: XInputGamepad = XInputGamepad()
    }

    interface XInputLibrary : Library {
        fun XInputGetState(dwUserIndex: Int, state: XInputState): Int
    }

    interface User32Library : Library {
        fun GetForegroundWindow(): Pointer?
        fun GetWindowThreadProcessId(hWnd: Pointer, lpdwProcessId: IntByReference): Int
        fun IsIconic(hWnd: Pointer): Boolean
    }

    private val user32: User32Library? by lazy {
        runCatching { Native.load("user32", User32Library::class.java) }
            .onFailure { log.w(it) { "user32 not available - controller input is not limited to the foreground" } }
            .getOrNull()
    }

    private val currentProcessId = ProcessHandle.current().pid()

    /**
     * True when the window in front belongs to this process (the app window, or the player that is
     * embedded in it as a child window) and is not minimised: minimising can leave the app's window
     * as the foreground window until something else is activated. Without user32 the input is never
     * dropped.
     */
    private fun isAppInForeground(): Boolean {
        val library = user32 ?: return true
        val window = runCatching { library.GetForegroundWindow() }.getOrNull() ?: return false
        val processId = IntByReference()
        val thread = runCatching { library.GetWindowThreadProcessId(window, processId) }.getOrDefault(0)
        if (thread == 0) return true
        if (processId.value.toLong() != currentProcessId) return false
        return !runCatching { library.IsIconic(window) }.getOrDefault(false)
    }

    private const val ERROR_DEVICE_NOT_CONNECTED = 1167
    private const val USER_INDEXES = 4

    private const val DPAD_UP = 0x0001
    private const val DPAD_DOWN = 0x0002
    private const val DPAD_LEFT = 0x0004
    private const val DPAD_RIGHT = 0x0008
    private const val BUTTON_START = 0x0010
    private const val BUTTON_BACK = 0x0020
    private const val BUTTON_LEFT_THUMB = 0x0040
    private const val BUTTON_RIGHT_THUMB = 0x0080
    private const val BUTTON_LB = 0x0100
    private const val BUTTON_RB = 0x0200
    private const val BUTTON_A = 0x1000
    private const val BUTTON_B = 0x2000
    private const val BUTTON_X = 0x4000
    private const val BUTTON_Y = 0x8000

    private fun loadXInput(): XInputLibrary? {
        for (name in listOf("xinput1_4", "xinput1_3", "xinput9_1_0")) {
            runCatching { Native.load(name, XInputLibrary::class.java) }
                .onSuccess {
                    log.i { "XInput loaded ($name)" }
                    return it
                }
        }
        log.w { "no XInput DLL found - controller disabled" }
        return null
    }

    private fun runXInputLoop() {
        val xinput = loadXInput() ?: return
        val state = XInputState()
        val input = PadState()
        val pads = listOf(input)
        val analog = AnalogScrollState()
        val gate = ForegroundGate()
        var connectedIndex = -1
        var rescanAt = 0L

        while (running && !Thread.currentThread().isInterrupted) {
            if (gate.pauseIfDisabled(pads, analog)) {
                Thread.sleep(FOREGROUND_CHECK_INTERVAL_MS)
                continue
            }
            val now = System.currentTimeMillis()

            if (connectedIndex == -1) {
                if (now < rescanAt) {
                    runCatching { Thread.sleep((rescanAt - now).coerceIn(1L, RESCAN_INTERVAL_MS)) }
                    continue
                }
                rescanAt = now + RESCAN_INTERVAL_MS
                connectedIndex = (0 until USER_INDEXES).firstOrNull {
                    runCatching { xinput.XInputGetState(it, state) }.getOrDefault(1) == 0
                } ?: -1
                if (connectedIndex == -1) continue
                input.reset()
                ControllerManager.updateConnectedCount(1)
                log.i { "controller connected (xinput $connectedIndex)" }
            }

            val rc = runCatching { xinput.XInputGetState(connectedIndex, state) }
                .getOrDefault(ERROR_DEVICE_NOT_CONNECTED)
            if (rc != 0) {
                if (rc == ERROR_DEVICE_NOT_CONNECTED) {
                    log.i { "controller disconnected" }
                    input.releaseAll()
                    analog.stop()
                    ControllerManager.updateConnectedCount(0)
                    connectedIndex = -1
                }
                sleepQuietly()
                continue
            }

            val pad = state.gamepad
            val buttonsMask = pad.wButtons.toInt() and 0xFFFF
            val thumbLx = pad.sThumbLX / 32768f
            val thumbLy = pad.sThumbLY / 32768f
            val thumbRx = pad.sThumbRX / 32768f
            val thumbRy = pad.sThumbRY / 32768f
            val lt = (pad.bLeftTrigger.toInt() and 0xFF) / 255f
            val rt = (pad.bRightTrigger.toInt() and 0xFF) / 255f

            val directions = HashSet(directionsFromAxes(thumbLx, -thumbLy, input.activeDirections()))
            if (buttonsMask and DPAD_UP != 0) directions += ControllerDirection.Up
            if (buttonsMask and DPAD_DOWN != 0) directions += ControllerDirection.Down
            if (buttonsMask and DPAD_LEFT != 0) directions += ControllerDirection.Left
            if (buttonsMask and DPAD_RIGHT != 0) directions += ControllerDirection.Right

            val buttons = HashSet<XboxButton>()
            if (buttonsMask and BUTTON_A != 0) buttons += XboxButton.A
            if (buttonsMask and BUTTON_B != 0) buttons += XboxButton.B
            if (buttonsMask and BUTTON_X != 0) buttons += XboxButton.X
            if (buttonsMask and BUTTON_Y != 0) buttons += XboxButton.Y
            if (buttonsMask and BUTTON_LB != 0) buttons += XboxButton.LB
            if (buttonsMask and BUTTON_RB != 0) buttons += XboxButton.RB
            if (buttonsMask and BUTTON_START != 0) buttons += XboxButton.Menu
            if (buttonsMask and BUTTON_BACK != 0) buttons += XboxButton.View
            if (buttonsMask and BUTTON_LEFT_THUMB != 0) buttons += XboxButton.LS
            if (buttonsMask and BUTTON_RIGHT_THUMB != 0) buttons += XboxButton.RS
            if (lt >= 0.55f) buttons += XboxButton.LT
            if (rt >= 0.55f) buttons += XboxButton.RT

            // Right stick drives smooth scrolling.
            val ax = thumbRx.takeIf { abs(it) >= ANALOG_SCROLL_DEADZONE } ?: 0f
            val ay = thumbRy.takeIf { abs(it) >= ANALOG_SCROLL_DEADZONE } ?: 0f

            if (gate.allow(isAppInForeground(), input, analog, directions, buttons)) {
                input.update(directions, buttons, now)
                analog.update(ax, -ay, now)
            }
            Thread.sleep(POLL_INTERVAL_MS.coerceAtLeast(1L))
        }
    }
}

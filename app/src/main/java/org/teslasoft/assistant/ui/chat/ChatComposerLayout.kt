/*
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.teslasoft.assistant.ui.chat

import android.content.Context
import android.os.Parcel
import android.os.Parcelable
import android.text.Editable
import android.text.TextWatcher
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.View.BaseSavedState
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.teslasoft.assistant.R
import org.teslasoft.assistant.util.WindowInsetsUtil
import kotlin.math.max

/**
 * Owns the geometry of the one live composer/editor.
 *
 * With an empty, inactive draft the editor is placed in the bottom control row
 * between the Add side and the microphone/send side. Focusing it promotes that
 * same editor above the controls, where it grows naturally to eight lines.
 * Expanded mode then gives that same editor the available chat height.
 */
class ChatComposerLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : ConstraintLayout(context, attrs, defStyleAttr) {

    private lateinit var composerContent: LinearLayout
    private lateinit var composerControls: LinearLayout
    private lateinit var messageInput: EditText
    private lateinit var btnExpand: ImageButton
    private lateinit var btnCollapse: ImageButton
    private lateinit var controlsSpacer: View

    private var expanded = false
    private var active = false
    private var movingFocusedEditor = false
    private var expansionListener: ((Boolean) -> Unit)? = null
    private var beforeResize: (() -> Unit)? = null
    private var afterResize: (() -> Unit)? = null
    var onEditingStarted: (() -> Unit)? = null

    private val edgeMargin = dp(8)
    private val textBottomGap = dp(4)

    /** The editor's own bottom padding while it sits above the control row,
     * captured from the layout's authored value and restored when the
     * editor returns to the single-line control row. Trimmed relative to
     * that authored value so the gap above the icon row is tighter once the
     * editor is promoted. */
    private var controlsBottomPadding = 0
    private var contentBottomPadding = 0

    override fun onFinishInflate() {
        super.onFinishInflate()
        background?.let { background = org.teslasoft.assistant.theme.PaletteEdge.decorate(context, it, input = true) }
        composerContent = findViewById(R.id.composer_content)
        composerControls = findViewById(R.id.composer_controls)
        messageInput = findViewById(R.id.message_input)
        btnExpand = findViewById(R.id.btn_expand_content)
        btnCollapse = findViewById(R.id.btn_collapse_content)
        controlsSpacer = findViewById(R.id.composer_controls_spacer)

        active = messageInput.text?.isNotBlank() == true
        controlsBottomPadding = messageInput.paddingBottom
        contentBottomPadding = dp(4)

        messageInput.setOnFocusChangeListener { _, hasFocus ->
            if (movingFocusedEditor) return@setOnFocusChangeListener
            if (hasFocus) {
                onEditingStarted?.invoke()
                active = true
                // Reparenting the EditText inside this focus callback interrupts
                // the tap that acquired focus, so the IME may never receive the
                // first request. Let that input event finish, then promote the
                // same focused editor and keep the keyboard request attached to it.
                messageInput.post {
                    if (!messageInput.hasFocus()) return@post
                    movingFocusedEditor = true
                    try {
                        applyMode()
                        messageInput.requestFocus()
                    } finally {
                        movingFocusedEditor = false
                    }
                    ViewCompat.getWindowInsetsController(messageInput)
                        ?.show(WindowInsetsCompat.Type.ime())
                }
                return@setOnFocusChangeListener
            } else if (messageInput.text.isNullOrBlank()) {
                active = false
            }
            applyMode()
        }
        messageInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (!s.isNullOrBlank()) active = true
                if (s.isNullOrBlank() && !messageInput.hasFocus()) active = false
                updateExpandVisibility()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        btnExpand.setOnClickListener { setExpanded(true) }
        btnCollapse.setOnClickListener { setExpanded(false) }
        applyMode()
    }

    /** Reports expansion state to ChatActivity so the existing bottom/inset
     * owner can give the same composer view the available chat height. */
    fun setExpansionListener(listener: ((Boolean) -> Unit)?) {
        expansionListener = listener
        listener?.invoke(expanded)
    }

    /** Lets ChatActivity pin the transcript's current scroll anchor around a
     * composer mode change. The composer resizing (promoting, collapsing,
     * expanding) should never itself move already-visible transcript
     * content — only the keyboard's own arrival/departure should. `before`
     * runs synchronously right before this composer's geometry changes;
     * `after` runs once the resulting layout pass has settled. */
    fun setResizeAnchorListener(before: (() -> Unit)?, after: (() -> Unit)?) {
        beforeResize = before
        afterResize = after
    }

    fun isExpanded(): Boolean = expanded

    fun collapseIfExpanded(): Boolean {
        if (!expanded) return false
        setExpanded(false)
        return true
    }

    /** Sending ends the current editing gesture even while request preflight
     * continues. Keeping this inside the composer makes focus and IME ownership
     * explicit instead of relying on a text clear to happen later. */
    fun dismissImeForSend() {
        if (!::messageInput.isInitialized) return
        messageInput.clearFocus()
        ViewCompat.getWindowInsetsController(messageInput)?.hide(WindowInsetsCompat.Type.ime())
    }

    /** Once the draft has been committed and cleared, restore the compact
     * single-row composer in the same resize transaction used by every other
     * composer mode change. */
    fun resetAfterSend() {
        if (!::messageInput.isInitialized) return
        expanded = false
        active = false
        applyMode()
        expansionListener?.invoke(false)
    }

    /** A tap outside the composer while its draft is blank should return it
     * to the single-line control row instead of leaving an empty, promoted
     * editor focused. Expanded mode keeps its own explicit Collapse control
     * and is left alone here. */
    fun collapseIfEmptyOutsideTap(): Boolean {
        if (!::messageInput.isInitialized) return false
        if (expanded) return false
        if (!messageInput.hasFocus()) return false
        if (!messageInput.text.isNullOrBlank()) return false
        messageInput.clearFocus()
        ViewCompat.getWindowInsetsController(messageInput)?.hide(WindowInsetsCompat.Type.ime())
        return true
    }

    private fun setExpanded(value: Boolean) {
        if (expanded == value) return
        expanded = value
        active = true
        applyMode()
        expansionListener?.invoke(expanded)
        requestLayout()
    }

    private fun applyMode() {
        if (!::messageInput.isInitialized) return
        // Keyboard Chat Interaction Debugging (see ResizeTrace).
        ResizeTrace.resize("composer applyMode expanded=$expanded active=$active")
        beforeResize?.invoke()
        // removeView() synchronously reports focus loss before clearing the
        // editor's parent. A focus callback must not start another move while
        // that removal is still in progress, including during posted restore
        // and send/reset transitions (not just the initial focus tap).
        val wasMovingFocusedEditor = movingFocusedEditor
        val keepEditorFocus = messageInput.hasFocus() && (expanded || active)
        val selectionStart = messageInput.selectionStart
        val selectionEnd = messageInput.selectionEnd
        movingFocusedEditor = true
        // Taking a focused view out of its parent makes Android look for
        // another view to focus, and it picks the first one that accepts it,
        // which can be a message in the transcript. A focused message asks to
        // be scrolled into view and drags the conversation away from the
        // composer (chat-keyboard-behavior.md, rule 4). Holding the focus on
        // the composer itself for the length of the move means the editor is
        // not focused when it is taken out, so focus never leaves the
        // composer.
        val wasFocusable = isFocusable
        val wasFocusableInTouchMode = isFocusableInTouchMode
        if (keepEditorFocus) {
            isFocusable = true
            isFocusableInTouchMode = true
            requestFocus()
        }
        try {
            applyModeInternal()
            // Keep an existing editing gesture, but never focus a background
            // composer or reopen the keyboard when returning to compact mode.
            if (keepEditorFocus) {
                messageInput.requestFocus()
                // Regaining focus can move the caret to the end of the draft.
                if (selectionStart >= 0 && selectionEnd >= 0) {
                    val length = messageInput.length()
                    messageInput.setSelection(
                        selectionStart.coerceAtMost(length),
                        selectionEnd.coerceAtMost(length)
                    )
                }
            }
        } finally {
            if (keepEditorFocus) {
                isFocusableInTouchMode = wasFocusableInTouchMode
                isFocusable = wasFocusable
            }
            movingFocusedEditor = wasMovingFocusedEditor
        }
        afterResize?.let { after -> post { after.invoke() } }
    }

    private fun applyModeInternal() {
        if (expanded || active) {
            moveEditorToContent()
        } else {
            moveEditorToControls()
        }

        val contentParams = composerContent.layoutParams
        contentParams.height = if (expanded) 0 else ViewGroup.LayoutParams.WRAP_CONTENT
        composerContent.layoutParams = contentParams

        messageInput.gravity = if (expanded || active) {
            Gravity.TOP or Gravity.START
        } else {
            Gravity.CENTER_VERTICAL or Gravity.START
        }
        messageInput.maxLines = when {
            expanded -> Int.MAX_VALUE
            active -> 8
            else -> 1
        }
        messageInput.isScrollContainer = expanded || active
        btnCollapse.visibility = if (expanded) View.VISIBLE else View.GONE
        updateExpandVisibility()
    }

    private fun moveEditorToContent() {
        controlsSpacer.visibility = View.VISIBLE
        if (messageInput.parent !== composerContent) {
            (messageInput.parent as? ViewGroup)?.removeView(messageInput)
            composerContent.addView(messageInput, 0)
        }
        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            if (expanded) 0 else ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            weight = if (expanded) 1f else 0f
            gravity = Gravity.TOP
            setMargins(edgeMargin, if (expanded) collapseClearance() else 0, edgeMargin, textBottomGap)
        }
        messageInput.layoutParams = params
        messageInput.setPadding(
            messageInput.paddingLeft,
            messageInput.paddingTop,
            messageInput.paddingRight,
            contentBottomPadding
        )
    }

    /** Expanded, the text starts on the line below the Collapse Content
     *  icon in the upper-right corner instead of running under it. Taken
     *  from the icon's own placement and size, so a style change moves both. */
    private fun collapseClearance(): Int {
        val params = btnCollapse.layoutParams as? MarginLayoutParams ?: return 0
        val iconBottom = params.topMargin + params.height.coerceAtLeast(0)
        return (iconBottom - messageInput.paddingTop).coerceAtLeast(0)
    }

    private fun moveEditorToControls() {
        controlsSpacer.visibility = View.GONE
        if (messageInput.parent !== composerControls) {
            (messageInput.parent as? ViewGroup)?.removeView(messageInput)
            val persistent = composerControls.findViewById<View>(R.id.btn_persistent_includes)
            val insertionIndex = if (persistent != null) {
                composerControls.indexOfChild(persistent) + 1
            } else {
                1
            }
            composerControls.addView(messageInput, insertionIndex)
        }
        val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            weight = 1f
            gravity = Gravity.CENTER_VERTICAL
        }
        messageInput.layoutParams = params
        messageInput.setPadding(
            messageInput.paddingLeft,
            messageInput.paddingTop,
            messageInput.paddingRight,
            controlsBottomPadding
        )
    }

    private fun updateExpandVisibility() {
        if (!::messageInput.isInitialized) return
        btnExpand.visibility =
            if (!expanded && active) {
                View.VISIBLE
            } else {
                View.GONE
            }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onSaveInstanceState(): Parcelable {
        val state = SavedState(super.onSaveInstanceState())
        state.expanded = expanded
        state.active = active
        return state
    }

    override fun onRestoreInstanceState(state: Parcelable?) {
        if (state is SavedState) {
            super.onRestoreInstanceState(state.superState)
            expanded = state.expanded
            active = state.active
            if (::messageInput.isInitialized) {
                // ViewGroup is still walking the saved child hierarchy while this
                // callback runs. Moving the editor to its restored mode here can
                // race that traversal and make addView() see the editor's previous
                // parent even after removeView(), crashing activity recreation.
                // Run the reparenting after the complete hierarchy restore instead.
                post {
                    if (!::messageInput.isInitialized) return@post
                    applyMode()
                    expansionListener?.invoke(expanded)
                }
            }
        } else {
            super.onRestoreInstanceState(state)
        }
    }

    private class SavedState : BaseSavedState {
        var expanded: Boolean = false
        var active: Boolean = false

        constructor(superState: Parcelable?) : super(superState)

        private constructor(source: Parcel) : super(source) {
            expanded = source.readInt() != 0
            active = source.readInt() != 0
        }

        override fun writeToParcel(out: Parcel, flags: Int) {
            super.writeToParcel(out, flags)
            out.writeInt(if (expanded) 1 else 0)
            out.writeInt(if (active) 1 else 0)
        }

        companion object {
            @JvmField
            val CREATOR: Parcelable.Creator<SavedState> =
                object : Parcelable.Creator<SavedState> {
                    override fun createFromParcel(source: Parcel): SavedState = SavedState(source)
                    override fun newArray(size: Int): Array<SavedState?> = arrayOfNulls(size)
                }
        }
    }
}

/**
 * Owns the chat screen's explicit bottom inset for edge-to-edge layout: the
 * larger of the navigation-bar or software-keyboard inset. ChatActivity keeps
 * adjustResize in the manifest as the AndroidX backward-compatibility signal,
 * especially for API 29 and earlier where compat IME reporting is approximate.
 *
 * The ownership contract also makes the old keyboard_frame/messages navigation
 * padding calls inert before they can install a competing listener or duplicate
 * the same bottom system-bar space.
 */
class ChatImeInsetLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr),
    WindowInsetsUtil.Companion.NavigationInsetOwner {

    private val baseLeft = paddingLeft
    private val baseTop = paddingTop
    private val baseRight = paddingRight
    private val baseBottom = paddingBottom

    /**
     * Reports that the keyboard is about to arrive or leave, immediately
     * before this container takes up or gives back that space and the chat
     * viewport above it resizes.
     *
     * ChatActivity uses the callback to note where the conversation is
     * sitting while the viewport still has its old size, so it can hold the
     * same content against the composer's top edge across the change. This is
     * the last moment that geometry can be read.
     *
     * `keyboardOpen` is the state the change is moving to, not the one it is
     * leaving. `retreating` says the keyboard is on its way out: a close can
     * take several frames, and the early ones still report the keyboard as
     * present, so `keyboardOpen` alone cannot tell an arrival from a close in
     * progress.
     */
    var onBottomInsetChanging: ((keyboardOpen: Boolean, retreating: Boolean) -> Unit)? = null

    /**
     * Whether the software keyboard is currently taking space.
     *
     * An open keyboard means the user is holding a place in the conversation,
     * so ChatActivity leaves the transcript alone for as long as this is true:
     * a reply arriving or growing does not move it. Their own scrolling is
     * unaffected.
     */
    var isKeyboardOpen: Boolean = false
        private set

    /** Tracked on every inset pass, not only the ones that change padding, so
     *  the reported direction cannot miss a frame. */
    private var lastImeBottom = 0

    init {
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            applyBottomInsets(insets)
        }
    }

    // Kept in compat form so the same handler can be exercised on API 28;
    // converting synthetic test insets to platform insets loses the IME type.
    internal fun applyBottomInsets(insets: WindowInsetsCompat): WindowInsetsCompat {
        val navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
        val imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
        val targetBottom = baseBottom + max(navBottom, imeBottom)
        val retreating = imeBottom < lastImeBottom
        // Record each actual keyboard inset step (opening or closing) before
        // adjusting the host. Padding-only changes remain separate events.
        if (imeBottom != lastImeBottom) {
            ResizeTrace.keyboardInsetChanged(lastImeBottom, imeBottom, navBottom, paddingBottom, targetBottom)
        } else if (paddingBottom != targetBottom) {
            ResizeTrace.resize("insets ime=$imeBottom nav=$navBottom padding ${paddingBottom}->$targetBottom retreating=$retreating")
        }
        lastImeBottom = imeBottom
        isKeyboardOpen = imeBottom > 0

        if (paddingBottom != targetBottom) {
            onBottomInsetChanging?.invoke(isKeyboardOpen, retreating)
            setPadding(baseLeft, baseTop, baseRight, targetBottom)
        }
        return insets
    }

    override fun ownsNavigationInsetFor(viewId: Int): Boolean =
        viewId == R.id.keyboard_frame || viewId == R.id.messages

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ViewCompat.requestApplyInsets(this)
    }
}

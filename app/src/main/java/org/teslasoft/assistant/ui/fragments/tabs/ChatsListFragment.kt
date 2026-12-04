/**************************************************************************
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
 **************************************************************************/

package org.teslasoft.assistant.ui.fragments.tabs

import org.teslasoft.assistant.ui.style.UiAppearance

import org.teslasoft.assistant.preferences.damaged.DamagedChatOperation
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.Toast
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.util.Pair
import androidx.core.view.ViewCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.ui.activities.ChatActivity
import org.teslasoft.assistant.ui.activities.SettingsActivity
import org.teslasoft.assistant.ui.adapters.ChatListAdapter
import org.teslasoft.assistant.ui.fragments.dialogs.AddChatDialogFragment
import org.teslasoft.assistant.conversation.ConversationMode
import org.teslasoft.assistant.conversation.NewConversationCoordinator
import org.teslasoft.assistant.conversation.PendingConversationState
import org.teslasoft.assistant.ui.util.ChatDeletePrompt
import org.teslasoft.assistant.ui.util.ChatDeletionRequestCoordinator
import org.teslasoft.assistant.util.Hash
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.math.abs
import androidx.core.net.toUri
import org.teslasoft.assistant.util.WindowInsetsUtil
import java.util.EnumSet
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import androidx.core.content.edit


class ChatsListFragment : Fragment(), ChatListAdapter.OnInteractionListener {

    private var adapter: ChatListAdapter? = null
    private var chatsList: RecyclerView? = null
    private var btnSettings: ImageButton? = null
    private var btnAdd: ExtendedFloatingActionButton? = null
    private var btnImport: FloatingActionButton? = null
    private var bgSearch: ConstraintLayout? = null
    private var fieldSearch: EditText? = null

    private var selectedFile: String = ""
    private var searchTerm: String = ""
    private var isAttached: Boolean = false
    private var isDestroyed: Boolean = false
    private var chats: ArrayList<HashMap<String, String>> = arrayListOf()
    private var selectionProjection: ArrayList<HashMap<String, String>> = arrayListOf()
    private var bulkSelect: Boolean = false

    private var bulkSelectContainer: ConstraintLayout? = null
    private var btnBulkSelectAll: ImageButton? = null
    private var btnBulkDeselectAll: ImageButton? = null
    private var btnBulkDelete: ImageButton? = null
    private var btnBulkRename: ImageButton? = null

    private var preferences: Preferences? = null

    private var mContext: Context? = null

    // The compact chat-list metadata is loaded on one worker. Individual row
    // previews are loaded lazily by ChatListAdapter instead of opening every
    // encrypted history during startup.
    private val chatListLoader = Executors.newSingleThreadExecutor { task ->
        Thread(task, "chat-list-loader")
    }
    private val chatListLoadGeneration = AtomicInteger(0)
    private val initialLoadInFlight = AtomicBoolean(false)
    private val initialLoadCompleted = AtomicBoolean(false)

    private val appearanceFlags: HashMap<String, Boolean> = hashMapOf(
        "debug_mode" to false,
        "amoled_pitch_black" to false,
        "hide_model_names" to false,
        "show_memory_status_on_chat_list" to true
    )

    private var chatListUpdatedListener: AddChatDialogFragment.StateChangesListener = object : AddChatDialogFragment.StateChangesListener {
        override fun onAdd(name: String, id: String, fromFile: Boolean) {
            initSettings()
            var launchPending = !fromFile

            if (fromFile && selectedFile.replace("null", "") != "") {
                val context = mContext ?: return
                val imported = ChatPreferences.getChatPreferences()
                    .importChatHistoryJson(context, id, selectedFile)
                val history = ChatPreferences.getChatPreferences()
                    .getChatByIdResult(context, id, DamagedChatOperation.CHAT_LIST).messages
                launchPending = history.isEmpty()
                val committed = imported && (history.isEmpty() ||
                    NewConversationCoordinator(context).commitPendingConversation(
                        PendingConversationState(id, name, ConversationMode.CHAT),
                        history
                    ).succeeded)
                if (!committed) {
                    Toast.makeText(context, R.string.new_conversation_create_failed, Toast.LENGTH_LONG).show()
                    return
                }
            }

            val i = Intent(
                mContext ?: return,
                ChatActivity::class.java
            ).setAction(Intent.ACTION_VIEW)

            i.putExtra("name", name)
            i.putExtra("chatId", id)
            i.putExtra("pendingConversation", launchPending)

            startActivity(i)
        }

        override fun onEdit(name: String, id: String, position: Int) {
            initSettings("edit", position)
        }

        override fun onError(fromFile: Boolean, position: Int) {
            Toast.makeText(mContext ?: return, R.string.chat_error_empty, Toast.LENGTH_SHORT).show()

            val chatDialogFragment: AddChatDialogFragment = AddChatDialogFragment.newInstance(false, "", fromFile, disableAutoName = false, saveChat = false, "", "", "", "", "", position)
            chatDialogFragment.setStateChangedListener(this)
            chatDialogFragment.show(parentFragmentManager.beginTransaction(), "AddChatDialog")
        }

        override fun onCanceled() {
            /* unused */
        }

        override fun onDelete(position: Int) {
            initSettings("delete", position)
        }

        override fun onDuplicate(position: Int) {
            Toast.makeText(mContext ?: return, R.string.chat_error_unique, Toast.LENGTH_SHORT).show()

            val chatDialogFragment: AddChatDialogFragment = AddChatDialogFragment.newInstance(false, "", fromFile = false, disableAutoName = false, saveChat = false, "", "", "", "", "", position)
            chatDialogFragment.setStateChangedListener(this)
            chatDialogFragment.show(parentFragmentManager.beginTransaction(), "AddChatDialog")
        }
    }

    override fun onAttach(context: Context) {
        isAttached = true
        isDestroyed = false
        mContext = context

        if (rootView != null) WindowInsetsUtil.adjustPaddings((mContext as Activity?) ?: return, rootView, R.id.root, EnumSet.of(WindowInsetsUtil.Companion.Flags.STATUS_BAR, WindowInsetsUtil.Companion.Flags.IGNORE_PADDINGS))
        super.onAttach(context)
    }

    override fun onDetach() {
        isAttached = false
        mContext = null
        super.onDetach()
    }

    override fun onDestroy() {
        isAttached = false
        isDestroyed = true
        chatListLoadGeneration.incrementAndGet()
        chatListLoader.shutdownNow()
        adapter?.dispose()
        mContext = null
        super.onDestroy()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_chats_list, container, false)
    }

    fun reloadAmoled(context: Context) {
        preferences = Preferences.getPreferences(context, "")
        if (!isDestroyed && isDarkThemeEnabled() && preferences?.getAmoledPitchBlack() == true) {
            btnSettings?.background = ResourcesCompat.getDrawable(context.resources?: return, R.drawable.btn_accent_tonal_amoled, context.theme)!!
            bgSearch?.background = ResourcesCompat.getDrawable(context.resources?: return, R.drawable.btn_accent_tonal_amoled, context.theme)!!
        } else {
            btnSettings?.background = getDisabledDrawable(ResourcesCompat.getDrawable(context.resources?: return, R.drawable.btn_accent_tonal, context.theme)!!)
            bgSearch?.background = getDisabledDrawable(ResourcesCompat.getDrawable(context.resources?: return, R.drawable.btn_accent_tonal, context.theme)!!)
        }
    }

    private var rootView: View? = null
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        rootView = view

        fileIntentLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult(), activityResultCallback)

        // Wire the UI SYNCHRONOUSLY. This used to hop through a watcher thread
        // (sleep-loop on isAttached, then runOnUiThread) — but onViewCreated
        // is GUARANTEED to run after onAttach, so the wait could never be
        // needed; all it did was leave the screen visible with NO click
        // listeners for a scheduling-dependent window (worst on cold start),
        // which is exactly the "New Chat does nothing on the first press
        // after opening the app" bug. It could also lose the whole init: the
        // watcher could wake between onAttach's isAttached=true and mContext
        // writes, making runOnUiThread a silent no-op — a dead screen for
        // that launch. The heavy part (parsing the chat list) already runs
        // on chatListLoader inside initSettings, so nothing slow returns to
        // the main thread here — listener wiring is findViewById + set.
        initUI(view)
        initLogics()
        initSettings(initialLoad = true)

        // If the process (or activity) was recreated while the New Chat /
        // rename dialog was open, the system restores that DialogFragment —
        // but its listener is wired only at the original show() site, so the
        // restored copy comes back unwired (its onStart would self-dismiss as
        // a last resort). Re-attach the listener here so the dialog SURVIVES
        // rotation/process death working, instead of quietly closing. Runs
        // before the dialog's onStart (this fragment precedes it in the
        // FragmentManager), so the self-dismiss never fires in this path.
        (parentFragmentManager.findFragmentByTag("AddChatDialog") as? AddChatDialogFragment)
            ?.setStateChangedListener(chatListUpdatedListener)
    }

    private fun initUI(view: View) {
        chatsList = view.findViewById(R.id.chats)
        btnSettings = view.findViewById(R.id.btn_settings_)
        btnImport = view.findViewById(R.id.btn_import)
        fieldSearch = view.findViewById(R.id.field_search)
        bgSearch = view.findViewById(R.id.bg_search)
        btnAdd = view.findViewById(R.id.btn_add)

        val host = (mContext as Activity?) ?: return
        WindowInsetsUtil.adjustPaddings(host, rootView, R.id.root, EnumSet.of(WindowInsetsUtil.Companion.Flags.STATUS_BAR, WindowInsetsUtil.Companion.Flags.IGNORE_PADDINGS))
        // On API 31+ adjustPaddings reads rootWindowInsets directly and
        // silently no-ops if the window is not attached yet. initUI now runs
        // synchronously in onViewCreated (pre-attach on a cold start), so
        // re-apply once the view is attached — View.post on an unattached
        // view runs right after attachment, and re-applying is idempotent
        // (absolute padding on 31+, cached-original on older).
        view.post {
            if (isAttached && !isDestroyed) {
                WindowInsetsUtil.adjustPaddings(host, rootView, R.id.root, EnumSet.of(WindowInsetsUtil.Companion.Flags.STATUS_BAR, WindowInsetsUtil.Companion.Flags.IGNORE_PADDINGS))
            }
        }

        bulkSelectContainer = view.findViewById(R.id.bulk_actions_container)
        btnBulkSelectAll = view.findViewById(R.id.btn_bulk_select_all)
        btnBulkDeselectAll = view.findViewById(R.id.btn_bulk_deselect_all)
        btnBulkDelete = view.findViewById(R.id.btn_bulk_delete)
        btnBulkRename = view.findViewById(R.id.btn_bulk_edit)

        bulkSelectContainer?.visibility = View.GONE
        fieldSearch?.isEnabled = true

        chatsList?.setLayoutManager(LinearLayoutManager(mContext ?: return))

        val itemTouchHelper = ItemTouchHelper(itemTouchCallback)
        itemTouchHelper.attachToRecyclerView(chatsList)

        reloadAmoled(mContext ?: return)
    }

    private val itemTouchCallback = object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {
        override fun onMove(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
            return false
        }

        override fun onSwiped(viewHolder: RecyclerView.ViewHolder, swipeDir: Int) {
            val position = viewHolder.bindingAdapterPosition
            if (position == RecyclerView.NO_POSITION) return
            val target = chats.getOrNull(position)

            viewHolder.itemView.post {
                adapter?.notifyItemChanged(position)

                if (swipeDir == ItemTouchHelper.RIGHT) {
                    val chatId = target?.let { ChatPreferences.storedChatId(it) } ?: return@post
                    ChatPreferences.getChatPreferences().switchPinState(mContext ?: return@post, chatId)
                    initSettings()
                } else {
                    val activity = mContext as? FragmentActivity ?: return@post
                    val chatId = target?.let { ChatPreferences.storedChatId(it) } ?: return@post
                    ChatDeletionRequestCoordinator.requestChats(
                        activity = activity,
                        chatIds = setOf(chatId),
                        onCommitted = { initSettings() },
                        onCancelled = { adapter?.notifyItemChanged(position) }
                    )
                }

            }
        }

        override fun onChildDraw(c: Canvas, recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder,
                                 dX: Float, dY: Float, actionState: Int, isCurrentlyActive: Boolean) {

            val position = viewHolder.bindingAdapterPosition

            val iconDLeft = if(chats[position]["pinned"] == "false") {
                if (maxX(dX.toInt() / 5) == UiAppearance.pixels(mContext!!.resources, R.dimen.preserved_runtime_chats_list_fragment_spacing_1)) {
                    ResourcesCompat.getDrawable(mContext?.resources ?: return, R.drawable.ic_pin_action_active, mContext?.theme)!!
                } else {
                    ResourcesCompat.getDrawable(mContext?.resources ?: return, R.drawable.ic_pin_action, mContext?.theme)!!
                }
            } else {
                if (maxX(dX.toInt() / 5) == UiAppearance.pixels(mContext!!.resources, R.dimen.preserved_runtime_chats_list_fragment_spacing_2)) {
                    ResourcesCompat.getDrawable(mContext?.resources ?: return, R.drawable.ic_unpin_action_active, mContext?.theme)!!
                } else {
                    ResourcesCompat.getDrawable(mContext?.resources ?: return, R.drawable.ic_unpin_action, mContext?.theme)!!
                }
            }

            val iconDRight = if (maxX(dX.toInt() / 5) == UiAppearance.pixels(mContext!!.resources, R.dimen.preserved_runtime_chats_list_fragment_spacing_3)) {
                ResourcesCompat.getDrawable(mContext?.resources ?: return, R.drawable.ic_delete_action_active, mContext?.theme)!!
            } else {
                ResourcesCompat.getDrawable(mContext?.resources ?: return, R.drawable.ic_delete_action, mContext?.theme)!!
            }
            val itemView = viewHolder.itemView
            val background = GradientDrawable().apply {
                shape = UiAppearance.integer(requireContext(), R.attr.appChatsListFragmentPreservedAppearance1)
                setColor(UiAppearance.color(mContext?.resources ?: return, mContext?.theme, R.attr.appTransparentColor))
                cornerRadius = UiAppearance.pixels(mContext!!.resources, R.dimen.preserved_runtime_chats_list_fragment_spacing_4).toFloat()
            }

            if (dX > 0) {
                // Swiping to the right
                val iconMargin = (itemView.height - iconDLeft.intrinsicHeight) / 2
                val iconTop = itemView.top + (itemView.height - iconDLeft.intrinsicHeight) / 2
                val iconBottom = iconTop + iconDLeft.intrinsicHeight
                val iconLeft = itemView.left + iconMargin + UiAppearance.pixels(mContext!!.resources, R.dimen.preserved_runtime_chats_list_fragment_spacing_5)
                val iconRight = iconLeft + iconDLeft.intrinsicWidth
                iconDLeft.setBounds(iconLeft, iconTop, iconRight, iconBottom)
                iconDLeft.alpha = maxAlpha(abs(dX.toInt()))
                background.setColor(UiAppearance.color(mContext?.resources?: return, mContext?.theme, R.attr.appSwipePinBackgroundColor))
                background.alpha = maxAlpha(abs(dX.toInt()))

                if (maxX(dX.toInt() / 5) == UiAppearance.pixels(mContext!!.resources, R.dimen.preserved_runtime_chats_list_fragment_spacing_6)) {
                    background.setColor(UiAppearance.color(mContext?.resources?: return, mContext?.theme, R.attr.appSwipePinActiveBackgroundColor))
                }

                background.setBounds(iconLeft - maxX(dX.toInt() / 5), iconTop - maxX(dX.toInt() / 5), iconRight + maxX(dX.toInt() / 5), iconBottom + maxX(dX.toInt() / 5))
                background.draw(c)
                iconDLeft.draw(c)
            } else if (dX < 0) {
                // Swiping to the left
                val iconMargin = (itemView.height - iconDRight.intrinsicHeight) / 2
                val iconTop = itemView.top + (itemView.height - iconDRight.intrinsicHeight) / 2
                val iconBottom = iconTop + iconDRight.intrinsicHeight
                val iconLeft = itemView.right - iconMargin - iconDRight.intrinsicWidth - UiAppearance.pixels(mContext!!.resources, R.dimen.preserved_runtime_chats_list_fragment_spacing_7)
                val iconRight = itemView.right - iconMargin - UiAppearance.pixels(mContext!!.resources, R.dimen.preserved_runtime_chats_list_fragment_spacing_8)
                iconDRight.setBounds(iconLeft, iconTop, iconRight, iconBottom)
                iconDRight.alpha = maxAlpha(abs(dX.toInt()))
                background.setColor(UiAppearance.color(mContext?.resources?: return, mContext?.theme, R.attr.appSwipeDeleteBackgroundColor))
                background.alpha = maxAlpha(abs(dX.toInt()))

                if (maxX(dX.toInt() / 5) == UiAppearance.pixels(mContext!!.resources, R.dimen.preserved_runtime_chats_list_fragment_spacing_9)) {
                    background.setColor(UiAppearance.color(mContext?.resources?: return, mContext?.theme, R.attr.appSwipeDeleteActiveBackgroundColor))
                }

                background.setBounds(iconLeft + maxX(dX.toInt() / 5), iconTop + maxX(dX.toInt() / 5), iconRight - maxX(dX.toInt() / 5), iconBottom - maxX(dX.toInt() / 5))
                background.draw(c)
                iconDRight.draw(c)
            }

            super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
        }
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * mContext?.resources?.displayMetrics?.density!!).toInt()
    }

    private fun maxX(x: Int) : Int {
        if (x < UiAppearance.pixels(mContext!!.resources, R.dimen.preserved_runtime_chats_list_fragment_spacing_10)) return UiAppearance.pixels(mContext!!.resources, R.dimen.preserved_runtime_chats_list_fragment_spacing_11)
        else if (x < UiAppearance.pixels(mContext!!.resources, R.dimen.preserved_runtime_chats_list_fragment_spacing_12)) return x
        return UiAppearance.pixels(mContext!!.resources, R.dimen.preserved_runtime_chats_list_fragment_spacing_13)
    }

    private fun maxAlpha(x: Int) : Int {
        if (x < 0) return 0
        else if (x < 255) return x
        return 255
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun initChatsList() {
        bulkSelect = false
        bulkSelectContainer?.visibility = View.GONE
        fieldSearch?.isEnabled = true
        adapter = ChatListAdapter(
            chats,
            selectionProjection,
            this,
            preferences?.getShowMemoryStatusOnChatList() ?: true
        )
        adapter?.setOnInteractionListener(this)
        chatsList?.adapter = adapter
        adapter?.notifyDataSetChanged()
    }

    private fun initLogics() {
        btnSettings?.setOnClickListener {
            val options = ActivityOptionsCompat.makeSceneTransitionAnimation(
                requireActivity() as Activity,
                Pair.create(btnSettings, ViewCompat.getTransitionName(btnSettings!!))
            )
            startActivity(Intent(mContext?: return@setOnClickListener, SettingsActivity::class.java), options.toBundle())
        }

        btnAdd?.setOnClickListener {
            val chatDialogFragment: AddChatDialogFragment = AddChatDialogFragment.newInstance(false, "", fromFile = false, disableAutoName = false, saveChat = false, "", "", "", "", "", -1)
            chatDialogFragment.setStateChangedListener(chatListUpdatedListener)
            chatDialogFragment.show(parentFragmentManager.beginTransaction(), "AddChatDialog")
        }

        btnImport?.setOnClickListener {
            openFile("/storage/emulated/0/chat.json".toUri())
        }

        btnBulkSelectAll?.setOnClickListener {
            selectAll()
        }

        btnBulkDeselectAll?.setOnClickListener {
            unselectAll()
        }

        btnBulkDelete?.setOnClickListener {
            deleteSelected()
        }

        btnBulkRename?.setOnClickListener {
            val selected = selectionProjection.filter { it["selected"] == "true" }

            var selectedPosition = 0

            while (selectedPosition < selectionProjection.size) {
                if (selectionProjection[selectedPosition]["selected"] == "true") {
                    break
                }

                selectedPosition++
            }

            if (selected.size == 1) {
                val chatDialogFragment: AddChatDialogFragment = AddChatDialogFragment.newInstance(true, selected[0]["name"] ?: "", fromFile = false, disableAutoName = false, saveChat = false, "", "", "", "", "", selectedPosition, ChatPreferences.storedChatId(selected[0]))
                chatDialogFragment.setStateChangedListener(chatListUpdatedListener)
                chatDialogFragment.show(parentFragmentManager.beginTransaction(), "AddChatDialog")
            }
        }

        fieldSearch?.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
                /* unused */
            }

            @SuppressLint("NotifyDataSetChanged")
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchTerm = s.toString().trim()
                if (s.toString().lowercase().trim() == "") {
                    adapter = ChatListAdapter(
                        chats,
                        selectionProjection,
                        this@ChatsListFragment,
                        preferences?.getShowMemoryStatusOnChatList() ?: true
                    )
                    adapter?.setOnInteractionListener(this@ChatsListFragment)
                    chatsList?.adapter = adapter
                    adapter?.notifyDataSetChanged()
                } else {
                    val filtered: ArrayList<HashMap<String, String>> = arrayListOf()

                    for (i in chats) {
                        if (i["name"]?.lowercase()?.contains(s.toString().lowercase().trim()) == true || i["name"] == s.toString().lowercase().trim()) {
                            filtered.add(i)
                        }
                    }

                    adapter = ChatListAdapter(
                        filtered,
                        selectionProjection,
                        this@ChatsListFragment,
                        preferences?.getShowMemoryStatusOnChatList() ?: true
                    )
                    adapter?.setOnInteractionListener(this@ChatsListFragment)
                    chatsList?.adapter = adapter
                    adapter?.notifyDataSetChanged()
                }
            }

            override fun afterTextChanged(s: Editable?) {
                /* unused */
            }

        })
    }

    @SuppressLint("CheckResult")
    private fun isValidJson(jsonStr: String?): Boolean {
        return try {
            Gson().fromJson(jsonStr, ArrayList::class.java)
            true
        } catch (_: JsonSyntaxException) {
            false
        }
    }

    private fun readFile(uri: Uri) : String {
        val stringBuilder = StringBuilder()
        mContext?.contentResolver?.openInputStream(uri)?.use { inputStream ->
            BufferedReader(InputStreamReader(inputStream)).use { reader ->
                var line: String? = reader.readLine()
                while (line != null) {
                    stringBuilder.append(line)
                    line = reader.readLine()
                }
            }
        }
        return stringBuilder.toString()
    }

    val activityResultCallback: ActivityResultCallback<ActivityResult> = ActivityResultCallback { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.also { uri ->
                selectedFile = readFile(uri)

                if (isValidJson(selectedFile)) {
                    val chatDialogFragment: AddChatDialogFragment =
                        AddChatDialogFragment.newInstance(false, "", fromFile = true, disableAutoName = false, saveChat = false, "", "", "", "", "", -1)
                    chatDialogFragment.setStateChangedListener(chatListUpdatedListener)
                    chatDialogFragment.show(
                        parentFragmentManager.beginTransaction(),
                        "AddChatDialog"
                    )
                } else {
                    MaterialAlertDialogBuilder(mContext?: return@also, R.style.App_MaterialAlertDialog)
                        .setTitle(getString(R.string.label_error))
                        .setMessage(getString(R.string.msg_error_importing_chat))
                        .setPositiveButton(R.string.btn_close) { _, _ -> }
                        .show()
                }
            }
        }
    }

    private var fileIntentLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult(), activityResultCallback)

    private fun openFile(pickerInitialUri: Uri) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"

            putExtra(DocumentsContract.EXTRA_INITIAL_URI, pickerInitialUri)
        }

        fileIntentLauncher.launch(intent)
    }

    private fun initSettings(
        action: String = "",
        position: Int = -1,
        onlyIfChanged: Boolean = false,
        initialLoad: Boolean = false
    ) {
        val context = mContext?.applicationContext ?: return
        val host = mContext as? Activity ?: return
        if (initialLoad && !initialLoadInFlight.compareAndSet(false, true)) return
        val generation = chatListLoadGeneration.incrementAndGet()

        chatListLoader.execute {
            val loadedPreferences = Preferences.getPreferences(context, "")
            val loadedChats = ChatPreferences.getChatPreferences()
                .getChatListResult(context, includeFirstMessage = false).chats

            host.runOnUiThread {
                if (generation != chatListLoadGeneration.get() ||
                    isDestroyed || !isAttached || host.isFinishing || host.isDestroyed
                ) {
                    if (initialLoad) initialLoadInFlight.set(false)
                    return@runOnUiThread
                }

                if (onlyIfChanged && sameDisplayedChats(loadedChats, chats)) {
                    if (initialLoad) {
                        initialLoadCompleted.set(true)
                        initialLoadInFlight.set(false)
                    }
                    return@runOnUiThread
                }

                applySettings(loadedChats, loadedPreferences, action, position)
                if (initialLoad) {
                    initialLoadCompleted.set(true)
                    initialLoadInFlight.set(false)
                }
            }
        }
    }

    private fun sameDisplayedChats(
        first: ArrayList<HashMap<String, String>>,
        second: ArrayList<HashMap<String, String>>
    ): Boolean {
        if (first.size != second.size) return false

        val sortedFirst = first.sortedWith(compareBy(
            { (it["pinned"] ?: "false") == "true" },
            { (it["timestamp"] ?: "0").toLong() }
        )).asReversed()

        for (i in sortedFirst.indices) {
            if (sortedFirst[i]["name"] != second[i]["name"] ||
                sortedFirst[i]["timestamp"] != second[i]["timestamp"] ||
                sortedFirst[i]["pinned"] != second[i]["pinned"]
            ) return false
        }
        return true
    }

    private fun applySettings(
        loadedChats: ArrayList<HashMap<String, String>>,
        loadedPreferences: Preferences,
        action: String,
        position: Int
    ) {
        chats = loadedChats
        preferences = loadedPreferences

        appearanceFlags["debug_mode"] = preferences!!.getDebugMode()
        appearanceFlags["amoled_pitch_black"] = preferences!!.getAmoledPitchBlack()
        appearanceFlags["chat_list_model_names"] = preferences!!.getShowModelNamesInChatList()
        appearanceFlags["chat_list_start_date"] = preferences!!.getShowChatStartDateInChatList()
        appearanceFlags["chat_list_bookmark_indicator"] = preferences!!.getShowBookmarkIndicatorInChatList()
        appearanceFlags["show_memory_status_on_chat_list"] = preferences!!.getShowMemoryStatusOnChatList()

        // R8 went fuck himself...
        if (chats == null) chats = arrayListOf()
        if (selectionProjection == null) selectionProjection = arrayListOf()

        val sorted = chats.sortedWith(compareBy(
            { (it["pinned"] ?: "false") == "true" },
            { (it["timestamp"] ?: "0").toLong() }
        ))

        chats.clear()
        chats.addAll(sorted)

        chats.reverse()

        selectionProjection.clear()
        selectionProjection.addAll(chats)

        for (p in selectionProjection) {
            p["selected"] = "false"
        }

        if (searchTerm.trim() == "") {
            when (action) {
                "edit" -> {
                    initChatsList()
                }
                "delete" -> {
                    adapter?.deleteItemAtPosition(position)
                }
                else -> {
                    initChatsList()
                }
            }
        } else {
            val filtered: ArrayList<HashMap<String, String>> = arrayListOf()

            for (i in chats) {
                if (i["name"]?.contains(searchTerm.trim()) == true || i["name"] == searchTerm.trim()) {
                    filtered.add(i)
                }
            }

            initChatsList()
        }

        chatsList?.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (chats == null) chats = arrayListOf()
                if (selectionProjection == null) selectionProjection = arrayListOf()
                val topRowVerticalPosition: Int = if (chats.isNullOrEmpty() || chatsList == null || chatsList?.childCount == 0) 0 else chatsList?.getChildAt(0)!!.top

                if ((chatsList?.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition() == 0 && topRowVerticalPosition >= 0) {
                    btnAdd?.extend()
                } else {
                    btnAdd?.shrink()
                }
            }
        })
    }

    /** Normal mode only: btn_accent_tonal's look comes from its XML, so this
     *  just clears any AMOLED tint left on the shared drawable. */
    private fun getDisabledDrawable(drawable: Drawable) : Drawable {
        DrawableCompat.setTintList(DrawableCompat.wrap(drawable), null)
        return drawable
    }

    private fun isDarkThemeEnabled(): Boolean {
        return when (mContext?.resources?.configuration?.uiMode?.and(Configuration.UI_MODE_NIGHT_MASK)) {
            Configuration.UI_MODE_NIGHT_YES -> true
            Configuration.UI_MODE_NIGHT_NO -> false
            Configuration.UI_MODE_NIGHT_UNDEFINED -> false
            else -> false
        }
    }

    override fun onResume() {
        super.onResume()

        // Another dumb things goes here...
        // Oh yes, it's not a code smell, it just appears that R8 minifier is a bit dumb
        // Nothing interesting, you may ignore this...
        if (chats == null) chats = arrayListOf()
        if (selectionProjection == null) selectionProjection = arrayListOf()
        val suppressInitialRefresh = initialLoadInFlight.get() || !initialLoadCompleted.get()
        preferences = Preferences.getPreferences(mContext ?: return, "")
        val showMemoryStatus = preferences!!.getShowMemoryStatusOnChatList()
        val memoryStatusSettingChanged =
            appearanceFlags["show_memory_status_on_chat_list"] != showMemoryStatus
        val adapterRebuildRequired =
            appearanceFlags["debug_mode"] != preferences!!.getDebugMode() ||
            appearanceFlags["amoled_pitch_black"] != preferences!!.getAmoledPitchBlack() ||
            appearanceFlags["chat_list_model_names"] != preferences!!.getShowModelNamesInChatList() ||
            appearanceFlags["chat_list_start_date"] != preferences!!.getShowChatStartDateInChatList() ||
            appearanceFlags["chat_list_bookmark_indicator"] != preferences!!.getShowBookmarkIndicatorInChatList()

        if (!suppressInitialRefresh) {
            when {
                adapterRebuildRequired -> initSettings()
                memoryStatusSettingChanged -> {
                    appearanceFlags["show_memory_status_on_chat_list"] = showMemoryStatus
                    adapter?.setShowMemoryStatus(showMemoryStatus)
                }
                !chats.isNullOrEmpty() -> initSettings(onlyIfChanged =
                    !preferences!!.getShowBookmarkIndicatorInChatList() && !preferences!!.getShowChatStartDateInChatList())
            }
        }
    }

    override fun onRename(position: Int, name: String, id: String) {
        val chatDialogFragment: AddChatDialogFragment = AddChatDialogFragment.newInstance(true, name, fromFile = false, disableAutoName = false, saveChat = false, "", "", "", "", "", position, id)
        chatDialogFragment.setStateChangedListener(chatListUpdatedListener)
        chatDialogFragment.show(parentFragmentManager.beginTransaction(), "AddChatDialog")
    }

    override fun onBulkSelectionChanged(position: Int, selected: Boolean) {
        selectionProjection[position]["selected"] = selected.toString()

        checkSize()
    }

    override fun onChangeBulkActionMode(mode: Boolean) {
        bulkSelect = mode

        if (bulkSelect) {
            bulkSelectContainer?.visibility = View.VISIBLE
            fieldSearch?.isEnabled = false
        } else {
            bulkSelectContainer?.visibility = View.GONE
            fieldSearch?.isEnabled = true
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun unselectAll() {
        for (projection in selectionProjection) {
            projection["selected"] = "false"
        }

        adapter?.unselectAll()
        bulkSelectContainer?.visibility = View.GONE
        fieldSearch?.isEnabled = true
        adapter?.notifyDataSetChanged()
    }

    private fun checkSize() {
        if (selectionProjection.filter { it["selected"] == "true" }.size == 1) {
            btnBulkRename?.visibility = View.VISIBLE
        } else {
            btnBulkRename?.visibility = View.GONE
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun selectAll() {
        for (projection in selectionProjection) {
            projection["selected"] = "true"
        }

        adapter?.selectAll()
        adapter?.notifyDataSetChanged()
    }

    private fun deleteSelected() {
        val activity = mContext as? FragmentActivity ?: return
        val selectedIds = selectionProjection
            .filter { it["selected"] == "true" }
            .mapTo(LinkedHashSet()) { ChatPreferences.storedChatId(it) }
        if (selectedIds.isEmpty()) return
        ChatDeletionRequestCoordinator.requestChats(
            activity = activity,
            chatIds = selectedIds,
            prompt = ChatDeletePrompt(
                titleRes = R.string.label_confirm_deletion,
                ordinaryMessageRes = R.string.chat_delete_selected_message
            ),
            onCommitted = {
                onChangeBulkActionMode(false)
                initSettings()
            }
        )
    }
}

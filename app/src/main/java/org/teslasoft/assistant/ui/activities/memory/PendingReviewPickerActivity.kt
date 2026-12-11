package org.teslasoft.assistant.ui.activities.memory

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.checkbox.MaterialCheckBox
import org.json.JSONArray
import org.json.JSONObject
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.memory.*
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.ui.activities.SettingsPageActivity
import org.teslasoft.assistant.ui.util.ScreenChrome
import org.teslasoft.assistant.ui.widgets.AppDropdown
import java.util.UUID

/** Separate unlimited multi-select review picker. It never changes the normal browser filters. */
class PendingReviewPickerActivity : SettingsPageActivity() {
    private lateinit var pendingId:String
    private lateinit var session:String
    private lateinit var list:RecyclerView
    private lateinit var controls:View
    private lateinit var adapter:Candidates
    private var selection=ReviewSelection(emptySet())
    private var initialRecords=emptyList<MemoryRecord>()
    private var types=emptyList<MemoryTypeRecord>()
    private var revision=0L
    private var query=""
    private var scope:String?=null
    private var type:String?=null
    private var after:String?=null
    private var ended=false
    private var loading=false
    private var busy=false
    private var ready=false
    private var generation=0
    private val results=ArrayList<MemoryRecord>()
    private var shownRows=emptyList<MemoryRecord>()
    private fun repo()=PendingReviewStorage(MemoryStore.getInstance(this))
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.activity_pending_review_picker)
        pendingId=intent.getStringExtra("pendingId").orEmpty()
        session=savedInstanceState?.getString("session") ?: UUID.randomUUID().toString()
        val header=findViewById<View>(R.id.action_bar)
        val back=findViewById<View>(R.id.btn_back)
        ScreenChrome.apply(this,header,back)
        ScreenChrome.fitSystemBarsAndKeyboard(findViewById(R.id.root),header,findViewById(R.id.review_picker_footer))
        back.setOnClickListener { cancel() }
        findViewById<View>(R.id.review_picker_cancel).setOnClickListener { cancel() }
        findViewById<View>(R.id.review_picker_apply).setOnClickListener { apply() }
        findViewById<View>(R.id.review_picker_apply).isEnabled=false
        controls=layoutInflater.inflate(R.layout.view_pending_review_picker_controls,null,false)
        list=findViewById(R.id.review_picker_list)
        list.layoutManager=LinearLayoutManager(this)
        adapter=Candidates(); list.adapter=adapter
        list.addOnScrollListener(object:RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView:RecyclerView,dx:Int,dy:Int) {
                if((list.layoutManager as LinearLayoutManager).findLastVisibleItemPosition() >= adapter.itemCount-4) loadMore()
            }
        })
        PendingReviewIo.run {
            try {
                val review=repo().read(pendingId)
                if(review==null) { runOnUiThread { finish() };return@run }
                val saved=if(savedInstanceState!=null) repo().readPicker(session) else null
                val allTypes=MemoryStore.getInstance(this).getMemoryTypes()
                runOnUiThread {
                    if(isFinishing || isDestroyed) return@runOnUiThread
                    revision=review.revision
                    initialRecords=review.members.map { it.original }
                    selection=ReviewSelection(review.members.map { it.id }.toSet())
                    types=allTypes
                    saved?.let { restore(it) }
                    bindControls(); ready=true; reload()
                }
            } catch (_:Exception) { runOnUiThread { PendingReviewApproval.failure(this,::finish) } }
        }
        onBackPressedDispatcher.addCallback(this,object:androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { cancel() }
        })
    }
    private fun bindControls() {
        val search=controls.findViewById<EditText>(R.id.review_picker_search)
        search.setText(query)
        search.doAfterTextChanged { if(ready && !busy) { query=it.toString(); reload() } }
        val scopeControl=controls.findViewById<TextView>(R.id.review_picker_scope)
        val typeControl=controls.findViewById<TextView>(R.id.review_picker_type)
        fun labels() {
            scopeControl.text=scope?.let { getString(ReviewFormOptions.scopeLabel(it)) } ?: getString(R.string.pending_review_all_scopes)
            typeControl.text=when(type) { null -> getString(R.string.pending_review_all_types); "" -> getString(R.string.mem_type_none)
                else -> types.firstOrNull { it.typeId==type }?.name ?: getString(R.string.mem_type_none) }
        }
        labels()
        scopeControl.setOnClickListener {
            val keys=listOf<String?>(null)+ReviewFormOptions.scopes
            AppDropdown.show(scopeControl,keys.map { it?.let { key-> getString(ReviewFormOptions.scopeLabel(key)) } ?: getString(R.string.pending_review_all_scopes) },keys.indexOf(scope)) { i -> scope=keys[i]; labels(); reload() }
        }
        typeControl.setOnClickListener {
            val keys=listOf<String?>(null,"")+types.map { it.typeId }
            val names=listOf(getString(R.string.pending_review_all_types),getString(R.string.mem_type_none))+types.map { it.name }
            AppDropdown.show(typeControl,names,keys.indexOf(type)) { i -> type=keys[i]; labels(); reload() }
        }
    }
    private fun snapshot():String=JSONObject().apply {
        put("revision",revision); put("initial",JSONArray(selection.initial.toList())); put("selected",JSONArray(selection.selected.toList()))
        put("query",query); put("scope",scope ?: JSONObject.NULL);put("type",type ?: JSONObject.NULL)
        put("scroll",(list.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition().coerceAtLeast(0))
    }.toString()
    private fun restore(text:String) {
        val o=JSONObject(text)
        fun ids(key:String):Set<String> { val a=o.getJSONArray(key);return (0 until a.length()).map(a::getString).toSet() }
        revision=o.getLong("revision"); selection=ReviewSelection(ids("initial"),ids("selected")); query=o.getString("query")
        scope=if(o.isNull("scope"))null else o.getString("scope");type=if(o.isNull("type"))null else o.getString("type")
        // Selection is durable regardless of the results page currently loaded.
    }
    private fun saveSession() {
        if(!ready)return
        val text=snapshot()
        PendingReviewIo.run { runCatching { repo().writePicker(session,pendingId,text) } }
    }
    override fun onSaveInstanceState(outState:Bundle) { outState.putString("session",session);saveSession();super.onSaveInstanceState(outState) }
    override fun onPause() { saveSession();super.onPause() }
    private fun reload() {
        generation++
        val previous=shownRows.size
        results.clear();after=null;ended=false;loading=false
        shownRows=inactiveRows()
        if(previous>0) adapter.notifyItemRangeRemoved(1,previous)
        if(shownRows.isNotEmpty()) adapter.notifyItemRangeInserted(1,shownRows.size)
        adapter.notifyItemChanged(shownRows.size+1)
        refreshActions();saveSession();loadMore()
    }
    private fun loadMore() {
        if(!ready || loading || ended || busy)return
        loading=true
        val g=generation;val q=query;val s=scope;val t=type;val cursor=after
        PendingReviewIo.run {
            try {
                val page=repo().page(q,s,t,cursor)
                runOnUiThread {
                    if(g!=generation || isDestroyed)return@runOnUiThread
                    val previous=shownRows.size
                    results.addAll(page); shownRows=(inactiveRows()+results).distinctBy { it.memoryId }
                    after=page.lastOrNull()?.memoryId ?: after;ended=page.size<40;loading=false
                    if(shownRows.size>previous) adapter.notifyItemRangeInserted(previous+1,shownRows.size-previous)
                    adapter.notifyItemChanged(shownRows.size+1)
                    refreshActions()
                }
            } catch (_:Exception) { runOnUiThread { if(g==generation) { loading=false; PendingReviewApproval.failure(this,::reload) } } }
        }
    }
    private fun inactiveRows()=initialRecords.filter { it.status!="active" &&
        (scope==null || it.scope==scope) && (type==null || (it.typeId ?: "")==type) &&
        (query.isBlank() || it.title.contains(query,true) || it.content.contains(query,true)) }
    private fun rows()=shownRows
    private fun refreshActions() {
        findViewById<TextView>(R.id.review_picker_apply).apply {
            text=if(selection.updating)getString(R.string.pending_review_update) else getString(R.string.pending_review_add_count,selection.additions.size)
            isEnabled=ready && selection.changed && !busy
        }
        controls.findViewById<TextView>(R.id.review_picker_count).text=getString(R.string.pending_review_count,selection.selected.size,selection.removals.size)
    }
    private fun apply() {
        if(!ready || busy || !selection.changed)return
        busy=true;refreshActions()
        val ids=selection.selected
        PendingReviewIo.run {
            try {
                repo().select(pendingId,revision,ids);repo().deletePicker(session)
                runOnUiThread { ready=false;setResult(RESULT_OK);finish() }
            } catch (_:Exception) { runOnUiThread { busy=false;refreshActions();PendingReviewApproval.stale(this,pendingId,::finish) } }
        }
    }
    private fun cancel() {
        if(busy)return
        ready=false // onPause must not recreate the cancelled session.
        PendingReviewIo.run { runCatching { repo().deletePicker(session) } }
        finish()
    }
    private inner class Holder(view:View):RecyclerView.ViewHolder(view)
    private inner class Candidates:RecyclerView.Adapter<Holder>() {
        override fun getItemCount()=rows().size+2
        override fun getItemViewType(position:Int)=if(position==0)0 else if(position==itemCount-1)2 else 1
        override fun onCreateViewHolder(parent:ViewGroup,type:Int):Holder=Holder(when(type) {
            0 -> controls.also { it.layoutParams=RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT) }
            1 -> LayoutInflater.from(parent.context).inflate(R.layout.view_pending_review_candidate,parent,false)
            else -> LayoutInflater.from(parent.context).inflate(R.layout.view_pending_review_picker_status,parent,false)
        }).also { if(type==0)it.setIsRecyclable(false) }
        override fun onBindViewHolder(holder:Holder,position:Int) {
            if(position==0)return
            if(position==itemCount-1) {
                (holder.itemView as TextView).apply {
                    text=if(ended && rows().isEmpty())getString(R.string.pending_review_empty) else if(!ended)getString(R.string.pending_review_more) else ""
                    setOnClickListener { loadMore() }
                };return
            }
            val row=rows()[position-1]
            val view=holder.itemView
            val title=row.title.ifBlank { getString(R.string.pending_review_untitled) }
            view.findViewById<TextView>(R.id.review_candidate_meta).text=getString(R.string.pending_review_scope_type,
                getString(ReviewFormOptions.scopeLabel(row.scope)),types.firstOrNull { it.typeId==row.typeId }?.name ?: getString(R.string.mem_type_none))
            view.findViewById<TextView>(R.id.review_candidate_title).text=title
            view.findViewById<TextView>(R.id.review_candidate_body).text=row.content
            val included=row.memoryId in selection.initial
            view.findViewById<TextView>(R.id.review_candidate_status).apply {
                visibility=if(included)View.VISIBLE else View.GONE
                setText(if(row.memoryId in selection.selected)R.string.pending_review_included else R.string.pending_review_removing)
            }
            val checkbox=view.findViewById<MaterialCheckBox>(R.id.review_candidate_check)
            checkbox.setOnCheckedChangeListener(null);checkbox.isChecked=row.memoryId in selection.selected
            checkbox.isEnabled=!busy;checkbox.contentDescription=title
            checkbox.setOnCheckedChangeListener { _,_ -> if(!busy) {
                selection=selection.toggle(row.memoryId);refreshActions();notifyItemChanged(holder.bindingAdapterPosition);saveSession()
            } }
            view.setOnClickListener { if(!busy)checkbox.performClick() }
        }
    }
}

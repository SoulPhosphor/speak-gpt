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

package org.teslasoft.assistant.ui.adapters

import org.teslasoft.assistant.ui.style.UiAppearance

import android.content.Context
import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageButton
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.ui.reasoning.ReasoningBulbDiagnostics

/** ListView adapter to display list of voices */
class ModelListAdapter(
    private val context: Context,
    private val items: ArrayList<String>,
    private var chatId: String,
    private var apiEndpointId: String,
    private val reasoningCapabilityIndex: org.teslasoft.assistant.reasoning.EndpointReasoningCapabilityIndex? = null
) : BaseAdapter() {

    private var listener: OnItemClickListener? = null
    // Bind-time reasoning diagnostics are logged once per model id per adapter
    // instance, so the Response Lifecycle log shows the capability that actually
    // reached the row without one line per getView() recycle.
    private val loggedReasoningRows = HashSet<String>()
    private val resolvedReasoningCapabilityIndex by lazy {
        reasoningCapabilityIndex ?: if (apiEndpointId.isBlank()) {
            org.teslasoft.assistant.reasoning.EndpointReasoningCapability.index(null)
        } else {
            val endpoint = org.teslasoft.assistant.preferences.ApiEndpointPreferences
                .getApiEndpointPreferences(context).getApiEndpoint(context, apiEndpointId)
            org.teslasoft.assistant.reasoning.EndpointReasoningCapability.index(
                endpoint.reasoningCapabilityByModel,
                org.teslasoft.assistant.reasoning.ReasoningProviderPath.forEndpoint(
                    endpoint.host,
                    endpoint.isOpenRouterRouting()
                )
            )
        }
    }

    override fun getCount(): Int {
        return items.size
    }

    override fun getItem(position: Int): Any {
        return items[position]
    }

    override fun getItemId(position: Int): Long {
        return position.toLong()
    }

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val viewHolder: ViewHolder
        val view: View

        if (convertView == null) {
            view = LayoutInflater.from(context).inflate(R.layout.view_model, parent, false)
            viewHolder = ViewHolder(view)
            view.tag = viewHolder
        } else {
            view = convertView
            viewHolder = view.tag as ViewHolder
        }

        val item = getItem(position) as String
        viewHolder.textView.text = item

        val preferences: Preferences = Preferences.getPreferences(context, chatId)

        val rowTextColor: Int
        if (preferences.getModel() == item) {
            viewHolder.voiceBg.background = ContextCompat.getDrawable(context, R.drawable.bg_model_row_selected)

            rowTextColor = UiAppearance.color(context, R.attr.appModelSelectedTextColor)
            viewHolder.textView.setTextColor(rowTextColor)

            viewHolder.modelAction.setImageResource(R.drawable.ic_like_item_inv)
        } else {
            viewHolder.voiceBg.background = ContextCompat.getDrawable(context, R.drawable.bg_model_row)

            rowTextColor = UiAppearance.color(context, R.attr.appTextColor)
            viewHolder.textView.setTextColor(rowTextColor)

            viewHolder.modelAction.setImageResource(R.drawable.ic_like_item)
        }

        viewHolder.modelAction.tooltipText = context.getString(R.string.label_add_to_favorites)
        viewHolder.modelAction.contentDescription = context.getString(R.string.label_add_to_favorites)

        bindReasoningIndicator(viewHolder, item, rowTextColor)

        viewHolder.voiceBg.setOnClickListener {
            listener?.onItemClick(item)
        }

        viewHolder.modelAction.setOnClickListener {
            listener?.onActionClick(item, apiEndpointId, position)
        }

        return view
    }

    /**
     * The informational reasoning indicator (chat-redesign-plan.md §7.6): a
     * small, quiet, NON-clickable lightbulb immediately to the left of the
     * favorite/thumbs control for a model SpeakGPT knows supports reasoning.
     * Unknown capability shows nothing (§7.7 #4). Same visual language as the
     * favorite shortcut, but weaker and not actionable — tapping it never opens
     * settings. Search/filtered rows use the same rule, so a known reasoning
     * model keeps its bulb when filtered (§7.9).
     */
    private fun bindReasoningIndicator(viewHolder: ViewHolder, modelId: String, tintColor: Int) {
        val capability = resolvedReasoningCapabilityIndex.resolve(modelId)
        ReasoningBulbDiagnostics.logResolvedOnce(
            context, loggedReasoningRows, "ModelListAdapter(View All)", apiEndpointId, modelId, capability
        )
        if (!capability.isReasoningCapable) {
            viewHolder.reasoningIndicator.visibility = View.GONE
            return
        }
        viewHolder.reasoningIndicator.setImageResource(R.drawable.ic_lightbulb)
        viewHolder.reasoningIndicator.imageTintList = ColorStateList.valueOf(tintColor)
        // Quieter and smaller than the favorite action (§7.6).
        viewHolder.reasoningIndicator.alpha = UiAppearance.opacity(viewHolder.reasoningIndicator.context, R.attr.appPreservedModelListAdapterViewHolderReasoningIndicatorAlphaOpacity0p55)
        viewHolder.reasoningIndicator.scaleX = UiAppearance.opacity(context, R.attr.appModelListAdapterPreservedAppearance1)
        viewHolder.reasoningIndicator.scaleY = UiAppearance.opacity(context, R.attr.appModelListAdapterPreservedAppearance2)
        // Informational only: never a real button (§7.9). Keep the accessibility
        // description so it still announces "Reasoning model".
        viewHolder.reasoningIndicator.isClickable = false
        viewHolder.reasoningIndicator.isFocusable = false
        viewHolder.reasoningIndicator.setOnClickListener(null)
        viewHolder.reasoningIndicator.contentDescription =
            context.getString(R.string.reasoning_model_indicator_desc)
        viewHolder.reasoningIndicator.visibility = View.VISIBLE
    }

    private class ViewHolder(view: View) {
        val textView: TextView = view.findViewById(R.id.voice_name)
        val voiceBg: ConstraintLayout = view.findViewById(R.id.voice_bg)
        val modelAction: ImageButton = view.findViewById(R.id.btn_action)
        val reasoningIndicator: ImageButton = view.findViewById(R.id.btn_reasoning_settings)
    }

    interface OnItemClickListener {
        fun onItemClick(model: String)
        fun onActionClick(model: String, endpointId: String, position: Int)
    }

    fun setOnItemClickListener(listener: OnItemClickListener) {
        this.listener = listener
    }
}

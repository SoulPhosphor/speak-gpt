package org.teslasoft.assistant.ui.adapters

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageButton
import android.widget.TextView
import androidx.core.view.isVisible
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.preferences.models.ModelIdentity
import org.teslasoft.assistant.reasoning.EndpointReasoningCapabilityIndex
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.ModelPickerScope
import org.teslasoft.assistant.ui.activities.ModelParametersActivity
import org.teslasoft.assistant.ui.activities.ReasoningSettingsActivity
import org.teslasoft.assistant.ui.util.CompactActionPopup

internal class SavedModelPickerAdapter(
    private val context: Context,
    private val chatId: String,
    private val selected: ModelIdentity,
    private val unavailable: Set<ModelIdentity>,
    private val onSelect: (Row, Source) -> Unit,
    /** A provider picked from the row's provider dropdown. */
    private val onProvider: (Row, Source, String) -> Unit,
    private val onRoute: (ModelIdentity) -> Unit,
    private val onPin: (FavoriteModelObject, Boolean) -> Unit,
    private val onFavorite: (FavoriteModelObject) -> Unit,
    private val onDelete: (ModelIdentity, Source) -> Unit,
    /** Whose saved models these are: Model Settings opens in the same lists. */
    private val scope: ModelPickerScope = ModelPickerScope.CHAT,
    /** Optional multi-select ownership; ordinary callers keep the existing single selection. */
    private val isSelected: ((ModelIdentity) -> Boolean)? = null,
    private val onParameters: ((ModelIdentity) -> Unit)? = null,
    private val onReasoning: ((ModelIdentity) -> Unit)? = null,
    /** False where only the model is chosen: no provider label, dropdown or routing gear. */
    private val providerControls: Boolean = true,
    private val savedEntry: ((ModelIdentity) -> Map<String, String>?)? = null
) : BaseAdapter() {

    enum class Source { FAVORITES, RECENT, CATALOG }

    enum class Sort(val label: Int) {
        NEWEST(R.string.mem_filter_sort_newest),
        OLDEST(R.string.mem_filter_sort_oldest),
        A_Z(R.string.provider_filter_a_to_z),
        Z_A(R.string.provider_filter_z_to_a),
        LAST_USED(R.string.model_picker_last_used);

        companion object {
            val savedOptions = listOf(LAST_USED, NEWEST, OLDEST, A_Z, Z_A)
        }

        fun ordered(rows: List<Row>, added: Map<ModelIdentity, Int>, used: Map<ModelIdentity, Int>): List<Row> {
            // Both ranks start at zero. Keep unrecorded models together at the end.
            val secondary = when (this) {
                NEWEST -> compareBy<Row> { added[it.identity] ?: Int.MAX_VALUE }
                OLDEST -> compareByDescending<Row> { added[it.identity] ?: -1 }
                A_Z -> compareBy<Row> { it.identity.modelId.lowercase() }
                Z_A -> compareByDescending<Row> { it.identity.modelId.lowercase() }
                LAST_USED -> compareBy<Row> { used[it.identity] ?: Int.MAX_VALUE }
            }
            return rows.sortedWith(compareByDescending<Row> { it.pinned }.then(secondary)
                .thenBy { it.identity.modelId.lowercase() }
                .thenBy { it.profileName.lowercase() })
        }
    }

    data class Row(
        val settings: FavoriteModelObject,
        val profileName: String,
        val routingLabel: String,
        val supportsRouting: Boolean,
        val reasoning: EndpointReasoningCapabilityIndex,
        val saved: Boolean,
        val pinned: Boolean,
        val advertisesReasoning: Boolean = false,
        /** The provider dropdown's choices (slugs): the model's favorite
         *  providers on a Favorites row, its last five used on a Recent row. */
        val providerOptions: List<String> = emptyList(),
        /** Display names for [providerOptions]. */
        val providerNames: List<String> = emptyList(),
        val defaultProviderUnavailable: Boolean = false,
        val supportsServiceTier: Boolean = false
    ) {
        val identity = ModelIdentity(settings.endpointId, settings.modelId)

        fun matches(query: String, subtitle: String): Boolean =
            settings.modelId.contains(query, ignoreCase = true) ||
                subtitle.contains(query, ignoreCase = true) ||
                (settings.routingType == FavoriteModelObject.ROUTING_ONLY &&
                    settings.selectedProvider.contains(query, ignoreCase = true))
    }

    private var rows: List<Row> = emptyList()
    private val modelSettingsEnabled = Preferences.getPreferences(context, "").getModelSettingsEnabled()
    private var source = Source.FAVORITES

    fun submit(rows: List<Row>, query: String, source: Source) {
        this.source = source
        this.rows = if (query.isBlank()) rows else rows.filter { it.matches(query, subtitle(it)) }
        notifyDataSetChanged()
    }

    override fun getCount() = rows.size
    override fun getItem(position: Int) = rows[position]
    override fun getItemId(position: Int) = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = convertView ?: LayoutInflater.from(context)
            .inflate(R.layout.view_saved_model, parent, false)
            .also {
                it.tag = Holder(it)
                if (org.teslasoft.assistant.theme.PaletteEdge.vivid(context) &&
                    context.resources.getInteger(R.integer.palette_model_strength) > 0) {
                    val gap = context.resources.getDimensionPixelSize(R.dimen.palette_model_halo)
                    it.setPadding(it.paddingLeft, gap, it.paddingRight, gap)
                }
            }
        val holder = view.tag as Holder
        val row = getItem(position)
        val source = this.source
        val catalog = source == Source.CATALOG
        val settings = row.settings
        val target = row.identity
        val capability = row.reasoning.resolve(target.modelId)
        val routingConfigured = if (row.supportsServiceTier) {
            settings.serviceTier != FavoriteModelObject.SERVICE_TIER_STANDARD
        } else {
            settings.routingType != FavoriteModelObject.ROUTING_AUTOMATIC ||
                settings.ignoredProviders.isNotEmpty()
        }

        holder.card.isActivated = isSelected?.invoke(target) ?: (target == selected)
        org.teslasoft.assistant.theme.PaletteEdge.markModel(holder.card, target == selected && holder.card.isActivated)
        holder.card.isSelected = isSelected != null && holder.card.isActivated
        holder.card.setOnClickListener { onSelect(row, source) }
        holder.name.text = target.modelId
        holder.subtitle.isVisible = !catalog
        holder.profile.text = if (catalog) null else row.profileName
        holder.providerLine.isVisible = providerControls && !catalog
        holder.separator.text = context.getString(R.string.model_picker_profile_prefix, "")
        // The provider part is a dropdown when the row has providers (or service tiers) to pick.
        val current = when {
            row.supportsServiceTier -> settings.serviceTier
            settings.routingType == FavoriteModelObject.ROUTING_PREFERRED -> settings.providerOrder.firstOrNull()
            settings.routingType == FavoriteModelObject.ROUTING_ONLY -> settings.selectedProvider
            else -> null
        }
        val alternatives = row.providerOptions.indices.filterNot {
            row.providerOptions[it].equals(current, ignoreCase = true)
        }
        val hasProviderChoice = providerControls && !catalog && alternatives.isNotEmpty()
        holder.route.isVisible = providerControls && !catalog && !hasProviderChoice
        holder.route.text = row.routingLabel
        val compact = source == Source.FAVORITES
        holder.favoriteProviderSlot.isVisible = compact && hasProviderChoice
        holder.providerDropdown.isVisible = !compact && hasProviderChoice
        val dropdown = if (compact) holder.favoriteProvider else holder.providerDropdown
        dropdown.text = row.routingLabel
        dropdown.contentDescription =
            context.getString(R.string.model_picker_provider_desc, target.modelId)
        dropdown.setOnClickListener { anchor ->
            // Size the menu to provider names, even when the active name is short.
            val popup = CompactActionPopup(context, anchor)
            alternatives.forEachIndexed { order, index -> popup.add(index + 1, order, row.providerNames[index]) }
            popup.onAction { id ->
                onProvider(row, source, row.providerOptions[id - 1])
                true
            }.show()
        }
        holder.warning.isVisible = !catalog && target in unavailable

        holder.pin.isVisible = !catalog && row.pinned
        holder.pin.setOnClickListener { onPin(settings, false) }

        val thinkingIndicatorEnabled = Preferences.getPreferences(context, "").getThinkingModelIndicatorEnabled()
        val showsReasoning = thinkingIndicatorEnabled &&
            scope != ModelPickerScope.IMAGE_GENERATION &&
            (capability.isReasoningCapable || row.advertisesReasoning)
        // Reasoning settings belong to chat models; the Summarizer does not
        // send them, so its rows only show whether a model reasons.
        val canConfigure = !catalog && capability.hasConfigurableSetting && scope == ModelPickerScope.CHAT
        holder.reasoningIndicator.isVisible = showsReasoning && !canConfigure
        holder.reasoning.isVisible = showsReasoning && canConfigure
        holder.reasoning.setOnClickListener {
            if (onReasoning != null) onReasoning.invoke(target)
            else context.startActivity(ReasoningSettingsActivity.createIntent(context, target.modelId, target.endpointId))
        }

        holder.routing.isVisible = providerControls
        holder.routingFrame.isVisible = providerControls
        holder.providerWarning.isVisible = providerControls && source == Source.FAVORITES && row.defaultProviderUnavailable
        holder.providerWarning.setOnClickListener { onRoute(target) }
        // The chat Favorites gear edits the full profile. Parallel selections
        // keep their separate draft configuration and routing actions.
        val profileGear = providerControls && source == Source.FAVORITES &&
            scope == ModelPickerScope.CHAT && onParameters == null
        holder.routing.contentDescription = if (profileGear) {
            context.getString(R.string.quick_edit_model_profile_desc)
        } else context.getString(R.string.favorite_routing_settings_desc, target.modelId)
        holder.routing.setImageResource(
            when {
                profileGear -> R.drawable.ic_model_settings
                source == Source.RECENT || catalog -> R.drawable.ic_provider_settings
                routingConfigured -> R.drawable.ic_settings
                else -> R.drawable.ic_settings_outline
            }
        )
        holder.routing.setOnClickListener {
            if (profileGear) {
                context.startActivity(
                    org.teslasoft.assistant.ui.activities.FavoriteModelProfileActivity.createIntent(
                        context, target.modelId, target.endpointId, chatId
                    )
                )
            } else onRoute(target)
        }

        holder.menu.setOnClickListener { anchor ->
            // Read actions at tap time. The visible list keeps its original order
            // and membership until the user leaves the tab or explicitly sorts.
            val entry = savedEntry?.invoke(target)
            val pinned = if (savedEntry == null) row.pinned else entry?.get("pinned") == "true"
            val saved = if (savedEntry == null) row.saved else entry != null
            val popup = CompactActionPopup(context, anchor)
            popup.add(PIN, 0, context.getString(if (pinned) R.string.chat_menu_unpin else R.string.chat_menu_pin))
            popup.add(FAVORITE, 1, context.getString(if (saved) R.string.model_picker_unfavorite else R.string.model_picker_favorite))
            val fullProfile = (catalog || source == Source.RECENT) && providerControls && scope == ModelPickerScope.CHAT && onParameters == null
            if (fullProfile || (!catalog && !profileGear && modelSettingsEnabled && scope != ModelPickerScope.IMAGE_GENERATION)) {
                popup.add(MODEL_SETTINGS, 2, context.getString(R.string.model_picker_model_settings))
            }
            if (source == Source.RECENT) popup.add(DELETE, 3, context.getString(R.string.btn_delete))
            popup.onAction { action ->
                when (action) {
                    PIN -> onPin(settings, !pinned)
                    FAVORITE -> if (saved) {
                        // Unfavorite removes saved routing, never the Recent entry.
                        onDelete(target, Source.FAVORITES)
                    } else onFavorite(settings)
                    MODEL_SETTINGS -> if (onParameters != null) {
                        onParameters.invoke(target)
                    } else if (fullProfile || (scope == ModelPickerScope.CHAT && source == Source.FAVORITES)) {
                        context.startActivity(
                            org.teslasoft.assistant.ui.activities.FavoriteModelProfileActivity.createIntent(
                                context, target.modelId, target.endpointId, chatId
                            )
                        )
                    } else {
                        context.startActivity(
                            ModelParametersActivity.createIntent(context, target.modelId, target.endpointId, chatId, scope)
                        )
                    }
                    DELETE -> onDelete(target, source)
                }
                true
            }.show()
        }
        return view
    }

    private fun subtitle(row: Row): String =
        context.getString(R.string.model_picker_routing_subtitle, row.profileName, row.routingLabel)

    private class Holder(view: View) {
        val card: View = view.findViewById(R.id.model_picker_card)
        val name: TextView = view.findViewById(R.id.model_picker_model_name)
        val providerLine: View = view.findViewById(R.id.model_picker_provider_line)
        val separator: TextView = view.findViewById(R.id.model_picker_separator)
        val subtitle: View = view.findViewById(R.id.model_picker_model_subtitle)
        val profile: TextView = view.findViewById(R.id.model_picker_profile)
        val route: TextView = view.findViewById(R.id.model_picker_route)
        val providerDropdown: TextView = view.findViewById(R.id.model_picker_provider_dropdown)
        val favoriteProviderSlot: View = view.findViewById(R.id.favorite_provider_slot)
        val favoriteProvider: TextView = view.findViewById(R.id.favorite_provider_dropdown)
        val pin: ImageButton = view.findViewById(R.id.model_picker_pin)
        val warning: View = view.findViewById(R.id.model_picker_unavailable)
        val reasoningIndicator: View = view.findViewById(R.id.model_picker_reasoning_indicator)
        val reasoning: ImageButton = view.findViewById(R.id.btn_reasoning_settings)
        val routing: ImageButton = view.findViewById(R.id.btn_routing_settings)
        val routingFrame: View = view.findViewById(R.id.model_picker_routing_frame)
        val providerWarning: View = view.findViewById(R.id.model_picker_provider_warning)
        val menu: ImageButton = view.findViewById(R.id.model_picker_menu)
    }

    private companion object {
        const val PIN = 1
        const val FAVORITE = 2
        const val MODEL_SETTINGS = 4
        const val DELETE = 3
    }
}

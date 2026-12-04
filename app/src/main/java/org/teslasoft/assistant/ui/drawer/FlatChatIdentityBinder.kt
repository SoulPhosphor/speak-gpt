package org.teslasoft.assistant.ui.drawer

import org.teslasoft.assistant.ui.style.UiAppearance

import android.content.res.ColorStateList
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import java.io.File
import androidx.fragment.app.FragmentActivity
import com.google.android.material.color.MaterialColors
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.GlobalPreferences
import org.teslasoft.assistant.preferences.PersonaPreferences
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.chatnavigation.ChatListIndex
import org.teslasoft.assistant.preferences.memory.AnalysisBookmark
import org.teslasoft.assistant.preferences.profileimages.ProfileImageShape
import org.teslasoft.assistant.util.ProfileImageBinder
import org.teslasoft.assistant.util.ProfileImageResolver

/** Shared identity/optional-metadata binding for drawer chats and Search results. */
class FlatChatIdentityBinder(
    private val activity: FragmentActivity,
    itemView: View,
    private val displayPreferences: Preferences,
    private val companionImages: CompanionImageLookup
) {
    private val title: TextView = itemView.findViewById(R.id.flat_chat_title)
    private val leading: ImageView = itemView.findViewById(R.id.flat_chat_leading_icon)
    private val model: TextView = itemView.findViewById(R.id.flat_chat_model)
    private val memory: TextView = itemView.findViewById(R.id.flat_chat_memory)
    private val imageFrame: View = itemView.findViewById(R.id.flat_chat_image_frame)
    private val image: ImageView = itemView.findViewById(R.id.flat_chat_image)
    private val bookmarkIndicator: ImageView = itemView.findViewById(R.id.flat_chat_bookmark_indicator)
    private val bookmarkOverlay: ImageView = itemView.findViewById(R.id.flat_chat_bookmark_overlay)

    fun reset() {
        model.visibility = View.GONE
        model.text = ""
        memory.visibility = View.GONE
        memory.text = ""
        imageFrame.visibility = View.GONE
        bookmarkOverlay.visibility = View.GONE
        bookmarkIndicator.visibility = View.GONE
        leading.visibility = View.GONE
        leading.setImageDrawable(null)
        ProfileImageBinder.bind(activity, image, null, ProfileImageShape.DEFAULT) {
            it.setImageDrawable(null)
        }
        title.setTextColor(MaterialColors.getColor(title, com.google.android.material.R.attr.colorOnSurface))
        title.setTypeface(UiAppearance.font(title.context, R.attr.appDrawerFontFamily), UiAppearance.integer(title.context, R.attr.appDrawerRegularTextStyle))
    }

    /**
     * Draws a chat row from its prepared details alone; no chat file is opened
     * here. [index] is null only for a chat that could not be read (locked or
     * damaged), which shows its title and start date.
     */
    fun bind(chatId: String, displayTitle: String, pinned: Boolean, current: Boolean,
        index: ChatListIndex.Entry?, startedAt: Long?, showBookmarkIndicator: Boolean = true,
        onBookmarkIndicatorClick: (() -> Unit)? = null) {
        reset()
        title.text = displayTitle
        if (displayPreferences.getShowCompanionImagesInChatList()) {
            imageFrame.visibility = View.VISIBLE
            ProfileImageBinder.bind(
                activity,
                image,
                index?.let { companionImages.imageFor(it.companionId) },
                GlobalPreferences.getPreferences(activity).getProfileImageShape()
            ) { it.setImageResource(R.drawable.ic_assistant_navigation) }
            bookmarkOverlay.visibility = if (pinned) View.VISIBLE else View.GONE
        } else if (pinned) {
            leading.visibility = View.VISIBLE
            leading.setImageResource(R.drawable.ic_bookmark_filled)
            leading.imageTintList = ColorStateList.valueOf(
                MaterialColors.getColor(leading, androidx.appcompat.R.attr.colorPrimary)
            )
        }
        bookmarkIndicator.visibility = if (showBookmarkIndicator && displayPreferences.getShowBookmarkIndicatorInChatList() &&
            index?.hasBookmarks == true) View.VISIBLE else View.GONE
        // Tapping the star opens the chat's bookmarks.
        bookmarkIndicator.setOnClickListener(onBookmarkIndicatorClick?.let { open -> View.OnClickListener { open() } })
        bookmarkIndicator.isClickable = onBookmarkIndicatorClick != null
        val metadata = ChatListDetails.metadata(
            if (displayPreferences.getShowChatStartDateInChatList()) startedAt else null,
            if (displayPreferences.getShowModelNamesInChatList()) index?.displayModel else null
        )
        model.text = metadata
        model.visibility = if (metadata.isEmpty()) View.GONE else View.VISIBLE
        if (displayPreferences.getShowMemoryStatusOnChatList() && index != null) {
            val state = AnalysisBookmark.chatListState(index.memoryExcluded, index.memoryState)
            if (state != null) {
                memory.visibility = View.VISIBLE
                memory.text = activity.getString(when (state) {
                    "pending" -> R.string.memory_marker_pending
                    "partial" -> R.string.memory_marker_partial
                    "processing" -> R.string.memory_marker_processing
                    "partial_paused" -> R.string.memory_marker_partial_paused
                    "processed" -> R.string.memory_marker_processed
                    "processed_excluded" -> R.string.memory_marker_processed_excluded
                    else -> R.string.memory_marker_excluded
                })
            }
        }
        if (current) {
            title.setTextColor(MaterialColors.getColor(title, androidx.appcompat.R.attr.colorPrimary))
            title.setTypeface(UiAppearance.font(title.context, R.attr.appDrawerFontFamily), UiAppearance.integer(title.context, R.attr.appDrawerEmphasisTextStyle))
        }
    }

}

/** Each companion's picture, looked up in the background when the list is
 *  loaded so drawing a row never has to look it up. */
class CompanionImageLookup(private val activity: FragmentActivity) {
    private val files = java.util.concurrent.ConcurrentHashMap<String, java.util.Optional<File>>()

    /** Worker thread. Looks up (again) the pictures of [companionIds] and
     *  returns the companions whose picture changed since it was last shown. */
    fun prepare(companionIds: Collection<String>): Set<String> {
        val changed = HashSet<String>()
        companionIds.toSet().forEach { id ->
            val now = java.util.Optional.ofNullable(resolve(id))
            val before = files.put(id, now)
            if (before != null && before != now) changed.add(id)
        }
        return changed
    }

    fun imageFor(companionId: String): File? =
        files.getOrPut(companionId) { java.util.Optional.ofNullable(resolve(companionId)) }.orElse(null)

    private fun resolve(companionId: String): File? {
        val ref = if (companionId.isNotEmpty()) try {
            PersonaPreferences.getPersonaPreferences(activity).getPersonaAvatarRef(companionId)
        } catch (_: Exception) { "" } else ""
        return ProfileImageResolver.resolveAiImageFile(activity, ref)
    }
}

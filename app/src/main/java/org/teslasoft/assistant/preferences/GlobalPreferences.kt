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

package org.teslasoft.assistant.preferences

import android.content.Context
import android.content.SharedPreferences

class GlobalPreferences private constructor(private var gp: SharedPreferences) {
    companion object {
        private var preferences: GlobalPreferences? = null
        fun getPreferences(context: Context) : GlobalPreferences {
            if (preferences == null) preferences = GlobalPreferences(context.getSharedPreferences("settings", Context.MODE_PRIVATE))

            return preferences!!
        }
    }

    /**
     * Get amoled pitch black mode
     *
     * @return amoled pitch black mode
     * */
    fun getAmoledPitchBlack() : Boolean {
        // Legacy preference is retained on disk; palettes now own the appearance.
        return false
    }

    /**
     * Get UI color palette (see ui-redesign-plan.md). Global, not per-chat.
     *
     * @return palette key, default "base" (the temporary shared base)
     * */
    fun getUiPalette() : String {
        return gp.getString("ui_palette", "base") ?: "base"
    }

    /**
     * Set UI color palette. Activities apply it on their next onCreate;
     * the theme picker must call recreate() for an immediate change.
     *
     * @param palette palette key
     * */
    fun setUiPalette(palette: String) {
        gp.edit().putString("ui_palette", palette).apply()
    }

    /**
     * The Personal Default (shown in the UI as "Personal Default"; this key
     * predates that name - it was "Default User Image" before the Global
     * Default Image existed, see [getGlobalDefaultImageRef]): the bare hash
     * of a saved Profile Image used when the active user identity (Roleplay
     * Character, then My Persona) has no image of its own. Optional - if
     * unset, the user side falls through to the Global Default. "" means
     * none is set. The catalog/files live in profile_images.db; this only
     * references.
     *
     * @return the image hash, or "" for none
     * */
    fun getDefaultUserImageRef() : String {
        return gp.getString("default_user_image_ref", "") ?: ""
    }

    /**
     * Set the Default User Image reference. Pass "" to clear it (Remove
     * Picture) — this only drops the reference and never deletes the saved
     * gallery image.
     *
     * @param ref the image hash, or "" for none
     * */
    fun setDefaultUserImageRef(ref: String) {
        gp.edit().putString("default_user_image_ref", ref).apply()
    }

    /**
     * The Global Default Image (owner ruling, July 19 2026 - see the
     * ADDENDUM in profile-images-plan.md): one shared Profile Image used as
     * the ultimate fallback on BOTH the Companion side and the user side,
     * when nothing more specific is available (including when
     * [getDefaultUserImageRef] - the Personal Default - is itself unset).
     * "" means not yet seeded; [GlobalDefaultImageSeeder] fills this in
     * automatically the first time it is needed. A SEPARATE key from
     * default_user_image_ref - the two are independent preferences.
     *
     * @return the image hash, or "" for none
     * */
    fun getGlobalDefaultImageRef() : String {
        return gp.getString("global_default_image_ref", "") ?: ""
    }

    /**
     * Set the Global Default Image reference. Pass "" to clear it - this
     * only drops the reference and never deletes the saved gallery image.
     *
     * @param ref the image hash, or "" for none
     * */
    fun setGlobalDefaultImageRef(ref: String) {
        gp.edit().putString("global_default_image_ref", ref).apply()
    }

    /**
     * Default Shape applied to uploaded Profile Images (never to built-in
     * glyph avatars or the generic user icon). One of "flower" | "circle" |
     * "square"; defaults to "circle".
     *
     * @return the shape key
     * */
    fun getProfileImageShape() : String {
        // Owner ruling (July 19 2026): Circle is the default when none is set.
        return gp.getString("profile_image_shape", "circle") ?: "circle"
    }

    /**
     * Set the Default Shape for uploaded Profile Images.
     *
     * @param shape one of "flower" | "circle" | "square"
     * */
    fun setProfileImageShape(shape: String) {
        gp.edit().putString("profile_image_shape", shape).apply()
    }

    /**
     * Show Labels (Profile Images gallery, owner ruling July 19 2026):
     * whether the small status label (Unused / Missing / Corrupted /
     * Default) renders at the bottom of each gallery tile. Defaults to
     * true. The Default checkmark badge on the current Default Avatar /
     * Default Personal Avatar tile is independent of this and always shows
     * regardless of this setting.
     *
     * @return true if labels should render
     * */
    fun getProfileImageShowLabels() : Boolean {
        return gp.getBoolean("profile_image_show_labels", true)
    }

    /**
     * Set whether Profile Images gallery tile status labels render.
     *
     * @param show true to show labels
     * */
    fun setProfileImageShowLabels(show: Boolean) {
        gp.edit().putBoolean("profile_image_show_labels", show).apply()
    }

    /**
     * Read Formatting Language: whether spoken replies read Markdown
     * formatting out loud. Global, one switch for the whole app. Default
     * false (off) — replies are spoken as plain words and symbols like #, *,
     * table lines and dividers are not pronounced; fenced code blocks are
     * replaced by a short spoken note. When true, replies are spoken exactly
     * as written. Affects text-to-speech only, never on-screen rendering.
     *
     * @return true if formatting should be read aloud
     * */
    fun getReadFormattingLanguage() : Boolean {
        return gp.getBoolean("read_formatting_language", false)
    }

    /**
     * Set whether spoken replies read Markdown formatting out loud.
     *
     * @param read true to read formatting aloud
     * */
    fun setReadFormattingLanguage(read: Boolean) {
        gp.edit().putBoolean("read_formatting_language", read).apply()
    }

    /** Runtime compatibility evidence is independent from the user's image selections. */
    fun getImageCompatibilityEvidence(scope: String): String? =
        gp.getString("image_compatibility_$scope", null)

    /** Commit before returning from the provider error. Roll back Android's memory-first edit on failure. */
    @Synchronized
    fun commitImageCompatibilityEvidence(scope: String, json: String): Boolean {
        val key = "image_compatibility_$scope"
        val previous = gp.getString(key, null)
        return try {
            val editor = gp.edit()
            editor.putString(key, json)
            if (editor.commit()) true else {
                restoreImageCompatibilityEvidence(key, previous)
                false
            }
        } catch (_: Exception) {
            restoreImageCompatibilityEvidence(key, previous)
            false
        }
    }

    private fun restoreImageCompatibilityEvidence(key: String, previous: String?) {
        try {
            val editor = gp.edit()
            if (previous == null) editor.remove(key) else editor.putString(key, previous)
            editor.commit()
        } catch (_: Exception) { }
    }
}

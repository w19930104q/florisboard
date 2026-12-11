/*
 * Copyright (C) 2026 The FlorisBoard Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package dev.patrickgold.florisboard.ime.session

import dev.patrickgold.florisboard.ime.core.Subtype

/**
 * Pure recovery decisions shared by the Android lifecycle integration and repository unit tests.
 *
 * Keeping the matching rules here makes process-recreation behavior independent from Android
 * framework types and easy to verify with the bundled session samples.
 */
object SessionRecoveryPolicy {
    fun selectSubtype(
        subtypes: List<Subtype>,
        restoredSubtypeId: Long?,
        restoredLanguageTag: String?,
        persistedActiveSubtypeId: Long,
    ): Subtype? {
        return subtypes.find { it.id == restoredSubtypeId }
            ?: restoredLanguageTag?.let { tag ->
                subtypes.firstOrNull { it.primaryLocale.languageTag() == tag }
            }
            ?: subtypes.find { it.id == persistedActiveSubtypeId }
            ?: subtypes.firstOrNull()
    }

    fun belongsToEditor(
        draft: ComposingDraftState,
        editorPackageName: String?,
        editorFieldId: Int,
    ): Boolean {
        if (draft.packageName != null && draft.packageName != editorPackageName) return false
        if (draft.fieldId != null && draft.fieldId > 0 && draft.fieldId != editorFieldId) return false
        return true
    }

    /**
     * An active K3 composition ends at the cursor. When the target editor retained the composing
     * span, the recovered draft is therefore the suffix of the text currently before the cursor.
     */
    fun isDraftRetainedByEditor(draftText: String, textBeforeCursor: String): Boolean {
        return draftText.isNotEmpty() && textBeforeCursor.endsWith(draftText)
    }
}

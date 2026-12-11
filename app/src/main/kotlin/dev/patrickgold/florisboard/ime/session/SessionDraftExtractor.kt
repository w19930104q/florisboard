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

import dev.patrickgold.florisboard.ime.keyboard3.ImeState

/**
 * Extracts the current unfinished composition from the K3 content snapshot.
 *
 * K3 exposes the active composition as a range inside the tracked text-before-cursor window and
 * derives its text via [org.k3lp.runtime.K3Content.compositionText]. Only this active composition
 * is treated as unsaved input; text that has already been committed is owned by the editor.
 */
object SessionDraftExtractor {
    fun extract(state: ImeState): ComposingDraftState? {
        val draftText = state.content.compositionText
            ?.takeIf { it.isNotEmpty() }
            ?.take(KeyboardSessionSnapshot.MAX_DRAFT_LENGTH)
            ?: return null
        val composition = state.content.composition
        val editorInfo = state.editor.info
        return ComposingDraftState(
            text = draftText,
            cursorOffset = draftText.length,
            packageName = editorInfo.packageName,
            fieldId = editorInfo.fieldId.takeIf { it > 0 },
            compositionStart = composition?.min,
            compositionEnd = composition?.max,
        )
    }
}

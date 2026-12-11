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

import dev.patrickgold.florisboard.ime.ImeUiMode
import dev.patrickgold.florisboard.ime.keyboard3.touch.InputShiftState
import kotlinx.serialization.Serializable

/**
 * Durable representation of the small amount of keyboard runtime state that must survive
 * the IME process being reclaimed by the system.
 *
 * The snapshot is intentionally bounded and does not contain clipboard entries, extension
 * data, or editor contents managed by the target application. Those are already persisted in
 * their own stores or remain in the connected editor.
 */
@Serializable
data class KeyboardSessionSnapshot(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val savedAtEpochMs: Long = 0L,
    val activeSubtypeId: Long = UNKNOWN_SUBTYPE_ID,
    val activeLanguageTag: String? = null,
    val shiftState: String = InputShiftState.UNSHIFTED.name,
    val touchLayerId: String? = null,
    val uiMode: String = ImeUiMode.TEXT.name,
    val clipboardPanel: ClipboardPanelState = ClipboardPanelState(),
    val composingDraft: ComposingDraftState? = null,
) {
    /**
     * Returns a copy with values normalized to supported enum names and bounded payloads.
     * Corrupt or forward-compatible partial data must never prevent keyboard startup.
     */
    fun sanitized(): KeyboardSessionSnapshot {
        val normalizedShift = runCatching { InputShiftState.valueOf(shiftState) }
            .getOrDefault(InputShiftState.UNSHIFTED)
        val normalizedUiMode = runCatching { ImeUiMode.valueOf(uiMode) }
            .getOrDefault(ImeUiMode.TEXT)
        val normalizedClipboard = clipboardPanel.sanitized()
        val normalizedDraft = composingDraft?.sanitized()
        return copy(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            activeSubtypeId = activeSubtypeId.takeIf { it >= 0L } ?: UNKNOWN_SUBTYPE_ID,
            activeLanguageTag = activeLanguageTag?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_LANGUAGE_TAG_LENGTH),
            shiftState = normalizedShift.name,
            touchLayerId = touchLayerId?.trim()?.takeIf { it.isValidLayerId() }?.take(MAX_LAYER_ID_LENGTH),
            uiMode = normalizedUiMode.name,
            clipboardPanel = normalizedClipboard,
            composingDraft = normalizedDraft,
        )
    }

    val restoredShiftState: InputShiftState
        get() = runCatching { InputShiftState.valueOf(shiftState) }
            .getOrDefault(InputShiftState.UNSHIFTED)

    val restoredUiMode: ImeUiMode
        get() = runCatching { ImeUiMode.valueOf(uiMode) }
            .getOrDefault(ImeUiMode.TEXT)

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
        const val UNKNOWN_SUBTYPE_ID = -1L
        const val MAX_DRAFT_LENGTH = 4_096
        private const val MAX_LANGUAGE_TAG_LENGTH = 64
        private const val MAX_LAYER_ID_LENGTH = 64
        private const val MAX_FILTER_COUNT = 16
        private const val MAX_SCROLL_INDEX = 100_000
        private const val MAX_SCROLL_OFFSET = 100_000

        private fun String.isValidLayerId(): Boolean {
            return matches(Regex("[A-Za-z0-9][A-Za-z0-9_-]*"))
        }
    }
}

/**
 * Persisted state of the clipboard panel itself.
 *
 * [firstVisibleItemIndex] and [firstVisibleItemScrollOffsetPx] preserve the panel's list
 * position after the process is recreated. The filter set uses [dev.patrickgold.florisboard.ime.clipboard.provider.ItemType]
 * names so this model remains independent from Android and Room types.
 */
@Serializable
data class ClipboardPanelState(
    val visible: Boolean = false,
    val filterTypes: Set<String> = emptySet(),
    val filterRowExpanded: Boolean = false,
    val sensitiveContentRevealed: Boolean = false,
    val firstVisibleItemIndex: Int = 0,
    val firstVisibleItemScrollOffsetPx: Int = 0,
) {
    fun sanitized(): ClipboardPanelState {
        val validFilters = filterTypes
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filter { it in KNOWN_FILTER_TYPES }
            .distinct()
            .take(MAX_FILTER_COUNT)
            .toSet()
        return copy(
            filterTypes = validFilters,
            firstVisibleItemIndex = firstVisibleItemIndex.coerceIn(0, MAX_SCROLL_INDEX),
            firstVisibleItemScrollOffsetPx = firstVisibleItemScrollOffsetPx.coerceIn(0, MAX_SCROLL_OFFSET),
        )
    }

    companion object {
        private const val MAX_FILTER_COUNT = 16
        private const val MAX_SCROLL_INDEX = 100_000
        private const val MAX_SCROLL_OFFSET = 100_000
        private val KNOWN_FILTER_TYPES = setOf("TEXT", "IMAGE", "VIDEO")
    }
}

/**
 * A best-effort copy of text that had an active composition when the old process died.
 *
 * The target application may already retain the composing span. Recovery therefore checks the
 * newly connected editor before replaying this draft. Replaying it as composing text avoids
 * turning unfinished input into committed text.
 */
@Serializable
data class ComposingDraftState(
    val text: String,
    val cursorOffset: Int = text.length,
    val packageName: String? = null,
    val fieldId: Int? = null,
    val compositionStart: Int? = null,
    val compositionEnd: Int? = null,
    val savedAtEpochMs: Long = 0L,
) {
    fun sanitized(): ComposingDraftState? {
        val normalizedText = text.take(KeyboardSessionSnapshot.MAX_DRAFT_LENGTH)
        if (normalizedText.isEmpty()) return null
        return copy(
            text = normalizedText,
            cursorOffset = cursorOffset.coerceIn(0, normalizedText.length),
            packageName = packageName?.trim()?.takeIf { it.isNotEmpty() }?.take(255),
            fieldId = fieldId?.takeIf { it >= 0 },
            compositionStart = compositionStart?.takeIf { it >= 0 },
            compositionEnd = compositionEnd?.takeIf { it >= 0 },
        )
    }
}

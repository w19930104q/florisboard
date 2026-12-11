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

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Coordinates the durable session snapshot and the small Compose-visible clipboard panel state.
 *
 * The coordinator is owned by the application-scoped [dev.patrickgold.florisboard.ime.keyboard3.ImeController].
 * It keeps only the latest snapshot in memory, so a long typing session cannot accumulate snapshots.
 */
class KeyboardSessionCoordinator(
    private val store: KeyboardSessionSnapshotStore,
) {
    /**
     * Snapshot loaded from the previous process. It remains available for the first input view
     * startup and is consumed by [consumeRecovery].
     */
    val restoredSnapshot: KeyboardSessionSnapshot? = store.load()

    /**
     * Live clipboard panel UI state. Compose initializes its local scroll/filter state from this
     * flow and reports user changes back through [updateClipboardPanel].
     */
    private val mutableClipboardPanelState =
        MutableStateFlow(restoredSnapshot?.clipboardPanel ?: ClipboardPanelState())

    val clipboardPanelState: StateFlow<ClipboardPanelState> =
        mutableClipboardPanelState.asStateFlow()

    private val latestSnapshot = AtomicReference(restoredSnapshot ?: KeyboardSessionSnapshot())
    private val recoveryConsumed = AtomicBoolean(false)

    @Volatile
    private var persistenceArmed = false

    /**
     * Returns the previous-process snapshot exactly once. Repeated [handleStartInputView] calls
     * for extracting views or configuration updates must not reapply stale state.
     */
    fun consumeRecovery(): KeyboardSessionSnapshot? {
        return if (recoveryConsumed.compareAndSet(false, true)) restoredSnapshot else null
    }

    /**
     * Starts writing runtime snapshots. The first input-view restoration has already updated the
     * in-memory state by the time this is called.
     */
    fun armPersistence() {
        persistenceArmed = true
        flush()
    }

    fun updateClipboardPanel(panel: ClipboardPanelState) {
        val normalized = panel.sanitized()
        mutableClipboardPanelState.value = normalized
        updateLatest { it.copy(clipboardPanel = normalized) }
    }

    /**
     * Records the latest runtime state. Called from the controller's state flow collector.
     * Disk writes happen on the collector's background coroutine context.
     */
    fun recordRuntime(
        activeSubtypeId: Long,
        activeLanguageTag: String?,
        shiftState: String,
        touchLayerId: String?,
        uiMode: String,
        draft: ComposingDraftState?,
    ): KeyboardSessionSnapshot {
        val panel = clipboardPanelState.value.copy(visible = uiMode == "CLIPBOARD")
        val snapshot = KeyboardSessionSnapshot(
            activeSubtypeId = activeSubtypeId,
            activeLanguageTag = activeLanguageTag,
            shiftState = shiftState,
            touchLayerId = touchLayerId,
            uiMode = uiMode,
            clipboardPanel = panel,
            composingDraft = draft,
        ).sanitized()
        latestSnapshot.set(snapshot)
        if (persistenceArmed) {
            store.save(snapshot)
        }
        return snapshot
    }

    /**
     * Synchronously persists the latest in-memory snapshot. Used by lifecycle flush points such
     * as window hiding and service trimming.
     */
    fun flush() {
        latestSnapshot.get()?.let { store.save(it) }
    }

    private fun updateLatest(transform: (KeyboardSessionSnapshot) -> KeyboardSessionSnapshot) {
        val next = transform(latestSnapshot.get()).sanitized()
        latestSnapshot.set(next)
        if (persistenceArmed) {
            store.save(next)
        }
    }
}

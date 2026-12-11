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
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import java.io.File
import java.nio.file.Files

class KeyboardSessionPersistenceTest : FunSpec({
    fun newTempDir(): File = Files.createTempDirectory("floris-session-test").toFile()

    fun File.deleteTree() {
        deleteRecursively()
    }

    test("bundled sample restores language caps clipboard position and draft") {
        val sampleText = KeyboardSessionPersistenceTest::class.java
            .getResourceAsStream("/samples/keyboard-session-recovery.json")
            .shouldNotBeNull()
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        val dir = newTempDir()
        try {
            val sampleFile = File(dir, "keyboard-session-recovery.json").apply { writeText(sampleText) }
            val snapshot = KeyboardSessionSnapshotStore(sampleFile).load().shouldNotBeNull()

            snapshot.activeSubtypeId shouldBe 80200001L
            snapshot.activeLanguageTag shouldBe "zh-CN"
            snapshot.restoredShiftState shouldBe InputShiftState.CAPS_LOCK
            snapshot.restoredUiMode shouldBe ImeUiMode.CLIPBOARD
            snapshot.touchLayerId shouldBe "caps"
            snapshot.clipboardPanel.filterTypes shouldBe setOf("TEXT", "IMAGE")
            snapshot.clipboardPanel.filterRowExpanded shouldBe true
            snapshot.clipboardPanel.firstVisibleItemIndex shouldBe 17
            snapshot.clipboardPanel.firstVisibleItemScrollOffsetPx shouldBe 123
            snapshot.composingDraft.shouldNotBeNull().let { draft ->
                draft.text shouldBe "你好，世界"
                draft.packageName shouldBe "com.example.chat"
                draft.fieldId shouldBe 1001
            }

            // A second store instance is the same state as a newly recreated keyboard process.
            val durableFile = File(dir, KeyboardSessionSnapshotStore.DEFAULT_FILE_NAME)
            sampleFile.copyTo(durableFile, overwrite = true)
            val restarted = KeyboardSessionSnapshotStore(durableFile).load().shouldNotBeNull()
            restarted shouldBe snapshot
        } finally {
            dir.deleteTree()
        }
    }

    test("save and load round trips bounded session state across store instances") {
        val dir = newTempDir()
        try {
            val file = File(dir, "floris-keyboard-session.json")
            val snapshot = KeyboardSessionSnapshot(
                activeSubtypeId = 42L,
                activeLanguageTag = "fr-FR",
                shiftState = InputShiftState.CAPS_LOCK.name,
                touchLayerId = "caps",
                uiMode = ImeUiMode.CLIPBOARD.name,
                clipboardPanel = ClipboardPanelState(
                    visible = true,
                    filterTypes = setOf("TEXT", "VIDEO"),
                    filterRowExpanded = true,
                    sensitiveContentRevealed = true,
                    firstVisibleItemIndex = 31,
                    firstVisibleItemScrollOffsetPx = 2048,
                ),
                composingDraft = ComposingDraftState(
                    text = "composition still unsent",
                    cursorOffset = 24,
                    packageName = "com.example.editor",
                    fieldId = 7,
                    compositionStart = 10,
                    compositionEnd = 34,
                ),
            )

            KeyboardSessionSnapshotStore(file, clock = { 12_345L }).save(snapshot) shouldBe true
            File(dir, ".${file.name}.tmp").exists() shouldBe false

            val loaded = KeyboardSessionSnapshotStore(file).load().shouldNotBeNull()
            loaded.savedAtEpochMs shouldBe 12_345L
            loaded.activeSubtypeId shouldBe 42L
            loaded.activeLanguageTag shouldBe "fr-FR"
            loaded.restoredShiftState shouldBe InputShiftState.CAPS_LOCK
            loaded.restoredUiMode shouldBe ImeUiMode.CLIPBOARD
            loaded.clipboardPanel.firstVisibleItemIndex shouldBe 31
            loaded.clipboardPanel.firstVisibleItemScrollOffsetPx shouldBe 2048
            loaded.clipboardPanel.filterTypes shouldBe setOf("TEXT", "VIDEO")
            loaded.composingDraft?.text shouldBe "composition still unsent"
        } finally {
            dir.deleteTree()
        }
    }

    test("missing corrupt and oversized snapshots fall back to null") {
        val dir = newTempDir()
        try {
            KeyboardSessionSnapshotStore(File(dir, "missing.json")).load() shouldBe null

            val corrupt = File(dir, "corrupt.json").apply { writeText("{this is not valid json") }
            KeyboardSessionSnapshotStore(corrupt).load() shouldBe null

            val oversized = File(dir, "oversized.json").apply {
                writeText("x".repeat(KeyboardSessionSnapshotStore.MAX_SNAPSHOT_FILE_BYTES + 1))
            }
            KeyboardSessionSnapshotStore(oversized).load() shouldBe null
        } finally {
            dir.deleteTree()
        }
    }

    test("sanitization normalizes unsafe or out of range values") {
        val dirty = KeyboardSessionSnapshot(
            schemaVersion = 99,
            activeSubtypeId = -9L,
            activeLanguageTag = "zh-CN".repeat(20),
            shiftState = "UNKNOWN_SHIFT",
            touchLayerId = "invalid layer",
            uiMode = "UNKNOWN_UI_MODE",
            clipboardPanel = ClipboardPanelState(
                filterTypes = setOf("TEXT", "UNKNOWN_FILTER", "text"),
                firstVisibleItemIndex = Int.MAX_VALUE,
                firstVisibleItemScrollOffsetPx = -1,
            ),
            composingDraft = ComposingDraftState(
                text = "a".repeat(KeyboardSessionSnapshot.MAX_DRAFT_LENGTH + 900),
                cursorOffset = 9_999,
                packageName = "p".repeat(300),
                fieldId = -2,
                compositionStart = -1,
                compositionEnd = 12,
            ),
        )

        val clean = dirty.sanitized()
        clean.schemaVersion shouldBe KeyboardSessionSnapshot.CURRENT_SCHEMA_VERSION
        clean.activeSubtypeId shouldBe KeyboardSessionSnapshot.UNKNOWN_SUBTYPE_ID
        clean.activeLanguageTag?.length shouldBe 64
        clean.restoredShiftState shouldBe InputShiftState.UNSHIFTED
        clean.restoredUiMode shouldBe ImeUiMode.TEXT
        clean.touchLayerId shouldBe null
        clean.clipboardPanel.filterTypes shouldBe setOf("TEXT")
        clean.clipboardPanel.firstVisibleItemIndex shouldBe 100_000
        clean.clipboardPanel.firstVisibleItemScrollOffsetPx shouldBe 0
        clean.composingDraft.shouldNotBeNull().let { draft ->
            draft.text.length shouldBe KeyboardSessionSnapshot.MAX_DRAFT_LENGTH
            draft.cursorOffset shouldBe KeyboardSessionSnapshot.MAX_DRAFT_LENGTH
            draft.packageName?.length shouldBe 255
            draft.fieldId shouldBe null
            draft.compositionStart shouldBe null
            draft.compositionEnd shouldBe 12
        }
    }

    test("coordinator consumes recovery once and keeps one latest snapshot during long use") {
        val dir = newTempDir()
        try {
            val file = File(dir, KeyboardSessionSnapshotStore.DEFAULT_FILE_NAME)
            KeyboardSessionSnapshotStore(file).save(
                KeyboardSessionSnapshot(
                    activeSubtypeId = 80200001L,
                    activeLanguageTag = "zh-CN",
                    shiftState = InputShiftState.CAPS_LOCK.name,
                    uiMode = ImeUiMode.CLIPBOARD.name,
                    clipboardPanel = ClipboardPanelState(
                        filterTypes = setOf("TEXT"),
                        firstVisibleItemIndex = 17,
                        firstVisibleItemScrollOffsetPx = 123,
                    ),
                ),
            )

            val coordinator = KeyboardSessionCoordinator(KeyboardSessionSnapshotStore(file))
            coordinator.restoredSnapshot.shouldNotBeNull().activeSubtypeId shouldBe 80200001L
            coordinator.clipboardPanelState.value.firstVisibleItemIndex shouldBe 17
            coordinator.consumeRecovery() shouldBe coordinator.restoredSnapshot
            coordinator.consumeRecovery() shouldBe null

            coordinator.updateClipboardPanel(
                ClipboardPanelState(
                    filterTypes = setOf("TEXT", "BOGUS"),
                    firstVisibleItemIndex = 123_456_789,
                ),
            )
            coordinator.clipboardPanelState.value.filterTypes shouldBe setOf("TEXT")
            coordinator.clipboardPanelState.value.firstVisibleItemIndex shouldBe 100_000
            coordinator.flush()

            coordinator.armPersistence()
            repeat(3_600) { second ->
                coordinator.recordRuntime(
                    activeSubtypeId = 80200001L,
                    activeLanguageTag = "zh-CN",
                    shiftState = if (second % 2 == 0) {
                        InputShiftState.CAPS_LOCK.name
                    } else {
                        InputShiftState.UNSHIFTED.name
                    },
                    touchLayerId = "layer-$second",
                    uiMode = ImeUiMode.TEXT.name,
                    draft = if (second == 3_599) {
                        ComposingDraftState(text = "最后一刻未上屏内容", packageName = "com.example.chat", fieldId = 1001)
                    } else {
                        null
                    },
                )
            }

            val afterOneHourOfUpdates = KeyboardSessionSnapshotStore(file).load().shouldNotBeNull()
            afterOneHourOfUpdates.touchLayerId shouldBe "layer-3599"
            afterOneHourOfUpdates.composingDraft?.text shouldBe "最后一刻未上屏内容"
            file.length() shouldBeLessThan 32 * 1024
            File(dir, ".${file.name}.tmp").exists() shouldBe false
        } finally {
            dir.deleteTree()
        }
    }
})

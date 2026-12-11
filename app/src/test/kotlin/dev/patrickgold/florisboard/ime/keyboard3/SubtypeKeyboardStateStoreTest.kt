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

package dev.patrickgold.florisboard.ime.keyboard3

import dev.patrickgold.florisboard.ime.ImeUiMode
import dev.patrickgold.florisboard.ime.keyboard3.touch.FnKeyAction
import dev.patrickgold.florisboard.ime.keyboard3.touch.FnKeyArrangement
import dev.patrickgold.florisboard.ime.keyboard3.touch.InputShiftState
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class SubtypeKeyboardStateStoreTest : FunSpec({
    val availableLayers = setOf(
        ImeLayerIds.Base,
        ImeLayerIds.Shift,
        ImeLayerIds.Caps,
    )

    test("keeps separate keyboard state for each subtype") {
        val firstArrangement = FnKeyArrangement(
            simpleAction = FnKeyAction(ImeActions.ShowMediaPanel),
            longPressActions = listOf(FnKeyAction(ImeActions.ShowClipboardPanel)),
        )
        val secondArrangement = FnKeyArrangement.Default
        val store = SubtypeKeyboardStateStore(FnKeyArrangement.Default)
        val firstState = ImeState(
            touchLayerId = ImeLayerIds.Shift,
            flags = ImeStateFlags()
                .withInputShiftState(InputShiftState.SHIFTED_MANUAL)
                .withImeUiMode(ImeUiMode.MEDIA)
                .withKanaKata(true),
            fnKeyArrangement = firstArrangement,
        )
        val secondState = ImeState(
            touchLayerId = ImeLayerIds.Caps,
            flags = ImeStateFlags()
                .withInputShiftState(InputShiftState.CAPS_LOCK)
                .withImeUiMode(ImeUiMode.CLIPBOARD),
            fnKeyArrangement = secondArrangement,
        )

        store.save(1, firstState)
        store.save(2, secondState)

        repeat(50) {
            store.restore(1, ImeState(), availableLayers).also { restored ->
                restored.touchLayerId shouldBe ImeLayerIds.Shift
                restored.flags.inputShiftState shouldBe InputShiftState.SHIFTED_MANUAL
                restored.flags.imeUiMode shouldBe ImeUiMode.MEDIA
                restored.flags.isKanaKata shouldBe true
                restored.fnKeyArrangement shouldBe firstArrangement
            }
            store.restore(2, ImeState(), availableLayers).also { restored ->
                restored.touchLayerId shouldBe ImeLayerIds.Caps
                restored.flags.inputShiftState shouldBe InputShiftState.CAPS_LOCK
                restored.flags.imeUiMode shouldBe ImeUiMode.CLIPBOARD
                restored.fnKeyArrangement shouldBe secondArrangement
            }
        }
    }

    test("falls back to a valid text layer when a saved layer is unavailable") {
        val store = SubtypeKeyboardStateStore(FnKeyArrangement.Default)
        store.save(1, ImeState(
            touchLayerId = ImeLayerIds.Numrow,
            flags = ImeStateFlags().withInputShiftState(InputShiftState.CAPS_LOCK),
        ))

        val restored = store.restore(1, ImeState(), availableLayers)

        restored.touchLayerId shouldBe ImeLayerIds.Caps
        restored.flags.inputShiftState shouldBe InputShiftState.CAPS_LOCK
    }

    test("keeps custom function key arrangements independent of each other") {
        val customArrangement = FnKeyArrangement(
            simpleAction = FnKeyAction(ImeActions.ShowClipboardPanel),
            longPressActions = listOf(FnKeyAction(ImeActions.ShowMediaPanel)),
        )
        val store = SubtypeKeyboardStateStore(FnKeyArrangement.Default)

        store.updateFnKeyArrangement(1, customArrangement)

        store.fnKeyArrangement(1) shouldBe customArrangement
        store.fnKeyArrangement(2) shouldBe FnKeyArrangement.Default
    }
})

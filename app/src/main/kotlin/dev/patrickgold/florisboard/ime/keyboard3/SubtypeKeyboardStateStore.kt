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
import dev.patrickgold.florisboard.ime.keyboard3.touch.FnKeyArrangement
import dev.patrickgold.florisboard.ime.keyboard3.touch.InputShiftState
import org.k3lp.model.layer.K3LayerId

/**
 * Keyboard state which is specific to one subtype and must survive switches to another subtype.
 */
data class SubtypeKeyboardState(
    val touchLayerId: K3LayerId,
    val inputShiftState: InputShiftState,
    val imeUiMode: ImeUiMode,
    val fnKeyArrangement: FnKeyArrangement,
    val flags: ImeStateFlags,
)

class SubtypeKeyboardStateStore(
    private val defaultFnKeyArrangement: FnKeyArrangement,
) {
    private val states = mutableMapOf<Long, SubtypeKeyboardState>()

    fun save(subtypeId: Long, state: ImeState) {
        states[subtypeId] = SubtypeKeyboardState(
            touchLayerId = state.touchLayerId,
            inputShiftState = state.flags.inputShiftState,
            imeUiMode = state.flags.imeUiMode,
            fnKeyArrangement = state.fnKeyArrangement ?: defaultFnKeyArrangement,
            flags = state.flags,
        )
    }

    fun get(subtypeId: Long): SubtypeKeyboardState? = states[subtypeId]

    fun inputShiftState(subtypeId: Long): InputShiftState {
        return states[subtypeId]?.inputShiftState ?: InputShiftState.UNSHIFTED
    }

    fun touchLayerId(subtypeId: Long): K3LayerId {
        return states[subtypeId]?.touchLayerId ?: ImeLayerIds.Base
    }

    fun imeUiMode(subtypeId: Long): ImeUiMode {
        return states[subtypeId]?.imeUiMode ?: ImeUiMode.TEXT
    }

    fun restore(
        subtypeId: Long,
        state: ImeState,
        availableLayerIds: Set<K3LayerId>,
    ): ImeState {
        val savedState = states[subtypeId] ?: return state
        val touchLayerId = savedState.touchLayerId.takeIf { it in availableLayerIds }
            ?: savedState.inputShiftState.correspondingLayerId.takeIf { it in availableLayerIds }
            ?: ImeLayerIds.Base.takeIf { it in availableLayerIds }
            ?: availableLayerIds.firstOrNull()
            ?: ImeLayerIds.Base
        return state.copy(
            touchLayerId = touchLayerId,
            flags = state.flags
                .withInputShiftState(savedState.inputShiftState)
                .withImeUiMode(savedState.imeUiMode)
                .withSubtypeSelectionVisible(savedState.flags.isSubtypeSelectionVisible)
                .withLayoutDirection(savedState.flags.layoutDirection)
                .withKanaKata(savedState.flags.isKanaKata)
                .withCharHalfWidth(savedState.flags.isCharHalfWidth)
                .withKanaSmall(savedState.flags.isKanaSmall),
            fnKeyArrangement = savedState.fnKeyArrangement,
        )
    }

    fun fnKeyArrangement(subtypeId: Long): FnKeyArrangement {
        return states[subtypeId]?.fnKeyArrangement ?: defaultFnKeyArrangement
    }

    fun updateFnKeyArrangement(subtypeId: Long, fnKeyArrangement: FnKeyArrangement) {
        val current = states[subtypeId]
        states[subtypeId] = if (current == null) {
            SubtypeKeyboardState(
                touchLayerId = ImeLayerIds.Base,
                inputShiftState = InputShiftState.UNSHIFTED,
                imeUiMode = ImeUiMode.TEXT,
                fnKeyArrangement = fnKeyArrangement,
                flags = ImeStateFlags(),
            )
        } else {
            current.copy(fnKeyArrangement = fnKeyArrangement)
        }
    }
}

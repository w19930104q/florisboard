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
import dev.patrickgold.florisboard.lib.FlorisLocale
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class SessionRecoveryPolicyTest : FunSpec({
    val chineseSubtype = Subtype(
        id = 80200001L,
        primaryLocale = FlorisLocale.from("zh", "CN"),
        secondaryLocales = emptyList(),
    )
    val englishSubtype = Subtype(
        id = 80200002L,
        primaryLocale = FlorisLocale.from("en", "US"),
        secondaryLocales = emptyList(),
    )
    val subtypes = listOf(englishSubtype, chineseSubtype)

    test("restored subtype id has priority over the persisted id") {
        SessionRecoveryPolicy.selectSubtype(
            subtypes = subtypes,
            restoredSubtypeId = chineseSubtype.id,
            restoredLanguageTag = "en-US",
            persistedActiveSubtypeId = englishSubtype.id,
        ) shouldBe chineseSubtype
    }

    test("restored language tag resolves a subtype when the id changed") {
        SessionRecoveryPolicy.selectSubtype(
            subtypes = subtypes,
            restoredSubtypeId = 999L,
            restoredLanguageTag = "zh-CN",
            persistedActiveSubtypeId = englishSubtype.id,
        ) shouldBe chineseSubtype
    }

    test("persisted active subtype is used when no session identity matches") {
        SessionRecoveryPolicy.selectSubtype(
            subtypes = subtypes,
            restoredSubtypeId = null,
            restoredLanguageTag = null,
            persistedActiveSubtypeId = englishSubtype.id,
        ) shouldBe englishSubtype
    }

    test("first subtype is the final fallback") {
        SessionRecoveryPolicy.selectSubtype(
            subtypes = subtypes,
            restoredSubtypeId = null,
            restoredLanguageTag = null,
            persistedActiveSubtypeId = -1L,
        ) shouldBe englishSubtype
    }

    test("draft belongs to the same package and field") {
        val draft = ComposingDraftState(
            text = "未上屏",
            packageName = "com.example.chat",
            fieldId = 1001,
        )

        SessionRecoveryPolicy.belongsToEditor(draft, "com.example.chat", 1001) shouldBe true
        SessionRecoveryPolicy.belongsToEditor(draft, "com.other.app", 1001) shouldBe false
        SessionRecoveryPolicy.belongsToEditor(draft, "com.example.chat", 1002) shouldBe false
    }

    test("draft retained by editor is recognized as the cursor suffix") {
        SessionRecoveryPolicy.isDraftRetainedByEditor("你好", "前面的文字你好") shouldBe true
        SessionRecoveryPolicy.isDraftRetainedByEditor("你好", "前面的文字") shouldBe false
        SessionRecoveryPolicy.isDraftRetainedByEditor("hello", "hello world") shouldBe false
    }
})

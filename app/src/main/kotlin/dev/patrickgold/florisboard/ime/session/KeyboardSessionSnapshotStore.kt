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

import dev.patrickgold.florisboard.lib.devtools.flogWarning
import kotlinx.serialization.json.Json
import java.io.File

/**
 * File-backed storage for [KeyboardSessionSnapshot].
 *
 * Writes go to a temporary file in the same directory and are then renamed atomically. A killed
 * process can therefore leave either the previous complete snapshot or the new complete snapshot,
 * never a partially written JSON document.
 *
 * The store is synchronous and intentionally performs only a few kilobytes of I/O. Callers may
 * invoke it from a background coroutine or from a short lifecycle flush.
 */
class KeyboardSessionSnapshotStore(
    private val file: File,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        isLenient = false
    },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val writeLock = Any()

    @Volatile
    private var cachedSnapshot: KeyboardSessionSnapshot? = null

    /**
     * Loads and validates the snapshot. A missing or corrupt file returns null so the keyboard
     * can start with its normal defaults.
     */
    fun load(): KeyboardSessionSnapshot? {
        cachedSnapshot?.let { return it }
        if (!file.isFile) return null
        if (file.length() > MAX_SNAPSHOT_FILE_BYTES) {
            flogWarning {
                "Refusing to read oversized keyboard session snapshot " +
                    "${file.absolutePath}: ${file.length()} bytes"
            }
            return null
        }
        return try {
            val raw = file.readText(Charsets.UTF_8)
            if (raw.isBlank()) {
                null
            } else {
                json.decodeFromString<KeyboardSessionSnapshot>(raw).sanitized()
            }.also { cachedSnapshot = it }
        } catch (e: Throwable) {
            flogWarning { "Failed to read keyboard session snapshot from ${file.absolutePath}: ${e.message}" }
            null
        }
    }

    /**
     * Atomically persists [snapshot] and updates the in-memory cache. Returns true when the
     * durable file was replaced.
     */
    fun save(snapshot: KeyboardSessionSnapshot): Boolean {
        val normalized = snapshot.copy(savedAtEpochMs = clock()).sanitized()
        synchronized(writeLock) {
            return try {
                file.parentFile?.mkdirs()
                val tempFile = File(file.parentFile, ".${file.name}.tmp")
                tempFile.writeText(json.encodeToString(KeyboardSessionSnapshot.serializer(), normalized), Charsets.UTF_8)
                val renamed = tempFile.renameTo(file)
                if (!renamed) {
                    tempFile.copyTo(file, overwrite = true)
                    tempFile.delete()
                }
                cachedSnapshot = normalized
                true
            } catch (e: Throwable) {
                flogWarning { "Failed to write keyboard session snapshot to ${file.absolutePath}: ${e.message}" }
                false
            }
        }
    }

    fun clear() {
        synchronized(writeLock) {
            runCatching { file.delete() }
            cachedSnapshot = null
        }
    }

    companion object {
        const val DEFAULT_FILE_NAME = "floris-keyboard-session.json"

        /**
         * The current snapshot is a few kilobytes at most. The limit keeps a corrupt or externally
         * altered file from delaying process startup or consuming a large amount of heap.
         */
        const val MAX_SNAPSHOT_FILE_BYTES = 128 * 1024
    }
}

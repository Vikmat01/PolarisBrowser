package com.polaris.browser

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test

class BackupCommitTest {
    private val calls = mutableListOf<String>()

    private fun preferences(saved: Boolean): SharedPreferences {
        val loader = javaClass.classLoader
        val editor = Proxy.newProxyInstance(loader, arrayOf(SharedPreferences.Editor::class.java)) { self, method, _ ->
            calls.add(method.name)
            when (method.name) {
                "putBoolean", "clear" -> self
                "commit" -> saved
                else -> error(method.name)
            }
        }
        return Proxy.newProxyInstance(loader, arrayOf(SharedPreferences::class.java)) { _, method, _ ->
            require(method.name == "edit")
            editor
        } as SharedPreferences
    }

    @Test fun failedWritePropagates() {
        assertThrows(IllegalStateException::class.java) {
            preferences(false).commitChecked { clear() }
        }
        assertEquals(listOf("clear", "commit"), calls)
    }

    @Test fun writesOnceAfterChanges() {
        preferences(true).commitChecked { putBoolean("failed", false) }
        assertEquals(listOf("putBoolean", "commit"), calls)
    }

    @Test fun validationFailureDoesNotCommit() {
        assertThrows(IllegalArgumentException::class.java) {
            preferences(true).commitChecked { clear(); require(false) }
        }
        assertEquals(listOf("clear"), calls)
    }
}

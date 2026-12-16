package com.example.sipintar.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.sessionDataStore by preferencesDataStore(name = "session")

/** Persists the opaque session token. The token is mirrored in memory so the OkHttp interceptor never blocks on disk. */
class SessionStore(private val context: Context) {
    private val tokenKey = stringPreferencesKey("token")

    @Volatile
    var token: String? = null
        private set

    val tokenFlow: Flow<String?> = context.sessionDataStore.data.map { it[tokenKey] }

    suspend fun load(): String? = tokenFlow.first().also { token = it }

    suspend fun save(value: String) {
        token = value
        context.sessionDataStore.edit { it[tokenKey] = value }
    }

    suspend fun clear() {
        token = null
        context.sessionDataStore.edit { it.remove(tokenKey) }
    }
}

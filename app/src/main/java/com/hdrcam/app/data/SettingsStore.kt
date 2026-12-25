package com.hdrcam.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore("camera_settings")

class SettingsStore(private val context: Context) {
    private val key = stringPreferencesKey("settings")

    val settings: Flow<CameraSettings> = context.dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { CameraSettings.fromJson(it[key]) }

    suspend fun update(transform: (CameraSettings) -> CameraSettings) {
        context.dataStore.edit { it[key] = transform(CameraSettings.fromJson(it[key])).toJson() }
    }
}

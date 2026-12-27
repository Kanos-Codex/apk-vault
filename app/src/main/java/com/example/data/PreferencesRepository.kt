package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.vaultDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "apk_vault_preferences"
)

data class FilterSortPrefs(
    val appsFilter: AppFilter = AppFilter.USER,
    val appsSortOption: AppSortOption = AppSortOption.NAME,
    val appsSortOrder: SortOrder = SortOrder.ASC,
    val vaultFilter: AppFilter = AppFilter.ALL,
    val vaultSortOption: AppSortOption = AppSortOption.INSTALL_DATE,
    val vaultSortOrder: SortOrder = SortOrder.DESC,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val autoSaveToDownloads: Boolean = false,
    val exportNamingTemplate: com.example.export.ExportNamingTemplate =
        com.example.export.ExportNamingTemplate.APP_NAME_VERSION,
    val exportIncludeSplits: Boolean = true,
    val exportVerifyIntegrity: Boolean = true
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val APPS_FILTER = stringPreferencesKey("apps_filter")
        val APPS_SORT_OPTION = stringPreferencesKey("apps_sort_option")
        val APPS_SORT_ORDER = stringPreferencesKey("apps_sort_order")
        val VAULT_FILTER = stringPreferencesKey("vault_filter")
        val VAULT_SORT_OPTION = stringPreferencesKey("vault_sort_option")
        val VAULT_SORT_ORDER = stringPreferencesKey("vault_sort_order")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val AUTO_SAVE_TO_DOWNLOADS = booleanPreferencesKey("auto_save_to_downloads")
        val EXPORT_NAMING_TEMPLATE = stringPreferencesKey("export_naming_template")
        val EXPORT_INCLUDE_SPLITS = booleanPreferencesKey("export_include_splits")
        val EXPORT_VERIFY_INTEGRITY = booleanPreferencesKey("export_verify_integrity")
    }

    val preferencesFlow: Flow<FilterSortPrefs> = context.vaultDataStore.data.map { prefs ->
        FilterSortPrefs(
            appsFilter = enumOrDefault(prefs[Keys.APPS_FILTER], AppFilter.USER),
            appsSortOption = enumOrDefault(prefs[Keys.APPS_SORT_OPTION], AppSortOption.NAME),
            appsSortOrder = enumOrDefault(prefs[Keys.APPS_SORT_ORDER], SortOrder.ASC),
            vaultFilter = enumOrDefault(prefs[Keys.VAULT_FILTER], AppFilter.ALL),
            vaultSortOption = enumOrDefault(prefs[Keys.VAULT_SORT_OPTION], AppSortOption.INSTALL_DATE),
            vaultSortOrder = enumOrDefault(prefs[Keys.VAULT_SORT_ORDER], SortOrder.DESC),
            themeMode = enumOrDefault(prefs[Keys.THEME_MODE], ThemeMode.SYSTEM),
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
            autoSaveToDownloads = prefs[Keys.AUTO_SAVE_TO_DOWNLOADS] ?: false,
            exportNamingTemplate = enumOrDefault(
                prefs[Keys.EXPORT_NAMING_TEMPLATE],
                com.example.export.ExportNamingTemplate.APP_NAME_VERSION
            ),
            exportIncludeSplits = prefs[Keys.EXPORT_INCLUDE_SPLITS] ?: true,
            exportVerifyIntegrity = prefs[Keys.EXPORT_VERIFY_INTEGRITY] ?: true
        )
    }

    suspend fun setAppsFilter(filter: AppFilter) {
        context.vaultDataStore.edit { it[Keys.APPS_FILTER] = filter.name }
    }

    suspend fun setAppsSort(option: AppSortOption, order: SortOrder) {
        context.vaultDataStore.edit {
            it[Keys.APPS_SORT_OPTION] = option.name
            it[Keys.APPS_SORT_ORDER] = order.name
        }
    }

    suspend fun setVaultFilter(filter: AppFilter) {
        context.vaultDataStore.edit { it[Keys.VAULT_FILTER] = filter.name }
    }

    suspend fun setVaultSort(option: AppSortOption, order: SortOrder) {
        context.vaultDataStore.edit {
            it[Keys.VAULT_SORT_OPTION] = option.name
            it[Keys.VAULT_SORT_ORDER] = order.name
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.vaultDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.vaultDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setAutoSaveToDownloads(enabled: Boolean) {
        context.vaultDataStore.edit { it[Keys.AUTO_SAVE_TO_DOWNLOADS] = enabled }
    }

    suspend fun setExportNamingTemplate(template: com.example.export.ExportNamingTemplate) {
        context.vaultDataStore.edit { it[Keys.EXPORT_NAMING_TEMPLATE] = template.name }
    }

    suspend fun setExportIncludeSplits(enabled: Boolean) {
        context.vaultDataStore.edit { it[Keys.EXPORT_INCLUDE_SPLITS] = enabled }
    }

    suspend fun setExportVerifyIntegrity(enabled: Boolean) {
        context.vaultDataStore.edit { it[Keys.EXPORT_VERIFY_INTEGRITY] = enabled }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, fallback: T): T {
        if (raw == null) return fallback
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
    }
}

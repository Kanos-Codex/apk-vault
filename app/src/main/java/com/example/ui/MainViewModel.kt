package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ApkRepository
import com.example.data.AppFilter
import com.example.data.AppIconCache
import com.example.data.AppSortOption
import com.example.data.ExtractedApkEntity
import com.example.data.FilterSortPrefs
import com.example.data.InspectedApkInfo
import com.example.data.InstallUiState
import com.example.data.InstalledAppInfo
import com.example.data.PreferencesRepository
import com.example.data.SortOrder
import com.example.data.VaultDatabase
import com.example.installer.ApkInstallEventBus
import com.example.installer.ApkInstallerEngine
import com.example.installer.InstallSessionEvent
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class FilterCounts(
    val all: Int = 0,
    val user: Int = 0,
    val system: Int = 0
)

enum class AppTab { APPS, VAULT, INSTALLER }

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val database = VaultDatabase.getInstance(application)
    val repository = ApkRepository(application, database.extractedApkDao())
    val preferences = PreferencesRepository(application)
    val iconCache = AppIconCache(application)
    val installerEngine = ApkInstallerEngine(application)
    val exportPipeline = com.example.export.ApkExportPipeline(
        context = application,
        dao = database.extractedApkDao(),
        scope = viewModelScope
    )

    val pipelineState: StateFlow<com.example.export.ExportPipelineState> = exportPipeline.state

    private val _selectedTab = MutableStateFlow(AppTab.APPS)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _isLoadingApps = MutableStateFlow(true)
    val isLoadingApps: StateFlow<Boolean> = _isLoadingApps.asStateFlow()

    private val _appsSearchQuery = MutableStateFlow("")
    val appsSearchQuery: StateFlow<String> = _appsSearchQuery.asStateFlow()

    private val _vaultSearchQuery = MutableStateFlow("")
    val vaultSearchQuery: StateFlow<String> = _vaultSearchQuery.asStateFlow()

    private val _quickSharingPackages = MutableStateFlow<Set<String>>(emptySet())

    val extractingPackages: StateFlow<Set<String>> = combine(
        exportPipeline.state,
        _quickSharingPackages
    ) { pipeState, quickSharing ->
        val pipelinePkgs = pipeState.jobs
            .filter { !it.stage.isTerminal }
            .map { it.app.packageName }
            .toSet()
        pipelinePkgs + quickSharing
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private val _savingToLocalIds = MutableStateFlow<Set<String>>(emptySet())
    val savingToLocalIds: StateFlow<Set<String>> = _savingToLocalIds.asStateFlow()

    private val _selectedAppPackages = MutableStateFlow<Set<String>>(emptySet())
    val selectedAppPackages: StateFlow<Set<String>> = _selectedAppPackages.asStateFlow()

    private val _selectedVaultIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedVaultIds: StateFlow<Set<String>> = _selectedVaultIds.asStateFlow()

    private val _activePermissions = MutableStateFlow<List<String>>(emptyList())
    val activePermissions: StateFlow<List<String>> = _activePermissions.asStateFlow()

    private val _installUiState = MutableStateFlow<InstallUiState>(InstallUiState.Idle)
    val installUiState: StateFlow<InstallUiState> = _installUiState.asStateFlow()

    private val _canInstallPackages = MutableStateFlow(installerEngine.canRequestPackageInstalls())
    val canInstallPackages: StateFlow<Boolean> = _canInstallPackages.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private val _shareEvents = MutableSharedFlow<Intent>(extraBufferCapacity = 4)
    val shareEvents: SharedFlow<Intent> = _shareEvents.asSharedFlow()

    val prefs: StateFlow<FilterSortPrefs> = preferences.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, FilterSortPrefs())

    val extractedApks: StateFlow<List<ExtractedApkEntity>> = repository.observeExtractedApks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val extractedByPackage: StateFlow<Map<String, ExtractedApkEntity>> = extractedApks
        .combine(MutableStateFlow(Unit)) { list, _ ->
            list.groupBy { it.packageName }
                .mapValues { (_, entries) -> entries.maxBy { it.extractedAtMillis } }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val appsCounts: StateFlow<FilterCounts> = _installedApps
        .combine(MutableStateFlow(Unit)) { apps, _ ->
            val userCount = apps.count { !it.isSystemApp }
            val sysCount = apps.size - userCount
            FilterCounts(all = apps.size, user = userCount, system = sysCount)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FilterCounts())

    val vaultCounts: StateFlow<FilterCounts> = extractedApks
        .combine(MutableStateFlow(Unit)) { items, _ ->
            val userCount = items.count { !it.isSystemApp }
            val sysCount = items.size - userCount
            FilterCounts(all = items.size, user = userCount, system = sysCount)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FilterCounts())

    val totalVaultBytes: StateFlow<Long> = extractedApks
        .combine(MutableStateFlow(Unit)) { items, _ ->
            items.sumOf { it.sizeBytes }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    val filteredApps: StateFlow<List<InstalledAppInfo>> = combine(
        _installedApps,
        _appsSearchQuery,
        prefs
    ) { apps, query, p ->
        val trimmed = query.trim().lowercase()
        val filtered = apps.filter { app ->
            val matchesFilter = when (p.appsFilter) {
                AppFilter.ALL -> true
                AppFilter.USER -> !app.isSystemApp
                AppFilter.SYSTEM -> app.isSystemApp
            }
            val matchesQuery = trimmed.isEmpty() ||
                app.label.lowercase().contains(trimmed) ||
                app.packageName.lowercase().contains(trimmed)
            matchesFilter && matchesQuery
        }
        sortInstalledApps(filtered, p.appsSortOption, p.appsSortOrder)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val filteredVault: StateFlow<List<ExtractedApkEntity>> = combine(
        extractedApks,
        _vaultSearchQuery,
        prefs
    ) { items, query, p ->
        val trimmed = query.trim().lowercase()
        val filtered = items.filter { item ->
            val matchesFilter = when (p.vaultFilter) {
                AppFilter.ALL -> true
                AppFilter.USER -> !item.isSystemApp
                AppFilter.SYSTEM -> item.isSystemApp
            }
            val matchesQuery = trimmed.isEmpty() ||
                item.appName.lowercase().contains(trimmed) ||
                item.packageName.lowercase().contains(trimmed) ||
                item.fileName.lowercase().contains(trimmed)
            matchesFilter && matchesQuery
        }
        sortExtractedApks(filtered, p.vaultSortOption, p.vaultSortOrder)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var lastInspectedForEvents: InspectedApkInfo? = null

    init {
        refreshApps()
        viewModelScope.launch {
            repository.syncDatabaseWithDisk()
        }
        viewModelScope.launch {
            ApkInstallEventBus.events.collect { event ->
                when (event) {
                    is InstallSessionEvent.Success -> {
                        val name = lastInspectedForEvents?.appName ?: event.packageName
                        _installUiState.value = InstallUiState.Success(
                            appName = name,
                            packageName = event.packageName
                        )
                        _snackbarEvents.tryEmit("Installed $name")
                        refreshApps()
                    }

                    InstallSessionEvent.Cancelled -> {
                        _installUiState.value = InstallUiState.Cancelled(lastInspectedForEvents)
                        _snackbarEvents.tryEmit("Installation cancelled")
                    }

                    is InstallSessionEvent.Failed -> {
                        _installUiState.value = InstallUiState.Error(
                            message = event.message,
                            info = lastInspectedForEvents
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            exportPipeline.events.collect { event ->
                when (event) {
                    is com.example.export.ExportPipelineEvent.JobCompleted -> {
                        val dest = if (event.job.localExportLabel != null) {
                            " & saved to Downloads"
                        } else {
                            ""
                        }
                        if (exportPipeline.state.value.activeOrQueuedCount == 0) {
                            _snackbarEvents.tryEmit("Exported ${event.entity.appName}$dest")
                        }
                    }

                    is com.example.export.ExportPipelineEvent.JobFailed -> {
                        _snackbarEvents.tryEmit("Export failed: ${event.job.app.label}")
                    }

                    is com.example.export.ExportPipelineEvent.BatchFinished -> {
                        val summary = buildString {
                            append("Exported ${event.completed}")
                            if (event.exportedLocal > 0) append(" (${event.exportedLocal} local)")
                            if (event.failed > 0) append(", ${event.failed} failed")
                        }
                        _snackbarEvents.tryEmit(summary)
                    }

                    is com.example.export.ExportPipelineEvent.ShareReady -> {
                        val intent = repository.buildShareIntent(listOf(event.file), "${event.title} APK")
                        intent?.let { _shareEvents.tryEmit(it) }
                    }
                }
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
    }

    fun refreshPermissionState() {
        _canInstallPackages.value = installerEngine.canRequestPackageInstalls()
    }

    fun refreshApps() {
        viewModelScope.launch {
            _isLoadingApps.value = true
            val loaded = runCatching { repository.loadInstalledApps() }.getOrDefault(emptyList())
            _installedApps.value = loaded
            _isLoadingApps.value = false
        }
    }

    fun updateAppsSearch(query: String) {
        _appsSearchQuery.value = query
    }

    fun updateVaultSearch(query: String) {
        _vaultSearchQuery.value = query
    }

    fun setAppsFilter(filter: AppFilter) {
        viewModelScope.launch { preferences.setAppsFilter(filter) }
    }

    fun setAppsSort(option: AppSortOption, order: SortOrder) {
        viewModelScope.launch { preferences.setAppsSort(option, order) }
    }

    fun toggleAppsSortDirection() {
        val current = prefs.value
        setAppsSort(current.appsSortOption, current.appsSortOrder.toggled())
    }

    fun setVaultFilter(filter: AppFilter) {
        viewModelScope.launch { preferences.setVaultFilter(filter) }
    }

    fun setVaultSort(option: AppSortOption, order: SortOrder) {
        viewModelScope.launch { preferences.setVaultSort(option, order) }
    }

    fun toggleVaultSortDirection() {
        val current = prefs.value
        setVaultSort(current.vaultSortOption, current.vaultSortOrder.toggled())
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferences.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { preferences.setDynamicColor(enabled) }
    }

    fun setAutoSaveToDownloads(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoSaveToDownloads(enabled) }
    }

    fun setExportNamingTemplate(template: com.example.export.ExportNamingTemplate) {
        viewModelScope.launch { preferences.setExportNamingTemplate(template) }
    }

    fun setExportIncludeSplits(enabled: Boolean) {
        viewModelScope.launch { preferences.setExportIncludeSplits(enabled) }
    }

    fun setExportVerifyIntegrity(enabled: Boolean) {
        viewModelScope.launch { preferences.setExportVerifyIntegrity(enabled) }
    }

    fun currentExportOptions(forceDownloads: Boolean = false): com.example.export.ExportOptions {
        val p = prefs.value
        return com.example.export.ExportOptions(
            namingTemplate = p.exportNamingTemplate,
            includeSplitBundles = p.exportIncludeSplits,
            verifyIntegrity = p.exportVerifyIntegrity,
            exportToDownloads = forceDownloads || p.autoSaveToDownloads
        )
    }

    fun cancelExportJob(jobId: String) = exportPipeline.cancelJob(jobId)

    fun cancelAllExports() = exportPipeline.cancelAll()

    fun retryExportJob(jobId: String) = exportPipeline.retryJob(jobId)

    fun clearFinishedExports() = exportPipeline.clearFinished()

    fun loadPermissionsForApp(packageName: String) {
        _activePermissions.value = emptyList()
        viewModelScope.launch {
            _activePermissions.value = repository.getPackagePermissions(packageName)
        }
    }

    // --- Selection helpers ---

    fun toggleAppSelection(packageName: String) {
        _selectedAppPackages.update { set ->
            if (packageName in set) set - packageName else set + packageName
        }
    }

    fun selectAllVisibleApps() {
        _selectedAppPackages.value = filteredApps.value.map { it.packageName }.toSet()
    }

    fun clearAppSelection() {
        _selectedAppPackages.value = emptySet()
    }

    fun toggleVaultSelection(id: String) {
        _selectedVaultIds.update { set ->
            if (id in set) set - id else set + id
        }
    }

    fun selectAllVisibleVault() {
        _selectedVaultIds.value = filteredVault.value.map { it.id }.toSet()
    }

    fun clearVaultSelection() {
        _selectedVaultIds.value = emptySet()
    }

    // --- Extraction & Sharing ---

    fun extractApp(app: InstalledAppInfo, shareAfter: Boolean = false) {
        exportPipeline.enqueue(
            app = app,
            options = currentExportOptions(),
            shareAfterExport = shareAfter
        )
    }

    fun extractAndSaveToDownloads(app: InstalledAppInfo) {
        exportPipeline.enqueue(
            app = app,
            options = currentExportOptions(forceDownloads = true),
            shareAfterExport = false
        )
    }

    fun quickShareApp(app: InstalledAppInfo) {
        if (app.packageName in _quickSharingPackages.value) return
        viewModelScope.launch {
            _quickSharingPackages.update { it + app.packageName }
            val existing = extractedByPackage.value[app.packageName]
            val result = repository.prepareShareFile(app, existing)
            _quickSharingPackages.update { it - app.packageName }
            result.onSuccess { file ->
                val intent = repository.buildShareIntent(listOf(file), "${app.label} APK")
                intent?.let { _shareEvents.tryEmit(it) }
                    ?: _snackbarEvents.tryEmit("Unable to create share link.")
            }.onFailure {
                _snackbarEvents.tryEmit("Failed to prepare ${app.label} for sharing.")
            }
        }
    }

    fun extractSelectedApps() {
        val selectedPkgs = _selectedAppPackages.value
        val targets = _installedApps.value.filter { it.packageName in selectedPkgs }
        if (targets.isEmpty()) return
        clearAppSelection()
        exportPipeline.enqueueMany(targets, currentExportOptions())
        _snackbarEvents.tryEmit("Queued ${targets.size} app(s) in export pipeline")
    }

    fun shareSelectedApps() {
        val selectedPkgs = _selectedAppPackages.value
        val targets = _installedApps.value.filter { it.packageName in selectedPkgs }
        if (targets.isEmpty()) return
        clearAppSelection()
        viewModelScope.launch {
            val files = mutableListOf<File>()
            targets.forEach { app ->
                _quickSharingPackages.update { it + app.packageName }
                val existing = extractedByPackage.value[app.packageName]
                repository.prepareShareFile(app, existing).onSuccess { files.add(it) }
                _quickSharingPackages.update { it - app.packageName }
            }
            if (files.isNotEmpty()) {
                val intent = repository.buildShareIntent(files, "${files.size} APK package(s)")
                intent?.let { _shareEvents.tryEmit(it) }
            } else {
                _snackbarEvents.tryEmit("No packages available to share.")
            }
        }
    }

    fun shareVaultItems(items: List<ExtractedApkEntity>) {
        if (items.isEmpty()) return
        val files = items.map { File(it.filePath) }.filter { it.exists() }
        if (files.isEmpty()) {
            _snackbarEvents.tryEmit("Extracted file no longer exists on disk.")
            viewModelScope.launch { repository.syncDatabaseWithDisk() }
            return
        }
        val title = if (items.size == 1) items.first().appName else "${items.size} APK packages"
        val intent = repository.buildShareIntent(files, title)
        intent?.let { _shareEvents.tryEmit(it) }
    }

    fun saveCopyToUserLocation(item: ExtractedApkEntity, targetUri: Uri) {
        viewModelScope.launch {
            val source = File(item.filePath)
            if (!source.exists()) {
                _snackbarEvents.tryEmit("Source file missing.")
                return@launch
            }
            _savingToLocalIds.update { it + item.id }
            repository.saveCopyToUri(source, targetUri)
                .onSuccess {
                    repository.markSavedLocally(item.id, "Saved locally/${item.fileName}")
                    _snackbarEvents.tryEmit("Saved ${item.fileName} to device storage")
                }
                .onFailure { _snackbarEvents.tryEmit("Could not save copy: ${it.message}") }
            _savingToLocalIds.update { it - item.id }
        }
    }

    fun saveToDownloads(item: ExtractedApkEntity) {
        if (item.id in _savingToLocalIds.value) return
        viewModelScope.launch {
            _savingToLocalIds.update { it + item.id }
            repository.saveToDeviceDownloads(item)
                .onSuccess { label ->
                    _snackbarEvents.tryEmit("Saved to $label")
                }
                .onFailure { err ->
                    _snackbarEvents.tryEmit("Failed to save to Downloads: ${err.message ?: "Error"}")
                }
            _savingToLocalIds.update { it - item.id }
        }
    }

    fun saveSelectedToDownloads(items: List<ExtractedApkEntity>) {
        if (items.isEmpty()) return
        clearVaultSelection()
        viewModelScope.launch {
            var savedCount = 0
            items.forEach { item ->
                _savingToLocalIds.update { it + item.id }
                if (repository.saveToDeviceDownloads(item).isSuccess) {
                    savedCount++
                }
                _savingToLocalIds.update { it - item.id }
            }
            _snackbarEvents.tryEmit("Saved $savedCount of ${items.size} APK(s) to Downloads/APK Vault")
        }
    }

    fun saveManyToFolder(items: List<ExtractedApkEntity>, treeUri: Uri) {
        if (items.isEmpty()) return
        clearVaultSelection()
        viewModelScope.launch {
            items.forEach { item -> _savingToLocalIds.update { it + item.id } }
            repository.saveManyToFolder(items, treeUri)
                .onSuccess { count ->
                    _snackbarEvents.tryEmit("Saved $count of ${items.size} APK(s) to selected folder")
                }
                .onFailure { err ->
                    _snackbarEvents.tryEmit("Could not save to folder: ${err.message ?: "Error"}")
                }
            items.forEach { item -> _savingToLocalIds.update { it - item.id } }
        }
    }

    fun deleteVaultItems(items: List<ExtractedApkEntity>) {
        if (items.isEmpty()) return
        clearVaultSelection()
        viewModelScope.launch {
            repository.deleteExtracted(items)
            _snackbarEvents.tryEmit("Deleted ${items.size} extracted file(s)")
        }
    }

    // --- Installer ---

    fun inspectApkUri(uri: Uri) {
        _selectedTab.value = AppTab.INSTALLER
        _installUiState.value = InstallUiState.Inspecting
        viewModelScope.launch {
            installerEngine.inspectFromUri(uri)
                .onSuccess { info ->
                    lastInspectedForEvents = info
                    _installUiState.value = InstallUiState.Ready(info)
                }
                .onFailure { err ->
                    lastInspectedForEvents = null
                    _installUiState.value = InstallUiState.Error(
                        message = err.message ?: "Unable to read this APK file."
                    )
                }
        }
    }

    fun inspectExtractedApk(item: ExtractedApkEntity) {
        _selectedTab.value = AppTab.INSTALLER
        _installUiState.value = InstallUiState.Inspecting
        viewModelScope.launch {
            val file = File(item.filePath)
            installerEngine.inspectLocalFile(file, item.fileName)
                .onSuccess { info ->
                    lastInspectedForEvents = info
                    _installUiState.value = InstallUiState.Ready(info)
                }
                .onFailure { err ->
                    lastInspectedForEvents = null
                    _installUiState.value = InstallUiState.Error(
                        message = err.message ?: "Unable to inspect extracted file."
                    )
                }
        }
    }

    fun startInstall(info: InspectedApkInfo) {
        refreshPermissionState()
        if (!_canInstallPackages.value) {
            _snackbarEvents.tryEmit("Allow unknown app installs in Settings first.")
            return
        }
        lastInspectedForEvents = info
        _installUiState.value = InstallUiState.Installing(info, "Preparing Android install session…")
        viewModelScope.launch(Dispatchers.IO) {
            installerEngine.startInstallSession(info)
                .onFailure { err ->
                    _installUiState.value = InstallUiState.Error(
                        message = err.message ?: "Could not start installation.",
                        info = info
                    )
                }
        }
    }

    fun resetInstaller() {
        lastInspectedForEvents = null
        _installUiState.value = InstallUiState.Idle
    }

    companion object {
        fun sortInstalledApps(
            apps: List<InstalledAppInfo>,
            option: AppSortOption,
            order: SortOrder
        ): List<InstalledAppInfo> {
            val comparator = when (option) {
                AppSortOption.NAME -> compareBy<InstalledAppInfo> { it.label.lowercase() }
                    .thenBy { it.packageName.lowercase() }
                AppSortOption.SIZE -> compareBy<InstalledAppInfo> { it.totalSizeBytes }
                    .thenBy { it.label.lowercase() }
                AppSortOption.INSTALL_DATE -> compareBy<InstalledAppInfo> { it.firstInstallTime }
                    .thenBy { it.label.lowercase() }
            }
            return if (order == SortOrder.ASC) {
                apps.sortedWith(comparator)
            } else {
                apps.sortedWith(comparator.reversed())
            }
        }

        fun sortExtractedApks(
            items: List<ExtractedApkEntity>,
            option: AppSortOption,
            order: SortOrder
        ): List<ExtractedApkEntity> {
            val comparator = when (option) {
                AppSortOption.NAME -> compareBy<ExtractedApkEntity> { it.appName.lowercase() }
                    .thenBy { it.packageName.lowercase() }
                AppSortOption.SIZE -> compareBy<ExtractedApkEntity> { it.sizeBytes }
                    .thenBy { it.appName.lowercase() }
                AppSortOption.INSTALL_DATE -> compareBy<ExtractedApkEntity> { it.installedAtMillis }
                    .thenBy { it.extractedAtMillis }
            }
            return if (order == SortOrder.ASC) {
                items.sortedWith(comparator)
            } else {
                items.sortedWith(comparator.reversed())
            }
        }
    }
}

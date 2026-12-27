package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ExtractedApkEntity
import com.example.data.InstalledAppInfo
import com.example.ui.AppTab
import com.example.ui.MainViewModel
import com.example.ui.components.AppearanceSettingsDialog
import com.example.ui.components.ExtractedApkDetailSheet
import com.example.ui.components.InstalledAppDetailSheet
import com.example.ui.screens.ApkInstallerScreen
import com.example.ui.screens.ExtractedVaultScreen
import com.example.ui.screens.InstalledAppsScreen
import com.example.ui.theme.ApkVaultTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val prefs by viewModel.prefs.collectAsStateWithLifecycle()

            ApkVaultTheme(
                themeMode = prefs.themeMode,
                dynamicColor = prefs.dynamicColor
            ) {
                ApkVaultRoot(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissionState()
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val uri: Uri? = intent.data
            if (uri != null) {
                viewModel.inspectApkUri(uri)
            }
        }
    }
}

@Composable
private fun ApkVaultRoot(viewModel: MainViewModel) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()

    val filteredApps by viewModel.filteredApps.collectAsStateWithLifecycle()
    val appsCounts by viewModel.appsCounts.collectAsStateWithLifecycle()
    val isLoadingApps by viewModel.isLoadingApps.collectAsStateWithLifecycle()
    val appsSearch by viewModel.appsSearchQuery.collectAsStateWithLifecycle()
    val extractedByPackage by viewModel.extractedByPackage.collectAsStateWithLifecycle()
    val extractingPackages by viewModel.extractingPackages.collectAsStateWithLifecycle()
    val selectedAppPackages by viewModel.selectedAppPackages.collectAsStateWithLifecycle()

    val filteredVault by viewModel.filteredVault.collectAsStateWithLifecycle()
    val vaultCounts by viewModel.vaultCounts.collectAsStateWithLifecycle()
    val totalVaultBytes by viewModel.totalVaultBytes.collectAsStateWithLifecycle()
    val vaultSearch by viewModel.vaultSearchQuery.collectAsStateWithLifecycle()
    val selectedVaultIds by viewModel.selectedVaultIds.collectAsStateWithLifecycle()

    val installState by viewModel.installUiState.collectAsStateWithLifecycle()
    val canInstallPackages by viewModel.canInstallPackages.collectAsStateWithLifecycle()
    val activePermissions by viewModel.activePermissions.collectAsStateWithLifecycle()

    val savingToLocalIds by viewModel.savingToLocalIds.collectAsStateWithLifecycle()
    val pipelineState by viewModel.pipelineState.collectAsStateWithLifecycle()
    val supportsDirectDownloads = remember { com.example.data.LocalApkExporter.supportsDirectDownloadsExport() }

    var activeAppDetail by remember { mutableStateOf<InstalledAppInfo?>(null) }
    var activeVaultDetail by remember { mutableStateOf<ExtractedApkEntity?>(null) }
    var pendingDeleteSingle by remember { mutableStateOf<ExtractedApkEntity?>(null) }
    var pendingSaveCopy by remember { mutableStateOf<ExtractedApkEntity?>(null) }
    var pendingSaveBatchFolder by remember { mutableStateOf<List<ExtractedApkEntity>>(emptyList()) }
    var showAppearanceDialog by remember { mutableStateOf(false) }
    var showPipelineSheet by remember { mutableStateOf(false) }

    val pickApkLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.inspectApkUri(uri)
        }
    }

    val saveCopyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val item = pendingSaveCopy
        pendingSaveCopy = null
        if (uri != null && item != null) {
            viewModel.saveCopyToUserLocation(item, uri)
        }
    }

    val saveFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        val items = pendingSaveBatchFolder
        pendingSaveBatchFolder = emptyList()
        if (treeUri != null && items.isNotEmpty()) {
            viewModel.saveManyToFolder(items, treeUri)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.shareEvents.collect { shareIntent ->
            runCatching {
                context.startActivity(Intent.createChooser(shareIntent, "Share APK"))
            }
        }
    }

    // Back navigation handling for selection modes and secondary tabs
    BackHandler(enabled = selectedAppPackages.isNotEmpty() || selectedVaultIds.isNotEmpty() || selectedTab != AppTab.APPS) {
        when {
            selectedTab == AppTab.APPS && selectedAppPackages.isNotEmpty() -> viewModel.clearAppSelection()
            selectedTab == AppTab.VAULT && selectedVaultIds.isNotEmpty() -> viewModel.clearVaultSelection()
            selectedTab != AppTab.APPS -> viewModel.selectTab(AppTab.APPS)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.statusBars,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavigationRail) {
                    androidx.compose.foundation.layout.Column {
                        com.example.ui.components.ExportPipelineFloatingBanner(
                            state = pipelineState,
                            onOpenSheet = { showPipelineSheet = true },
                            onCancelAll = viewModel::cancelAllExports,
                            onDismissFinished = viewModel::clearFinishedExports
                        )
                        VaultBottomBar(
                            selectedTab = selectedTab,
                            vaultCount = vaultCounts.all,
                            onTabSelected = viewModel::selectTab
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    VaultNavigationRail(
                        selectedTab = selectedTab,
                        vaultCount = vaultCounts.all,
                        onTabSelected = viewModel::selectTab
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Crossfade(
                        targetState = selectedTab,
                        animationSpec = tween(durationMillis = 180),
                        label = "tab_crossfade",
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 760.dp)
                    ) { tab ->
                        when (tab) {
                            AppTab.APPS -> InstalledAppsScreen(
                                apps = filteredApps,
                                counts = appsCounts,
                                isLoading = isLoadingApps,
                                searchQuery = appsSearch,
                                selectedFilter = prefs.appsFilter,
                                sortOption = prefs.appsSortOption,
                                sortOrder = prefs.appsSortOrder,
                                extractedByPackage = extractedByPackage,
                                extractingPackages = extractingPackages,
                                selectedPackages = selectedAppPackages,
                                activeExportCount = pipelineState.activeOrQueuedCount,
                                iconCache = viewModel.iconCache,
                                onSearchChange = viewModel::updateAppsSearch,
                                onFilterChange = viewModel::setAppsFilter,
                                onSortChange = viewModel::setAppsSort,
                                onToggleSortDirection = viewModel::toggleAppsSortDirection,
                                onRefresh = viewModel::refreshApps,
                                onOpenPipeline = { showPipelineSheet = true },
                                onOpenAppearance = { showAppearanceDialog = true },
                                onAppClick = { app ->
                                    activeAppDetail = app
                                    viewModel.loadPermissionsForApp(app.packageName)
                                },
                                onExtractApp = { app -> viewModel.extractApp(app) },
                                onQuickShareApp = { app -> viewModel.quickShareApp(app) },
                                onToggleSelect = viewModel::toggleAppSelection,
                                onSelectAll = viewModel::selectAllVisibleApps,
                                onClearSelection = viewModel::clearAppSelection,
                                onExtractSelected = viewModel::extractSelectedApps,
                                onShareSelected = viewModel::shareSelectedApps
                            )

                            AppTab.VAULT -> ExtractedVaultScreen(
                                items = filteredVault,
                                totalCounts = vaultCounts,
                                totalStorageBytes = totalVaultBytes,
                                searchQuery = vaultSearch,
                                selectedFilter = prefs.vaultFilter,
                                sortOption = prefs.vaultSortOption,
                                sortOrder = prefs.vaultSortOrder,
                                selectedIds = selectedVaultIds,
                                savingToLocalIds = savingToLocalIds,
                                activeExportCount = pipelineState.activeOrQueuedCount,
                                iconCache = viewModel.iconCache,
                                onSearchChange = viewModel::updateVaultSearch,
                                onFilterChange = viewModel::setVaultFilter,
                                onSortChange = viewModel::setVaultSort,
                                onToggleSortDirection = viewModel::toggleVaultSortDirection,
                                onOpenPipeline = { showPipelineSheet = true },
                                onOpenAppearance = { showAppearanceDialog = true },
                                onBrowseAppsTab = { viewModel.selectTab(AppTab.APPS) },
                                onItemClick = { activeVaultDetail = it },
                                onInstallItem = { viewModel.inspectExtractedApk(it) },
                                onShareItem = { viewModel.shareVaultItems(listOf(it)) },
                                onSaveToDevice = { item ->
                                    if (supportsDirectDownloads) {
                                        viewModel.saveToDownloads(item)
                                    } else {
                                        pendingSaveCopy = item
                                        saveCopyLauncher.launch(item.fileName)
                                    }
                                },
                                onSaveAs = { item ->
                                    pendingSaveCopy = item
                                    saveCopyLauncher.launch(item.fileName)
                                },
                                onToggleSelect = viewModel::toggleVaultSelection,
                                onSelectAll = viewModel::selectAllVisibleVault,
                                onClearSelection = viewModel::clearVaultSelection,
                                onSaveSelected = {
                                    val selected = filteredVault.filter { it.id in selectedVaultIds }
                                    if (selected.isNotEmpty()) {
                                        if (supportsDirectDownloads) {
                                            viewModel.saveSelectedToDownloads(selected)
                                        } else {
                                            pendingSaveBatchFolder = selected
                                            saveFolderLauncher.launch(null)
                                        }
                                    }
                                },
                                onShareSelected = {
                                    val selected = filteredVault.filter { it.id in selectedVaultIds }
                                    viewModel.clearVaultSelection()
                                    viewModel.shareVaultItems(selected)
                                },
                                onDeleteItems = viewModel::deleteVaultItems
                            )

                            AppTab.INSTALLER -> ApkInstallerScreen(
                                state = installState,
                                canInstallPackages = canInstallPackages,
                                onPickApk = {
                                    pickApkLauncher.launch(
                                        arrayOf(
                                            "application/vnd.android.package-archive",
                                            "application/octet-stream",
                                            "application/zip",
                                            "*/*"
                                        )
                                    )
                                },
                                onGrantInstallPermission = {
                                    runCatching {
                                        context.startActivity(viewModel.installerEngine.buildManageUnknownSourcesIntent())
                                    }
                                },
                                onConfirmInstall = viewModel::startInstall,
                                onOpenInstalledApp = { pkg ->
                                    viewModel.repository.getLaunchIntent(pkg)?.let { intent ->
                                        runCatching { context.startActivity(intent) }
                                    }
                                },
                                onReset = viewModel::resetInstaller,
                                onOpenAppearance = { showAppearanceDialog = true }
                            )
                        }
                    }

                    if (useNavigationRail) {
                        com.example.ui.components.ExportPipelineFloatingBanner(
                            state = pipelineState,
                            onOpenSheet = { showPipelineSheet = true },
                            onCancelAll = viewModel::cancelAllExports,
                            onDismissFinished = viewModel::clearFinishedExports,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .widthIn(max = 600.dp)
                                .windowInsetsPadding(WindowInsets.navigationBars)
                        )
                    }
                }
            }
        }
    }

    // Detail Bottom Sheets
    activeAppDetail?.let { app ->
        InstalledAppDetailSheet(
            app = app,
            extractedEntity = extractedByPackage[app.packageName],
            permissions = activePermissions,
            iconCache = viewModel.iconCache,
            isExtracting = app.packageName in extractingPackages,
            supportsDirectDownloads = supportsDirectDownloads,
            onExtract = { viewModel.extractApp(app) },
            onSaveToDownloads = { viewModel.extractAndSaveToDownloads(app) },
            onShare = { viewModel.quickShareApp(app) },
            onOpenApp = viewModel.repository.getLaunchIntent(app.packageName)?.let { intent ->
                { runCatching { context.startActivity(intent) } }
            },
            onOpenSettings = {
                runCatching { context.startActivity(viewModel.repository.getAppSettingsIntent(app.packageName)) }
            },
            onDismiss = { activeAppDetail = null }
        )
    }

    activeVaultDetail?.let { item ->
        ExtractedApkDetailSheet(
            item = item,
            iconCache = viewModel.iconCache,
            supportsDirectDownloads = supportsDirectDownloads,
            onInstall = { viewModel.inspectExtractedApk(item) },
            onShare = { viewModel.shareVaultItems(listOf(item)) },
            onSaveToDownloads = { viewModel.saveToDownloads(item) },
            onSaveCopy = {
                pendingSaveCopy = item
                saveCopyLauncher.launch(item.fileName)
            },
            onDelete = { pendingDeleteSingle = item },
            onDismiss = { activeVaultDetail = null }
        )
    }

    pendingDeleteSingle?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDeleteSingle = null },
            title = { Text(stringResource(R.string.dialog_delete_title)) },
            text = { Text(stringResource(R.string.dialog_delete_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteSingle = null
                        viewModel.deleteVaultItems(listOf(item))
                    }
                ) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteSingle = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showAppearanceDialog) {
        AppearanceSettingsDialog(
            themeMode = prefs.themeMode,
            dynamicColor = prefs.dynamicColor,
            autoSaveToDownloads = prefs.autoSaveToDownloads,
            supportsDirectDownloads = supportsDirectDownloads,
            totalVaultBytes = totalVaultBytes,
            extractedCount = vaultCounts.all,
            onThemeModeChange = viewModel::setThemeMode,
            onDynamicColorChange = viewModel::setDynamicColor,
            onAutoSaveChange = viewModel::setAutoSaveToDownloads,
            onDismiss = { showAppearanceDialog = false }
        )
    }

    if (showPipelineSheet) {
        com.example.ui.components.ExportPipelineSheet(
            state = pipelineState,
            options = viewModel.currentExportOptions(),
            supportsDirectDownloads = supportsDirectDownloads,
            onNamingTemplateChange = viewModel::setExportNamingTemplate,
            onIncludeSplitsChange = viewModel::setExportIncludeSplits,
            onVerifyIntegrityChange = viewModel::setExportVerifyIntegrity,
            onExportToDownloadsChange = viewModel::setAutoSaveToDownloads,
            onCancelJob = viewModel::cancelExportJob,
            onRetryJob = viewModel::retryExportJob,
            onCancelAll = viewModel::cancelAllExports,
            onClearFinished = viewModel::clearFinishedExports,
            onShareEntity = { entity -> viewModel.shareVaultItems(listOf(entity)) },
            onDismiss = { showPipelineSheet = false }
        )
    }
}

@Composable
private fun VaultBottomBar(
    selectedTab: AppTab,
    vaultCount: Int,
    onTabSelected: (AppTab) -> Unit
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        windowInsets = WindowInsets.navigationBars
    ) {
        NavigationBarItem(
            selected = selectedTab == AppTab.APPS,
            onClick = { onTabSelected(AppTab.APPS) },
            icon = {
                Icon(
                    imageVector = if (selectedTab == AppTab.APPS) Icons.Rounded.Apps else Icons.Outlined.Apps,
                    contentDescription = null
                )
            },
            label = { Text(stringResource(R.string.nav_apps)) },
            modifier = Modifier.testTag("nav_tab_apps")
        )
        NavigationBarItem(
            selected = selectedTab == AppTab.VAULT,
            onClick = { onTabSelected(AppTab.VAULT) },
            icon = {
                BadgedBox(
                    badge = {
                        if (vaultCount > 0) {
                            Badge { Text(vaultCount.toString()) }
                        }
                    }
                ) {
                    Icon(
                        imageVector = if (selectedTab == AppTab.VAULT) Icons.Rounded.FolderZip else Icons.Outlined.FolderZip,
                        contentDescription = null
                    )
                }
            },
            label = { Text(stringResource(R.string.nav_vault)) },
            modifier = Modifier.testTag("nav_tab_vault")
        )
        NavigationBarItem(
            selected = selectedTab == AppTab.INSTALLER,
            onClick = { onTabSelected(AppTab.INSTALLER) },
            icon = {
                Icon(
                    imageVector = if (selectedTab == AppTab.INSTALLER) Icons.Rounded.InstallMobile else Icons.Outlined.InstallMobile,
                    contentDescription = null
                )
            },
            label = { Text(stringResource(R.string.nav_installer)) },
            modifier = Modifier.testTag("nav_tab_installer")
        )
    }
}

@Composable
private fun VaultNavigationRail(
    selectedTab: AppTab,
    vaultCount: Int,
    onTabSelected: (AppTab) -> Unit
) {
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        NavigationRailItem(
            selected = selectedTab == AppTab.APPS,
            onClick = { onTabSelected(AppTab.APPS) },
            icon = {
                Icon(
                    imageVector = if (selectedTab == AppTab.APPS) Icons.Rounded.Apps else Icons.Outlined.Apps,
                    contentDescription = null
                )
            },
            label = { Text(stringResource(R.string.nav_apps)) },
            modifier = Modifier.testTag("rail_tab_apps")
        )
        NavigationRailItem(
            selected = selectedTab == AppTab.VAULT,
            onClick = { onTabSelected(AppTab.VAULT) },
            icon = {
                BadgedBox(
                    badge = {
                        if (vaultCount > 0) {
                            Badge { Text(vaultCount.toString()) }
                        }
                    }
                ) {
                    Icon(
                        imageVector = if (selectedTab == AppTab.VAULT) Icons.Rounded.FolderZip else Icons.Outlined.FolderZip,
                        contentDescription = null
                    )
                }
            },
            label = { Text(stringResource(R.string.nav_vault)) },
            modifier = Modifier.testTag("rail_tab_vault")
        )
        NavigationRailItem(
            selected = selectedTab == AppTab.INSTALLER,
            onClick = { onTabSelected(AppTab.INSTALLER) },
            icon = {
                Icon(
                    imageVector = if (selectedTab == AppTab.INSTALLER) Icons.Rounded.InstallMobile else Icons.Outlined.InstallMobile,
                    contentDescription = null
                )
            },
            label = { Text(stringResource(R.string.nav_installer)) },
            modifier = Modifier.testTag("rail_tab_installer")
        )
    }
}

package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FilterListOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppFilter
import com.example.data.AppIconCache
import com.example.data.AppSortOption
import com.example.data.ExtractedApkEntity
import com.example.data.SortOrder
import com.example.ui.FilterCounts
import com.example.ui.components.AppIconImage
import com.example.ui.components.AppTypeBadge
import com.example.ui.components.FilterAndSortBar
import com.example.ui.components.LocalSavedBadge
import com.example.ui.components.SortOptionsBottomSheet
import com.example.ui.components.SplitBundleBadge
import com.example.ui.components.VaultSearchBar
import com.example.ui.util.FormatUtils

@Composable
fun ExtractedVaultScreen(
    items: List<ExtractedApkEntity>,
    totalCounts: FilterCounts,
    totalStorageBytes: Long,
    searchQuery: String,
    selectedFilter: AppFilter,
    sortOption: AppSortOption,
    sortOrder: SortOrder,
    selectedIds: Set<String>,
    savingToLocalIds: Set<String>,
    activeExportCount: Int,
    iconCache: AppIconCache,
    onSearchChange: (String) -> Unit,
    onFilterChange: (AppFilter) -> Unit,
    onSortChange: (AppSortOption, SortOrder) -> Unit,
    onToggleSortDirection: () -> Unit,
    onOpenPipeline: () -> Unit,
    onOpenAppearance: () -> Unit,
    onBrowseAppsTab: () -> Unit,
    onItemClick: (ExtractedApkEntity) -> Unit,
    onInstallItem: (ExtractedApkEntity) -> Unit,
    onShareItem: (ExtractedApkEntity) -> Unit,
    onSaveToDevice: (ExtractedApkEntity) -> Unit,
    onSaveAs: (ExtractedApkEntity) -> Unit,
    onToggleSelect: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onSaveSelected: () -> Unit,
    onShareSelected: () -> Unit,
    onDeleteItems: (List<ExtractedApkEntity>) -> Unit,
    modifier: Modifier = Modifier
) {
    var showSortSheet by remember { mutableStateOf(false) }
    var pendingDeleteMulti by remember { mutableStateOf(false) }
    var pendingDeleteSingle by remember { mutableStateOf<ExtractedApkEntity?>(null) }
    val selectionMode = selectedIds.isNotEmpty()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(10.dp))

        if (selectionMode) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClearSelection) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_clear_selection),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Text(
                        text = "${selectedIds.size} selected",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onSelectAll) {
                        Icon(
                            imageVector = Icons.Rounded.SelectAll,
                            contentDescription = stringResource(R.string.action_select_all),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    IconButton(
                        onClick = onSaveSelected,
                        modifier = Modifier.testTag("vault_batch_save")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = stringResource(R.string.action_save_selected),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    IconButton(
                        onClick = onShareSelected,
                        modifier = Modifier.testTag("vault_batch_share")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.action_share_selected),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    IconButton(
                        onClick = { pendingDeleteMulti = true },
                        modifier = Modifier.testTag("vault_batch_delete")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.action_delete_selected),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.vault_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.vault_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (totalCounts.all > 0) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                        ) {
                            Text(
                                text = FormatUtils.formatBytes(totalStorageBytes),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onOpenPipeline,
                        modifier = Modifier.testTag("vault_pipeline_button")
                    ) {
                        BadgedBox(
                            badge = {
                                if (activeExportCount > 0) {
                                    Badge { Text(activeExportCount.toString()) }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Layers,
                                contentDescription = stringResource(R.string.cd_open_pipeline),
                                tint = if (activeExportCount > 0) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                    IconButton(onClick = onOpenAppearance) {
                        Icon(
                            imageVector = Icons.Rounded.Palette,
                            contentDescription = stringResource(R.string.cd_theme_settings),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        VaultSearchBar(
            query = searchQuery,
            onQueryChange = onSearchChange,
            placeholder = stringResource(R.string.action_search),
            testTag = "vault_search_input"
        )

        Spacer(Modifier.height(10.dp))

        FilterAndSortBar(
            selectedFilter = selectedFilter,
            counts = totalCounts,
            sortOption = sortOption,
            sortOrder = sortOrder,
            onFilterSelected = onFilterChange,
            onOpenSortSheet = { showSortSheet = true },
            onToggleSortOrder = onToggleSortDirection,
            tagPrefix = "vault"
        )

        Spacer(Modifier.height(6.dp))

        when {
            totalCounts.all == 0 -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_vault_empty),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth(0.75f)
                                .height(170.dp)
                                .clip(RoundedCornerShape(22.dp))
                        )
                        Spacer(Modifier.height(18.dp))
                        Text(
                            text = stringResource(R.string.empty_vault_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.empty_vault_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(18.dp))
                        Button(
                            onClick = onBrowseAppsTab,
                            modifier = Modifier.testTag("vault_go_to_apps_button")
                        ) {
                            Text(stringResource(R.string.nav_apps))
                        }
                    }
                }
            }

            items.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FilterListOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                            modifier = Modifier.size(52.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.empty_vault_filtered_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.empty_vault_filtered_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(14.dp))
                        FilledTonalButton(
                            onClick = {
                                onSearchChange("")
                                onFilterChange(AppFilter.ALL)
                            },
                            modifier = Modifier.testTag("vault_reset_filters_button")
                        ) {
                            Text(stringResource(R.string.filter_all))
                        }
                    }
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("vault_list"),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = items,
                        key = { it.id }
                    ) { item ->
                        val isSelected = item.id in selectedIds
                        val isSaving = item.id in savingToLocalIds
                        ExtractedApkCard(
                            item = item,
                            isSelected = isSelected,
                            isSaving = isSaving,
                            selectionMode = selectionMode,
                            sortOption = sortOption,
                            iconCache = iconCache,
                            onClick = {
                                if (selectionMode) onToggleSelect(item.id) else onItemClick(item)
                            },
                            onLongClick = { onToggleSelect(item.id) },
                            onSaveToDevice = { onSaveToDevice(item) },
                            onSaveAs = { onSaveAs(item) },
                            onInstall = { onInstallItem(item) },
                            onShare = { onShareItem(item) },
                            onDelete = { pendingDeleteSingle = item }
                        )
                    }
                }
            }
        }
    }

    if (showSortSheet) {
        SortOptionsBottomSheet(
            currentOption = sortOption,
            currentOrder = sortOrder,
            onSelect = onSortChange,
            onDismiss = { showSortSheet = false }
        )
    }

    if (pendingDeleteMulti) {
        val toDelete = items.filter { it.id in selectedIds }
        AlertDialog(
            onDismissRequest = { pendingDeleteMulti = false },
            title = { Text(stringResource(R.string.dialog_delete_multi_title)) },
            text = { Text(stringResource(R.string.dialog_delete_multi_body, toDelete.size)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteMulti = false
                        onDeleteItems(toDelete)
                    }
                ) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteMulti = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    pendingDeleteSingle?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteSingle = null },
            title = { Text(stringResource(R.string.dialog_delete_title)) },
            text = { Text(stringResource(R.string.dialog_delete_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteSingle = null
                        onDeleteItems(listOf(target))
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
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ExtractedApkCard(
    item: ExtractedApkEntity,
    isSelected: Boolean,
    isSaving: Boolean,
    selectionMode: Boolean,
    sortOption: AppSortOption,
    iconCache: AppIconCache,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onSaveToDevice: () -> Unit,
    onSaveAs: () -> Unit,
    onInstall: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        tonalElevation = if (isSelected) 2.dp else 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("vault_card_${item.packageName}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(contentAlignment = Alignment.BottomEnd) {
                AppIconImage(
                    packageName = item.packageName,
                    appName = item.appName,
                    iconCache = iconCache,
                    archiveApkPath = if (!item.isBundle) item.filePath else null,
                    size = 48.dp
                )
                androidx.compose.animation.AnimatedVisibility(visible = isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.appName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "v${item.versionName} • ${FormatUtils.formatBytes(item.sizeBytes)}" +
                        if (sortOption == AppSortOption.INSTALL_DATE) {
                            " • ${FormatUtils.formatDate(item.installedAtMillis)}"
                        } else {
                            ""
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(5.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppTypeBadge(isSystemApp = item.isSystemApp)
                    if (item.isBundle) SplitBundleBadge(isBundle = true)
                    if (!item.savedLocallyLabel.isNullOrBlank()) LocalSavedBadge()
                }
            }

            if (!selectionMode) {
                if (isSaving) {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onSaveToDevice,
                            modifier = Modifier.testTag("vault_save_${item.packageName}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = stringResource(R.string.action_save_to_device),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.testTag("vault_more_${item.packageName}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = stringResource(R.string.action_more_options),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_install)) },
                                    leadingIcon = { Icon(Icons.Rounded.InstallMobile, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onInstall()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_share)) },
                                    leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onShare()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_save_as)) },
                                    leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onSaveAs()
                                    }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(R.string.action_delete),
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onDelete()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

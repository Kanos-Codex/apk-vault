package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SettingsApplications
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppFilter
import com.example.data.AppSortOption
import com.example.data.SortOrder
import com.example.ui.FilterCounts

@Composable
fun FilterAndSortBar(
    selectedFilter: AppFilter,
    counts: FilterCounts,
    sortOption: AppSortOption,
    sortOrder: SortOrder,
    onFilterSelected: (AppFilter) -> Unit,
    onOpenSortSheet: () -> Unit,
    onToggleSortOrder: () -> Unit,
    tagPrefix: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            VaultFilterChip(
                label = "${stringResource(R.string.filter_user)} (${counts.user})",
                icon = Icons.Rounded.Person,
                selected = selectedFilter == AppFilter.USER,
                onClick = { onFilterSelected(AppFilter.USER) },
                testTag = "${tagPrefix}_filter_user"
            )
            VaultFilterChip(
                label = "${stringResource(R.string.filter_system)} (${counts.system})",
                icon = Icons.Rounded.SettingsApplications,
                selected = selectedFilter == AppFilter.SYSTEM,
                onClick = { onFilterSelected(AppFilter.SYSTEM) },
                testTag = "${tagPrefix}_filter_system"
            )
            VaultFilterChip(
                label = "${stringResource(R.string.filter_all)} (${counts.all})",
                icon = Icons.Rounded.Apps,
                selected = selectedFilter == AppFilter.ALL,
                onClick = { onFilterSelected(AppFilter.ALL) },
                testTag = "${tagPrefix}_filter_all"
            )
        }

        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val activeCount = when (selectedFilter) {
                AppFilter.ALL -> counts.all
                AppFilter.USER -> counts.user
                AppFilter.SYSTEM -> counts.system
            }
            Text(
                text = "$activeCount package${if (activeCount == 1) "" else "s"}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = onOpenSortSheet,
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("${tagPrefix}_sort_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Sort,
                            contentDescription = stringResource(R.string.cd_sort_options),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = sortOptionLabel(sortOption),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                IconButton(
                    onClick = onToggleSortOrder,
                    modifier = Modifier.testTag("${tagPrefix}_sort_direction")
                ) {
                    Icon(
                        imageVector = if (sortOrder == SortOrder.ASC) {
                            Icons.Rounded.ArrowUpward
                        } else {
                            Icons.Rounded.ArrowDownward
                        },
                        contentDescription = stringResource(R.string.cd_sort_direction),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultFilterChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1
            )
        },
        leadingIcon = {
            Icon(
                imageVector = if (selected) Icons.Rounded.Check else icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
        },
        shape = RoundedCornerShape(12.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
        ),
        modifier = Modifier.testTag(testTag)
    )
}

@Composable
fun sortOptionLabel(option: AppSortOption): String = when (option) {
    AppSortOption.NAME -> stringResource(R.string.sort_name)
    AppSortOption.SIZE -> stringResource(R.string.sort_size)
    AppSortOption.INSTALL_DATE -> stringResource(R.string.sort_install_date)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SortOptionsBottomSheet(
    currentOption: AppSortOption,
    currentOrder: SortOrder,
    onSelect: (AppSortOption, SortOrder) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.sort_sheet_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(Modifier.height(4.dp))

            SortOptionRow(
                title = stringResource(R.string.sort_name),
                subtitle = if (currentOption == AppSortOption.NAME && currentOrder == SortOrder.DESC) "Z → A" else "A → Z",
                icon = Icons.Rounded.SortByAlpha,
                selected = currentOption == AppSortOption.NAME,
                order = if (currentOption == AppSortOption.NAME) currentOrder else SortOrder.ASC,
                onClick = {
                    val nextOrder = if (currentOption == AppSortOption.NAME) currentOrder.toggled() else SortOrder.ASC
                    onSelect(AppSortOption.NAME, nextOrder)
                    onDismiss()
                },
                testTag = "sort_option_name"
            )

            SortOptionRow(
                title = stringResource(R.string.sort_size),
                subtitle = if (currentOption == AppSortOption.SIZE && currentOrder == SortOrder.ASC) "Smallest first" else "Largest first",
                icon = Icons.Rounded.DataUsage,
                selected = currentOption == AppSortOption.SIZE,
                order = if (currentOption == AppSortOption.SIZE) currentOrder else SortOrder.DESC,
                onClick = {
                    val nextOrder = if (currentOption == AppSortOption.SIZE) currentOrder.toggled() else SortOrder.DESC
                    onSelect(AppSortOption.SIZE, nextOrder)
                    onDismiss()
                },
                testTag = "sort_option_size"
            )

            SortOptionRow(
                title = stringResource(R.string.sort_install_date),
                subtitle = if (currentOption == AppSortOption.INSTALL_DATE && currentOrder == SortOrder.ASC) "Oldest first" else "Newest first",
                icon = Icons.Rounded.CalendarToday,
                selected = currentOption == AppSortOption.INSTALL_DATE,
                order = if (currentOption == AppSortOption.INSTALL_DATE) currentOrder else SortOrder.DESC,
                onClick = {
                    val nextOrder = if (currentOption == AppSortOption.INSTALL_DATE) currentOrder.toggled() else SortOrder.DESC
                    onSelect(AppSortOption.INSTALL_DATE, nextOrder)
                    onDismiss()
                },
                testTag = "sort_option_install_date"
            )
        }
    }
}

@Composable
private fun SortOptionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    order: SortOrder,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (selected) {
                Icon(
                    imageVector = if (order == SortOrder.ASC) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                    contentDescription = if (order == SortOrder.ASC) {
                        stringResource(R.string.sort_order_asc)
                    } else {
                        stringResource(R.string.sort_order_desc)
                    },
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

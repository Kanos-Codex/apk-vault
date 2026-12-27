package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ExtractedApkEntity
import com.example.export.ExportFileNaming
import com.example.export.ExportJob
import com.example.export.ExportNamingTemplate
import com.example.export.ExportOptions
import com.example.export.ExportPipelineState
import com.example.export.ExportStage
import com.example.ui.theme.LocalVaultColors
import com.example.ui.util.FormatUtils

@Composable
fun ExportPipelineFloatingBanner(
    state: ExportPipelineState,
    onOpenSheet: () -> Unit,
    onCancelAll: () -> Unit,
    onDismissFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visible = state.jobs.isNotEmpty()
    val animatedProgress by animateFloatAsState(
        targetValue = state.overallProgress,
        label = "pipeline_banner_progress"
    )
    val vaultColors = LocalVaultColors.current

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = modifier
    ) {
        val activeJob = state.activeJob
        val isRunning = state.isRunning

        Surface(
            onClick = onOpenSheet,
            shape = RoundedCornerShape(18.dp),
            color = if (isRunning) {
                MaterialTheme.colorScheme.surfaceContainerHigh
            } else if (state.failedCount > 0) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                vaultColors.successContainer
            },
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .testTag("pipeline_floating_banner")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(
                                if (isRunning) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                } else if (state.failedCount > 0) {
                                    MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
                                } else {
                                    vaultColors.success.copy(alpha = 0.16f)
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when {
                                isRunning -> Icons.Rounded.Layers
                                state.failedCount > 0 -> Icons.Rounded.ErrorOutline
                                else -> Icons.Rounded.CheckCircle
                            },
                            contentDescription = null,
                            tint = when {
                                isRunning -> MaterialTheme.colorScheme.primary
                                state.failedCount > 0 -> MaterialTheme.colorScheme.error
                                else -> vaultColors.success
                            },
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Spacer(Modifier.width(10.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        val headline = when {
                            activeJob != null -> "${activeJob.stage.label}: ${activeJob.app.label}"
                            isRunning -> "Preparing ${state.activeOrQueuedCount} export(s)…"
                            state.failedCount > 0 -> "${state.completedCount} exported, ${state.failedCount} failed"
                            else -> "Exported ${state.completedCount} package${if (state.completedCount == 1) "" else "s"}"
                        }
                        val subline = when {
                            activeJob != null && activeJob.totalBytes > 0L ->
                                "${FormatUtils.formatBytes(activeJob.bytesProcessed)} / ${FormatUtils.formatBytes(activeJob.totalBytes)} • ${(state.overallProgress * 100).toInt()}%"
                            activeJob != null -> "${activeJob.outputFileName} • ${state.queuedCount} queued"
                            else -> "Tap to inspect pipeline details"
                        }
                        Text(
                            text = headline,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subline,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = if (isRunning) onCancelAll else onDismissFinished,
                        modifier = Modifier.testTag("pipeline_banner_action")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(
                                if (isRunning) R.string.pipeline_cancel_all else R.string.pipeline_clear_done
                            ),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                if (isRunning) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { animatedProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 8.dp)
                            .height(5.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportPipelineSheet(
    state: ExportPipelineState,
    options: ExportOptions,
    supportsDirectDownloads: Boolean,
    onNamingTemplateChange: (ExportNamingTemplate) -> Unit,
    onIncludeSplitsChange: (Boolean) -> Unit,
    onVerifyIntegrityChange: (Boolean) -> Unit,
    onExportToDownloadsChange: (Boolean) -> Unit,
    onCancelJob: (String) -> Unit,
    onRetryJob: (String) -> Unit,
    onCancelAll: () -> Unit,
    onClearFinished: () -> Unit,
    onShareEntity: (ExtractedApkEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showSettings by remember { mutableStateOf(state.jobs.isEmpty()) }
    val animatedOverall by animateFloatAsState(
        targetValue = state.overallProgress,
        label = "pipeline_sheet_progress"
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.pipeline_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.pipeline_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    if (state.isRunning) {
                        TextButton(
                            onClick = onCancelAll,
                            modifier = Modifier.testTag("pipeline_cancel_all_btn")
                        ) {
                            Text(
                                text = stringResource(R.string.pipeline_cancel_all),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    } else if (state.jobs.isNotEmpty()) {
                        TextButton(
                            onClick = onClearFinished,
                            modifier = Modifier.testTag("pipeline_clear_done_btn")
                        ) {
                            Text(stringResource(R.string.pipeline_clear_done))
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Pipeline options collapsible card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.pipeline_settings_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(onClick = { showSettings = !showSettings }) {
                            Icon(
                                imageVector = if (showSettings) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null
                            )
                        }
                    }

                    AnimatedVisibility(visible = showSettings) {
                        Column(
                            modifier = Modifier.padding(top = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column {
                                Text(
                                    text = stringResource(R.string.pipeline_naming_label),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ExportNamingTemplate.entries.forEach { template ->
                                        FilterChip(
                                            selected = options.namingTemplate == template,
                                            onClick = { onNamingTemplateChange(template) },
                                            label = { Text(template.label, maxLines = 1) },
                                            shape = RoundedCornerShape(10.dp),
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                            ),
                                            modifier = Modifier.testTag("pipeline_template_${template.name}")
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Preview: ${ExportFileNaming.previewFileName(options.namingTemplate)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }

                            PipelineToggleRow(
                                title = stringResource(R.string.pipeline_bundle_splits),
                                subtitle = stringResource(R.string.pipeline_bundle_splits_hint),
                                checked = options.includeSplitBundles,
                                onCheckedChange = onIncludeSplitsChange,
                                testTag = "pipeline_toggle_splits"
                            )

                            PipelineToggleRow(
                                title = stringResource(R.string.pipeline_verify_sha),
                                subtitle = stringResource(R.string.pipeline_verify_sha_hint),
                                checked = options.verifyIntegrity,
                                onCheckedChange = onVerifyIntegrityChange,
                                testTag = "pipeline_toggle_verify"
                            )

                            if (supportsDirectDownloads) {
                                PipelineToggleRow(
                                    title = stringResource(R.string.settings_auto_save_title),
                                    subtitle = stringResource(R.string.settings_auto_save_subtitle),
                                    checked = options.exportToDownloads,
                                    onCheckedChange = onExportToDownloadsChange,
                                    testTag = "pipeline_toggle_downloads"
                                )
                            }
                        }
                    }
                }
            }

            if (state.isRunning) {
                Spacer(Modifier.height(12.dp))
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Overall progress (${state.completedCount}/${state.jobs.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${(state.overallProgress * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { animatedOverall },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            if (state.jobs.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Layers,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.pipeline_empty),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.pipeline_empty_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height((state.jobs.size * 98).coerceIn(120, 340).dp)
                        .testTag("pipeline_job_list"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(items = state.jobs.asReversed(), key = { it.id }) { job ->
                        ExportJobCard(
                            job = job,
                            onCancel = { onCancelJob(job.id) },
                            onRetry = { onRetryJob(job.id) },
                            onShare = {
                                job.resultEntity?.let(onShareEntity)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PipelineToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun ExportJobCard(
    job: ExportJob,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onShare: () -> Unit
) {
    val vaultColors = LocalVaultColors.current
    val animatedProgress by animateFloatAsState(
        targetValue = job.overallProgress,
        label = "job_progress_${job.id}"
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = job.app.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = job.outputFileName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                when (job.stage) {
                    ExportStage.COMPLETED -> {
                        if (job.resultEntity != null) {
                            IconButton(onClick = onShare) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = stringResource(R.string.action_share),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    ExportStage.FAILED, ExportStage.CANCELLED -> {
                        IconButton(onClick = onRetry) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.pipeline_retry),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    else -> {
                        IconButton(onClick = onCancel) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_cancel),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val (bg, fg) = when (job.stage) {
                    ExportStage.COMPLETED -> vaultColors.successContainer to vaultColors.success
                    ExportStage.FAILED -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
                    ExportStage.CANCELLED -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
                    ExportStage.QUEUED -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
                    else -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                }
                PillBadge(text = job.stage.label.uppercase(), containerColor = bg, contentColor = fg)

                if (job.options.verifyIntegrity && job.stage == ExportStage.COMPLETED && job.resultEntity?.sha256?.isNotEmpty() == true) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = vaultColors.success,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = FormatUtils.shortSha256(job.resultEntity.sha256),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (!job.stage.isTerminal && job.totalBytes > 0L) {
                    Text(
                        text = "${FormatUtils.formatBytes(job.bytesProcessed)} / ${FormatUtils.formatBytes(job.totalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!job.localExportLabel.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Saved: ${job.localExportLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = vaultColors.success,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!job.errorMessage.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = job.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!job.stage.isTerminal && job.stage != ExportStage.QUEUED) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
            }
        }
    }
}

package com.example.installer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

sealed interface InstallSessionEvent {
    data class Success(val packageName: String) : InstallSessionEvent
    data object Cancelled : InstallSessionEvent
    data class Failed(val message: String) : InstallSessionEvent
}

object ApkInstallEventBus {
    private val _events = MutableSharedFlow<InstallSessionEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<InstallSessionEvent> = _events.asSharedFlow()

    fun emit(event: InstallSessionEvent) {
        _events.tryEmit(event)
    }
}

class ApkInstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val packageName = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME).orEmpty()
        val statusMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmationIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmationIntent != null) {
                    confirmationIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirmationIntent) }
                        .onFailure {
                            ApkInstallEventBus.emit(
                                InstallSessionEvent.Failed("Could not open Android install prompt.")
                            )
                        }
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                ApkInstallEventBus.emit(InstallSessionEvent.Success(packageName))
            }

            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                ApkInstallEventBus.emit(InstallSessionEvent.Cancelled)
            }

            else -> {
                val friendly = when (status) {
                    PackageInstaller.STATUS_FAILURE_BLOCKED ->
                        "Installation was blocked by system policy."
                    PackageInstaller.STATUS_FAILURE_CONFLICT ->
                        "Conflicts with an existing app using a different signature."
                    PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                        "This APK is not compatible with your device."
                    PackageInstaller.STATUS_FAILURE_INVALID ->
                        "The APK file appears invalid or corrupted."
                    PackageInstaller.STATUS_FAILURE_STORAGE ->
                        "Not enough storage space to install this package."
                    else -> statusMessage ?: "Installation failed (code $status)."
                }
                ApkInstallEventBus.emit(InstallSessionEvent.Failed(friendly))
            }
        }
    }
}

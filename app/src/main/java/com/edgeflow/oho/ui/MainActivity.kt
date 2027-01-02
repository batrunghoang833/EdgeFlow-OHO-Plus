package com.edgeflow.oho.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.edgeflow.oho.EdgeFlowApp
import com.edgeflow.oho.core.compat.HyperOsHelper
import com.edgeflow.oho.core.compat.PermissionChecker
import com.edgeflow.oho.core.compat.SecureSettingsHelper
import com.edgeflow.oho.core.model.EdgeSide
import com.edgeflow.oho.service.EdgeFlowAccessibilityService
import com.edgeflow.oho.service.KeepAliveService
import com.edgeflow.oho.ui.i18n.AppStrings
import com.edgeflow.oho.ui.screens.*
import com.edgeflow.oho.ui.theme.EdgeFlowTheme

private enum class AppScreen {
    HOME, HANDLES, TOOLS, STYLE, SYSTEM
}

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = EdgeFlowApp.from(this)

        setContent {
            val config by app.repository.config.collectAsStateWithLifecycle()
            val logs by app.repository.logs.collectAsStateWithLifecycle()
            val strings = remember(config.language) { AppStrings.resolve(config.language) }
            val context = LocalContext.current

            var screenName by rememberSaveable { mutableStateOf(AppScreen.HOME.name) }
            val screen = remember(screenName) {
                try { AppScreen.valueOf(screenName) } catch (_: Throwable) { AppScreen.HOME }
            }
            fun navigateTo(dest: AppScreen) { screenName = dest.name }
            var selectedHandleId by rememberSaveable { mutableStateOf("right_main") }
            var editorStartLandscape by rememberSaveable { mutableStateOf(false) }

            BackHandler(enabled = screen != AppScreen.HOME) {
                navigateTo(AppScreen.HOME)
            }

            var a11yEnabled by remember { mutableStateOf(PermissionChecker.isAccessibilityEnabled(context)) }
            var overlayEnabled by remember { mutableStateOf(PermissionChecker.canDrawOverlays(context)) }
            var batteryIgnored by remember { mutableStateOf(PermissionChecker.isIgnoringBatteryOptimizations(context)) }
            var writeSettingsOk by remember { mutableStateOf(PermissionChecker.canWriteSettings(context)) }
            var secureSettingsOk by remember { mutableStateOf(SecureSettingsHelper.hasPermission(context)) }
            var usageStatsOk by remember { mutableStateOf(PermissionChecker.hasUsageStatsPermission(context)) }
            var dndOk by remember { mutableStateOf(PermissionChecker.hasDndPolicyAccess(context)) }
            var notifOk by remember { mutableStateOf(PermissionChecker.hasNotificationPermission(context)) }

            fun refreshPermissions() {
                a11yEnabled = PermissionChecker.isAccessibilityEnabled(context)
                overlayEnabled = PermissionChecker.canDrawOverlays(context)
                batteryIgnored = PermissionChecker.isIgnoringBatteryOptimizations(context)
                writeSettingsOk = PermissionChecker.canWriteSettings(context)
                secureSettingsOk = SecureSettingsHelper.hasPermission(context)
                usageStatsOk = PermissionChecker.hasUsageStatsPermission(context)
                dndOk = PermissionChecker.hasDndPolicyAccess(context)
                notifOk = PermissionChecker.hasNotificationPermission(context)
                KeepAliveService.sync(context, app.repository.config.value)
            }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val obs = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) refreshPermissions()
                }
                lifecycleOwner.lifecycle.addObserver(obs)
                onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
            }

            val notifLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { refreshPermissions() }

            val exportLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("application/json")
            ) { uri ->
                if (uri != null) {
                    try {
                        contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(app.repository.exportJson().toByteArray(Charsets.UTF_8))
                        }
                        Toast.makeText(context, strings.exportOk, Toast.LENGTH_SHORT).show()
                    } catch (_: Throwable) {
                        Toast.makeText(context, strings.importFail, Toast.LENGTH_SHORT).show()
                    }
                }
            }

            val importLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    try {
                        val content = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        val ok = content != null && app.repository.importJson(content)
                        Toast.makeText(
                            context,
                            if (ok) strings.importOk else strings.importFail,
                            Toast.LENGTH_SHORT
                        ).show()
                    } catch (_: Throwable) {
                        Toast.makeText(context, strings.importFail, Toast.LENGTH_SHORT).show()
                    }
                }
            }

            EdgeFlowTheme(themeMode = config.themeMode) {
                Scaffold(
                    topBar = {
                        if (screen != AppScreen.HOME) {
                            TopAppBar(
                                title = {
                                    Text(
                                        when (screen) {
                                            AppScreen.HANDLES -> strings.tabHandles
                                            AppScreen.TOOLS -> strings.tabTools
                                            AppScreen.STYLE -> strings.tabStyle
                                            AppScreen.SYSTEM -> strings.tabMore
                                            AppScreen.HOME -> strings.appName
                                        }
                                    )
                                },
                                navigationIcon = {
                                    IconButton(onClick = { navigateTo(AppScreen.HOME) }) {
                                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                                    }
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.background
                                )
                            )
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        when (screen) {
                            AppScreen.HOME -> HomeScreen(
                                config = config,
                                strings = strings,
                                appCatalog = app.appCatalog,
                                a11yEnabled = a11yEnabled,
                                batteryIgnored = batteryIgnored,
                                secureSettingsOk = secureSettingsOk,
                                usageStatsOk = usageStatsOk,
                                onToggleMaster = { on ->
                                    app.repository.update { it.copy(masterEnabled = on, paused = false) }
                                    if (!on) {
                                        KeepAliveService.stopBankWatch(context)
                                        val svc = EdgeFlowAccessibilityService.instance
                                        if (svc != null) {
                                            svc.enterBankMode(null, watchForExit = false)
                                            a11yEnabled = false
                                        } else if (SecureSettingsHelper.disableEdgeFlowAccessibility(context)) {
                                            a11yEnabled = false
                                        }
                                    } else if (!a11yEnabled) {
                                        KeepAliveService.stopBankWatch(context)
                                        if (SecureSettingsHelper.restoreAccessibility(context)) {
                                            a11yEnabled = true
                                        } else {
                                            HyperOsHelper.openAccessibilitySettings(context)
                                        }
                                    }
                                    KeepAliveService.sync(context, app.repository.config.value)
                                },
                                onTogglePause = {
                                    app.repository.update { it.copy(paused = !it.paused) }
                                    KeepAliveService.sync(context, app.repository.config.value)
                                },
                                onEnterBankMode = {
                                    val svc = EdgeFlowAccessibilityService.instance
                                    if (svc != null) {
                                        svc.enterBankMode(null)
                                        a11yEnabled = false
                                        Toast.makeText(
                                            context,
                                            if (strings.isVi) "Đã tắt Trợ năng thật — mở VNeID / MB Bank ngay!" else "Accessibility disabled for safe Bank/VNeID login!",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else if (SecureSettingsHelper.disableEdgeFlowAccessibility(context)) {
                                        a11yEnabled = false
                                        Toast.makeText(
                                            context,
                                            if (strings.isVi) "Đã tắt Trợ năng thật!" else "Accessibility disabled!",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        HyperOsHelper.openAccessibilitySettings(context)
                                    }
                                },
                                onRestoreAccessibility = {
                                    app.repository.update { it.copy(masterEnabled = true, paused = false) }
                                    if (!SecureSettingsHelper.restoreAccessibility(context)) {
                                        HyperOsHelper.openAccessibilitySettings(context)
                                    } else {
                                        a11yEnabled = true
                                    }
                                },
                                onToggleHandleSide = { side: EdgeSide, enabled: Boolean ->
                                    app.repository.update { cfg ->
                                        cfg.copy(handles = cfg.handles.map { h ->
                                            if (h.side == side && h.slot == com.edgeflow.oho.core.model.HandleSlot.MAIN) {
                                                h.copy(enabled = enabled)
                                            } else h
                                        })
                                    }
                                },
                                onSelectHandle = { handle, openInLandscape ->
                                    selectedHandleId = handle.id
                                    editorStartLandscape = openInLandscape
                                    navigateTo(AppScreen.HANDLES)
                                },
                                onOpenTools = { navigateTo(AppScreen.TOOLS) },
                                onOpenStyle = { navigateTo(AppScreen.STYLE) },
                                onOpenSystem = { navigateTo(AppScreen.SYSTEM) }
                            )
                            AppScreen.HANDLES -> HandleEditorScreen(
                                config = config,
                                strings = strings,
                                appCatalog = app.appCatalog,
                                selectedHandleId = selectedHandleId,
                                initialLandscape = editorStartLandscape,
                                onSelectHandleId = { selectedHandleId = it },
                                onUpdateConfig = { app.repository.update(it) }
                            )
                            AppScreen.TOOLS -> ToolsConfigScreen(
                                config = config,
                                strings = strings,
                                appCatalog = app.appCatalog,
                                onUpdateConfig = { app.repository.update(it) }
                            )
                            AppScreen.STYLE -> StyleFeedbackScreen(
                                config = config,
                                strings = strings,
                                onUpdateConfig = { app.repository.update(it) }
                            )
                            AppScreen.SYSTEM -> SystemAndHyperOsScreen(
                                config = config,
                                strings = strings,
                                appCatalog = app.appCatalog,
                                logs = logs,
                                a11yEnabled = a11yEnabled,
                                overlayEnabled = overlayEnabled,
                                batteryIgnored = batteryIgnored,
                                writeSettingsOk = writeSettingsOk,
                                secureSettingsOk = secureSettingsOk,
                                usageStatsOk = usageStatsOk,
                                dndOk = dndOk,
                                notifOk = notifOk,
                                onRequestNotifPermission = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                                onUpdateConfig = { app.repository.update(it) },
                                onExportJson = { exportLauncher.launch("edgeflow-oho-backup-v2.json") },
                                onImportJson = { importLauncher.launch(arrayOf("application/json", "text/*")) },
                                onResetDefaults = {
                                    app.repository.resetToDefaults()
                                    Toast.makeText(context, strings.resetOk, Toast.LENGTH_SHORT).show()
                                },
                                onClearLogs = { app.repository.clearLogs() }
                            )
                        }
                    }
                }
            }
        }
    }
}

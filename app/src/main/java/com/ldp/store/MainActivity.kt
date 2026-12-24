package com.ldp.store

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ldp.store.data.AppActionState
import com.ldp.store.data.ReleaseChannel
import com.ldp.store.ui.StoreViewModel
import com.ldp.store.ui.screens.AdminStudioScreen
import com.ldp.store.ui.screens.AppDetailScreen
import com.ldp.store.ui.screens.DiscoverScreen
import com.ldp.store.ui.screens.DownloadsScreen
import com.ldp.store.ui.screens.SettingsScreen
import com.ldp.store.ui.screens.UpdatesScreen
import com.ldp.store.ui.theme.LDPStoreTheme
import com.ldp.store.worker.UpdateCheckWorker

class MainActivity : ComponentActivity() {
    private val viewModel: StoreViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Zero-splash immediate entry on Android 12+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { splashScreenView ->
                splashScreenView.remove()
            }
        }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        handleIncomingIntent(intent)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            // Defer all disk/network/package scanning until after first Compose frame
            LaunchedEffect(Unit) {
                viewModel.bootstrapAsync()
            }

            LDPStoreTheme(themeMode = state.themeMode) {
                LDPStoreRoot(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (viewModel.uiState.value.hasLoadedOnce) {
            viewModel.refreshInstalledApps()
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val openTab = intent?.getIntExtra(UpdateCheckWorker.EXTRA_OPEN_TAB, -1) ?: -1
        if (openTab in 0..3) {
            viewModel.selectTab(openTab)
        }
    }
}

@Composable
private fun LDPStoreRoot(viewModel: StoreViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    val selectedApp = state.selectedApp
    if (selectedApp != null) {
        AppDetailScreen(
            app = selectedApp,
            state = state,
            imageLoader = viewModel.imageLoader,
            onBack = viewModel::closeSubScreen,
            onDownload = viewModel::startDownload,
            onOpenWeb = viewModel::openExternalHttpsUrl,
            onOpenInstalled = viewModel::openInstalledApp,
            onUninstall = viewModel::requestUninstallPackage,
            onToggleBeta = { enabled -> viewModel.toggleAppBeta(selectedApp.id, enabled) },
            onShare = viewModel::sharePlainText,
            onCopy = viewModel::copyToClipboard,
            onSubmitReview = viewModel::submitReview,
            onSubmitBugReportCloud = viewModel::submitBugReport,
            onShareBugReport = viewModel::shareBugReport
        )
        return
    }

    if (state.showAdminStudio) {
        AdminStudioScreen(
            state = state,
            onBack = viewModel::closeSubScreen,
            onInspectApkUri = viewModel::inspectLocalApk,
            onSaveDraftApp = viewModel::saveAdminDraftApp,
            onDeleteDraftApp = viewModel::deleteAdminDraftApp,
            onApplyLocal = viewModel::applyDraftToLocalCatalog,
            onCopyJson = { viewModel.copyToClipboard("apps.json", viewModel.buildExportCatalogJson()) },
            onShareJson = { viewModel.sharePlainText(viewModel.buildExportCatalogJson(), "apps.json") },
            onExportJsonToUri = viewModel::exportJsonToUri,
            onPushToSupabase = viewModel::pushDraftAppToSupabase,
            onDeleteFromSupabase = viewModel::deleteAppFromSupabase
        )
        return
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                val items = listOf(
                    Triple(stringResource(R.string.tab_discover), Icons.Filled.Explore to Icons.Outlined.Explore, 0),
                    Triple(stringResource(R.string.tab_updates), Icons.Filled.SystemUpdate to Icons.Outlined.SystemUpdate, 0),
                    Triple(stringResource(R.string.tab_downloads), Icons.Filled.Download to Icons.Outlined.Download, 0),
                    Triple(stringResource(R.string.tab_settings), Icons.Filled.Settings to Icons.Outlined.Settings, 0)
                )
                items.forEachIndexed { index, (label, icons, _) ->
                    val selected = state.selectedTab == index
                    NavigationBarItem(
                        selected = selected,
                        onClick = { viewModel.selectTab(index) },
                        icon = {
                            if (index == 1 && state.updates.isNotEmpty()) {
                                BadgedBox(
                                    badge = {
                                        Badge { Text(state.updates.size.toString()) }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (selected) icons.first else icons.second,
                                        contentDescription = label
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = if (selected) icons.first else icons.second,
                                    contentDescription = label
                                )
                            }
                        },
                        label = { Text(label, maxLines = 1) },
                        modifier = Modifier.testTag("nav_tab_$index")
                    )
                }
            }
        }
    ) { innerPadding ->
        when (state.selectedTab) {
            0 -> DiscoverScreen(
                state = state,
                imageLoader = viewModel.imageLoader,
                onSearchChange = viewModel::setSearchQuery,
                onCategorySelect = viewModel::setSelectedCategory,
                onRefresh = viewModel::refreshCatalog,
                onOpenSettings = { viewModel.selectTab(3) },
                onAppClick = { viewModel.openAppDetail(it.id) },
                onQuickAction = { app, action ->
                    val useBeta = (state.defaultAllowBeta || app.id in state.betaEnabledAppIds) && app.beta != null
                    val target = app.releaseFor(if (useBeta) ReleaseChannel.BETA else ReleaseChannel.STABLE)
                    when (action) {
                        AppActionState.OPEN -> viewModel.openInstalledApp(app.packageName)
                        AppActionState.LAUNCH_WEB -> target?.let { viewModel.openExternalHttpsUrl(it.downloadUrl) }
                        AppActionState.ROLLBACK_REQUIRED -> viewModel.openAppDetail(app.id)
                        AppActionState.INSTALL, AppActionState.UPDATE, AppActionState.DOWNLOAD_WINDOWS ->
                            target?.let { viewModel.startDownload(app, it) }
                        else -> Unit
                    }
                },
                modifier = Modifier.padding(innerPadding)
            )

            1 -> UpdatesScreen(
                state = state,
                imageLoader = viewModel.imageLoader,
                onRefresh = viewModel::refreshCatalog,
                onUpdateAll = viewModel::updateAll,
                onContinueInstallQueue = viewModel::launchNextFromInstallQueue,
                onUpdateSingle = { app ->
                    val useBeta = (state.defaultAllowBeta || app.id in state.betaEnabledAppIds) && app.beta != null
                    val target = app.releaseFor(if (useBeta) ReleaseChannel.BETA else ReleaseChannel.STABLE)
                    if (target != null) viewModel.startDownload(app, target)
                },
                onOpenApp = viewModel::openInstalledApp,
                onOpenSettings = { viewModel.selectTab(3) },
                onAppClick = { viewModel.openAppDetail(it.id) },
                modifier = Modifier.padding(innerPadding)
            )

            2 -> DownloadsScreen(
                state = state,
                onPause = viewModel.downloadEngine::pause,
                onResume = viewModel.downloadEngine::resume,
                onCancel = viewModel.downloadEngine::cancel,
                onDeleteCompleted = viewModel.downloadEngine::deleteCompletedFile,
                onInstallApk = viewModel::installApk,
                onOpenInstallSettings = viewModel::openInstallUnknownAppsSettings,
                onShareFile = viewModel::shareDownloadedFile,
                onOpenDownloadUrl = viewModel::openExternalHttpsUrl,
                modifier = Modifier.padding(innerPadding)
            )

            3 -> SettingsScreen(
                state = state,
                onSaveCatalogUrl = viewModel::saveCatalogUrl,
                onRefreshCatalog = viewModel::refreshCatalog,
                onSaveSupabase = viewModel::saveSupabaseConfig,
                onAdminSignIn = viewModel::signInAdmin,
                onAdminSignOut = viewModel::signOutAdmin,
                onOpenAdminStudio = viewModel::openAdminStudio,
                onThemeChange = viewModel::setThemeMode,
                onAllowBetaChange = viewModel::setDefaultAllowBeta,
                onAutoDeleteChange = viewModel::setAutoDeleteApk,
                onUpdateIntervalChange = viewModel::setUpdateInterval,
                onOpenInstallSettings = viewModel::openInstallUnknownAppsSettings,
                onClearCaches = viewModel::clearAllCaches,
                modifier = Modifier.padding(innerPadding)
            )
        }
    }
}

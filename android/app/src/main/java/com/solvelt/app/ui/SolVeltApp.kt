package com.solvelt.app.ui

import android.content.ClipData
import android.content.res.Configuration
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solvelt.app.SolVeltTab
import com.solvelt.app.TestTxState
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.FiatCurrency
import com.solvelt.app.core.network.LiquidTokenDto
import com.solvelt.app.core.wallet.InstalledWalletInfo
import com.solvelt.app.core.wallet.WalletUiState
import com.solvelt.app.feature.account.AccountPreferences
import com.solvelt.app.feature.account.AccountRole
import com.solvelt.app.feature.account.AccountUiState
import com.solvelt.app.feature.account.AuthEntryMode
import com.solvelt.app.feature.account.AuthOnboardingScreen
import com.solvelt.app.feature.account.AuthSessionState
import com.solvelt.app.feature.account.MerchantDraft
import com.solvelt.app.feature.account.MerchantTier
import com.solvelt.app.feature.account.SettingsScreen
import com.solvelt.app.feature.account.UserDraft
import com.solvelt.app.feature.lensrug.LensRugHistoryItem
import com.solvelt.app.feature.lensrug.LensRugScreen
import com.solvelt.app.feature.lensrug.LensRugUiState
import com.solvelt.app.feature.pulse.PulseScreen
import com.solvelt.app.feature.pulse.PulseUiState
import com.solvelt.app.feature.tapsettle.MerchantTargetMode
import com.solvelt.app.feature.tapsettle.TapSettleMode
import com.solvelt.app.feature.tapsettle.TapSettleScreen
import com.solvelt.app.feature.tapsettle.TapSettleUiState
import com.solvelt.app.ui.components.ClusterMenuPill
import com.solvelt.app.ui.components.LensRugIcon
import com.solvelt.app.ui.components.PulseIcon
import com.solvelt.app.ui.components.SettingsIcon
import com.solvelt.app.ui.components.TapSettleIcon
import com.solvelt.app.ui.theme.SolVeltTheme
import com.solvelt.app.ui.theme.semantic
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class TapSettleCallbacks(
    val onSelectMode: (TapSettleMode) -> Unit = {},
    val onRefreshRates: () -> Unit = {},
    val onSelectCurrency: (FiatCurrency) -> Unit = {},
    val onKeypadPress: (String) -> Unit = {},
    val onSelectPreset: (Long) -> Unit = {},
    val onSelectMerchantMode: (MerchantTargetMode) -> Unit = {},
    val onCustomMerchantChange: (String) -> Unit = {},
    val onCreateInvoice: () -> Unit = {},
    val onSimulateTapCheckout: () -> Unit = {},
    val onOpenQrScanner: () -> Unit = {},
    val onDismissQrScanner: () -> Unit = {},
    val onManualUriChange: (String) -> Unit = {},
    val onIngestUri: (String) -> Unit = {},
    val onRefreshBuyerTokens: () -> Unit = {},
    val onSelectBuyerToken: (LiquidTokenDto) -> Unit = {},
    val onVerifyTokenInLensRug: (mint: String, symbol: String) -> Unit = { _, _ -> },
    val onSwitchToDemoMerchant: () -> Unit = {},
    val onRequestQuote: () -> Unit = {},
    val onPayInvoice: () -> Unit = {},
    val onExternalSigChange: (String) -> Unit = {},
    val onVerifyExternalSig: (String) -> Unit = {},
    val onRetryVerify: () -> Unit = {},
    val onResetInvoice: () -> Unit = {},
    val onDismissError: () -> Unit = {},
    val onSelectTipPercent: (Int) -> Unit = {},
    val onSelectSplitCount: (Int) -> Unit = {},
    val onItemNoteChange: (String) -> Unit = {},
    val onClearReceiptHistory: () -> Unit = {},
    val onOpenMerchantSettings: () -> Unit = {},
    val onToggleSoundbox: () -> Unit = {},
    val onTestSoundbox: () -> Unit = {},
    val onSelectPosInputMode: (com.solvelt.app.feature.tapsettle.PosInputMode) -> Unit = {},
    val onIncrementCartItem: (String) -> Unit = {},
    val onDecrementCartItem: (String) -> Unit = {},
    val onClearCart: () -> Unit = {},
    val onAddCatalogItem: (name: String, priceFiat: Double) -> Unit = { _, _ -> },
    val onUpdateCatalogItem: (id: String, name: String, priceFiat: Double) -> Unit = { _, _, _ -> },
    val onDeleteCatalogItem: (String) -> Unit = {},
    val onResetCatalogDefaults: () -> Unit = {},
    val onOpenTreasurySweep: () -> Unit = {},
    val onDismissTreasurySweep: () -> Unit = {},
    val onSelectSweepAsset: (String) -> Unit = {},
    val onSelectSweepPercent: (Int) -> Unit = {},
    val onSweepAmountChange: (String) -> Unit = {},
    val onRefreshSweepQuote: () -> Unit = {},
    val onExecuteMainnetSweep: () -> Unit = {},
    val onExecuteDevnetVaultSweep: () -> Unit = {},
    val onSwitchToMainnet: () -> Unit = {},
    val onSwitchClusterAndLoadPendingUri: () -> Unit = {},
    val onToggleMerchantAutoWatch: () -> Unit = {},
    val onSelectSpendWallet: (walletId: String) -> Unit = {},
    val onStartMerchantCreation: (MerchantTier) -> Unit = {},
    val onToggleHideBuyerBalances: () -> Unit = {},
)

data class LensRugCallbacks(
    val onToggleScanner: (Boolean) -> Unit = {},
    val onInspectMint: (mint: String, sourceLabel: String) -> Unit = { _, _ -> },
    val onOpenPasteDialog: () -> Unit = {},
    val onDismissPasteDialog: () -> Unit = {},
    val onPasteInputChange: (String) -> Unit = {},
    val onSubmitPaste: (String) -> Unit = {},
    val onSelectQuickBuyAmount: (Long) -> Unit = {},
    val onQuickBuyClick: () -> Unit = {},
    val onDismissError: () -> Unit = {},
    val onSearchQueryChange: (String) -> Unit = {},
    val onClearSearch: () -> Unit = {},
    val onToggleWatchlist: (LensRugHistoryItem) -> Unit = {},
    val onClearHistory: () -> Unit = {},
)

data class PulseCallbacks(
    val onRefresh: () -> Unit = {},
    val onOpenTokenInLensRug: (mint: String, sourceLabel: String) -> Unit = { _, _ -> },
    val onSyncWidget: () -> Unit = {},
    val onDismissError: () -> Unit = {},
    val onToggleHideBalances: () -> Unit = {},
    val onQuickChargePos: () -> Unit = {},
    val onQuickScanToken: () -> Unit = {},
    val onQuickSweepRwa: () -> Unit = {},
)

data class AccountCallbacks(
    val onSelectAuthMode: (AuthEntryMode) -> Unit = {},
    val onEmailChange: (String) -> Unit = {},
    val onPasswordChange: (String) -> Unit = {},
    val onConfirmPasswordChange: (String) -> Unit = {},
    val onSignUpFullNameChange: (String) -> Unit = {},
    val onSignInEmail: () -> Unit = {},
    val onSignUpEmail: () -> Unit = {},
    val onSignInWallet: () -> Unit = {},
    val onLinkWallet: () -> Unit = {},
    val onContinueAsGuest: () -> Unit = {},
    val onOpenAuthFromSettings: (AuthEntryMode) -> Unit = {},
    val onDismissAuthOverlay: () -> Unit = {},
    val onSelectOnboardingRole: (AccountRole) -> Unit = {},
    val onProceedFromRoleSelection: () -> Unit = {},
    val onGoBackOnboardingStep: () -> Unit = {},
    val onRestartOnboarding: () -> Unit = {},
    val onCancelOnboardingOverride: () -> Unit = {},
    val onUserDraftChange: ((UserDraft) -> UserDraft) -> Unit = {},
    val onSaveUserOnboarding: () -> Unit = {},
    val onMerchantDraftChange: ((MerchantDraft) -> MerchantDraft) -> Unit = {},
    val onPickLogoUri: (Uri) -> Unit = {},
    val onRemoveLogo: () -> Unit = {},
    val onUseConnectedWallet: () -> Unit = {},
    val onSaveMerchantOnboarding: () -> Unit = {},
    val onSkipMerchantOnboarding: () -> Unit = {},
    val onSaveUserProfile: () -> Unit = {},
    val onSaveMerchantProfile: () -> Unit = {},
    val onChangePassword: (currentPassword: String?, newPassword: String, email: String?, onDone: () -> Unit) -> Unit = { _, _, _, _ -> },
    val onRefreshProfile: () -> Unit = {},
    val onSignOut: () -> Unit = {},
    val onClearMessages: () -> Unit = {},
    val onStartMerchantCreation: (MerchantTier) -> Unit = {},
    val onAddManualWallet: (cluster: ClusterConfig, address: String, label: String, setActive: Boolean) -> Unit = { _, _, _, _ -> },
    val onConnectAndAddWallet: (cluster: ClusterConfig, label: String) -> Unit = { _, _ -> },
    val onSelectSpendWallet: (walletId: String) -> Unit = {},
    val onRemoveSavedWallet: (walletId: String) -> Unit = {},
    val onUpdatePreferences: ((AccountPreferences) -> AccountPreferences) -> Unit = {},
    val onLoadActiveSessions: () -> Unit = {},
    val onRevokeOtherSessions: () -> Unit = {},
    val onTestSoundbox: () -> Unit = {},
    val onConsumeExpandedSection: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SolVeltApp(
    wallet: WalletUiState,
    installedWalletInfo: InstalledWalletInfo = InstalledWalletInfo(),
    cluster: ClusterConfig,
    testTx: TestTxState,
    selectedTab: SolVeltTab = SolVeltTab.TapSettle,
    onSelectTab: (SolVeltTab) -> Unit = {},
    tapSettle: TapSettleUiState = TapSettleUiState(),
    tapSettleCallbacks: TapSettleCallbacks = TapSettleCallbacks(),
    lensRug: LensRugUiState = LensRugUiState(),
    lensRugCallbacks: LensRugCallbacks = LensRugCallbacks(),
    pulse: PulseUiState = PulseUiState(),
    pulseCallbacks: PulseCallbacks = PulseCallbacks(),
    account: AccountUiState = AccountUiState(session = AuthSessionState.Guest()),
    accountCallbacks: AccountCallbacks = AccountCallbacks(),
    onSelectCluster: (ClusterConfig) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onDismissError: () -> Unit,
    onTestSignAndBroadcast: () -> Unit,
    settingsExpandedSection: String? = null,
    modifier: Modifier = Modifier,
) {
    val tabs = SolVeltTab.entries
    val motion = MaterialTheme.motionScheme
    val tapSettleScroll = rememberScrollState()
    val lensRugScroll = rememberScrollState()
    val pulseScroll = rememberScrollState()
    val settingsScroll = rememberScrollState()
    val connectedWalletPubkey = when (wallet) {
        is WalletUiState.Connected -> wallet.pubkey
        is WalletUiState.Signing -> wallet.pubkey
        is WalletUiState.Error -> wallet.pubkey
        WalletUiState.Disconnected, WalletUiState.Connecting -> null
    }

    if (account.showAuthGate || account.needsOnboarding) {
        AuthOnboardingScreen(
            uiState = account,
            connectedWalletPubkey = connectedWalletPubkey,
            detectedWalletName = installedWalletInfo.primaryWalletName,
            onSelectAuthMode = accountCallbacks.onSelectAuthMode,
            onEmailChange = accountCallbacks.onEmailChange,
            onPasswordChange = accountCallbacks.onPasswordChange,
            onConfirmPasswordChange = accountCallbacks.onConfirmPasswordChange,
            onSignUpFullNameChange = accountCallbacks.onSignUpFullNameChange,
            onSignInEmail = accountCallbacks.onSignInEmail,
            onSignUpEmail = accountCallbacks.onSignUpEmail,
            onSignInWallet = accountCallbacks.onSignInWallet,
            onContinueAsGuest = accountCallbacks.onContinueAsGuest,
            onDismissAuthOverlay = accountCallbacks.onDismissAuthOverlay,
            onSelectOnboardingRole = accountCallbacks.onSelectOnboardingRole,
            onProceedFromRoleSelection = accountCallbacks.onProceedFromRoleSelection,
            onGoBackOnboardingStep = accountCallbacks.onGoBackOnboardingStep,
            onCancelOnboardingOverride = accountCallbacks.onCancelOnboardingOverride,
            onUserDraftChange = accountCallbacks.onUserDraftChange,
            onSaveUserOnboarding = accountCallbacks.onSaveUserOnboarding,
            onMerchantDraftChange = accountCallbacks.onMerchantDraftChange,
            onPickLogoUri = accountCallbacks.onPickLogoUri,
            onRemoveLogo = accountCallbacks.onRemoveLogo,
            onUseConnectedWallet = accountCallbacks.onUseConnectedWallet,
            onSaveMerchantOnboarding = accountCallbacks.onSaveMerchantOnboarding,
            onSkipMerchantOnboarding = accountCallbacks.onSkipMerchantOnboarding,
            onClearMessages = accountCallbacks.onClearMessages,
            modifier = modifier,
        )
        return
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            SolVeltTopBar(
                cluster = cluster,
                wallet = wallet,
                onSelectCluster = onSelectCluster,
                onConnect = onConnect,
                onDisconnect = onDisconnect,
                onOpenSettings = { onSelectTab(SolVeltTab.Settings) },
            )
        },
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 0.dp,
                ) {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = tab == selectedTab,
                            onClick = { onSelectTab(tab) },
                            icon = {
                                when (tab) {
                                    SolVeltTab.TapSettle -> TapSettleIcon()
                                    SolVeltTab.LensRug -> LensRugIcon()
                                    SolVeltTab.Pulse -> PulseIcon()
                                    SolVeltTab.Settings -> SettingsIcon()
                                }
                            },
                            label = {
                                Text(
                                    text = tab.title,
                                    fontWeight = if (tab == selectedTab) FontWeight.SemiBold else FontWeight.Medium,
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize(),
        ) {
            if (wallet is WalletUiState.Error) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp),
                ) {
                    WalletErrorBanner(
                        message = wallet.message,
                        onDismiss = onDismissError,
                    )
                }
            }

            AnimatedContent(
                targetState = selectedTab,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                transitionSpec = {
                    val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (fadeIn(motion.fastEffectsSpec()) +
                        slideInHorizontally(motion.defaultSpatialSpec()) { it / 10 * direction }) togetherWith
                        (fadeOut(motion.fastEffectsSpec()) +
                            slideOutHorizontally(motion.defaultSpatialSpec()) { -it / 10 * direction })
                },
                label = "tabContent",
            ) { tab ->
                when (tab) {
                    SolVeltTab.TapSettle -> {
                        PullToRefreshBox(
                            isRefreshing = tapSettle.ratesLoading,
                            onRefresh = tapSettleCallbacks.onRefreshRates,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(tapSettleScroll)
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                TapSettleScreen(
                                    uiState = tapSettle,
                                    cluster = cluster,
                                    wallet = wallet,
                                    onConnect = onConnect,
                                    onSelectMode = tapSettleCallbacks.onSelectMode,
                                    onRefreshRates = tapSettleCallbacks.onRefreshRates,
                                    onSelectCurrency = tapSettleCallbacks.onSelectCurrency,
                                    onKeypadPress = tapSettleCallbacks.onKeypadPress,
                                    onSelectPreset = tapSettleCallbacks.onSelectPreset,
                                    onSelectMerchantMode = tapSettleCallbacks.onSelectMerchantMode,
                                    onCustomMerchantChange = tapSettleCallbacks.onCustomMerchantChange,
                                    onCreateInvoice = tapSettleCallbacks.onCreateInvoice,
                                    onSimulateTapCheckout = tapSettleCallbacks.onSimulateTapCheckout,
                                    onOpenQrScanner = tapSettleCallbacks.onOpenQrScanner,
                                    onDismissQrScanner = tapSettleCallbacks.onDismissQrScanner,
                                    onManualUriChange = tapSettleCallbacks.onManualUriChange,
                                    onIngestUri = tapSettleCallbacks.onIngestUri,
                                    onRefreshBuyerTokens = tapSettleCallbacks.onRefreshBuyerTokens,
                                    onSelectBuyerToken = tapSettleCallbacks.onSelectBuyerToken,
                                    onVerifyTokenInLensRug = tapSettleCallbacks.onVerifyTokenInLensRug,
                                    onSwitchToDemoMerchant = tapSettleCallbacks.onSwitchToDemoMerchant,
                                    onRequestQuote = tapSettleCallbacks.onRequestQuote,
                                    onPayInvoice = tapSettleCallbacks.onPayInvoice,
                                    onExternalSigChange = tapSettleCallbacks.onExternalSigChange,
                                    onVerifyExternalSig = tapSettleCallbacks.onVerifyExternalSig,
                                    onRetryVerify = tapSettleCallbacks.onRetryVerify,
                                    onResetInvoice = tapSettleCallbacks.onResetInvoice,
                                    onDismissError = tapSettleCallbacks.onDismissError,
                                    onSelectTipPercent = tapSettleCallbacks.onSelectTipPercent,
                                    onSelectSplitCount = tapSettleCallbacks.onSelectSplitCount,
                                    onItemNoteChange = tapSettleCallbacks.onItemNoteChange,
                                    onClearReceiptHistory = tapSettleCallbacks.onClearReceiptHistory,
                                    onOpenMerchantSettings = tapSettleCallbacks.onOpenMerchantSettings,
                                    onToggleSoundbox = tapSettleCallbacks.onToggleSoundbox,
                                    onTestSoundbox = tapSettleCallbacks.onTestSoundbox,
                                    onSelectPosInputMode = tapSettleCallbacks.onSelectPosInputMode,
                                    onIncrementCartItem = tapSettleCallbacks.onIncrementCartItem,
                                    onDecrementCartItem = tapSettleCallbacks.onDecrementCartItem,
                                    onClearCart = tapSettleCallbacks.onClearCart,
                                    onAddCatalogItem = tapSettleCallbacks.onAddCatalogItem,
                                    onUpdateCatalogItem = tapSettleCallbacks.onUpdateCatalogItem,
                                    onDeleteCatalogItem = tapSettleCallbacks.onDeleteCatalogItem,
                                    onResetCatalogDefaults = tapSettleCallbacks.onResetCatalogDefaults,
                                    onOpenTreasurySweep = tapSettleCallbacks.onOpenTreasurySweep,
                                    onDismissTreasurySweep = tapSettleCallbacks.onDismissTreasurySweep,
                                    onSelectSweepAsset = tapSettleCallbacks.onSelectSweepAsset,
                                    onSelectSweepPercent = tapSettleCallbacks.onSelectSweepPercent,
                                    onSweepAmountChange = tapSettleCallbacks.onSweepAmountChange,
                                    onRefreshSweepQuote = tapSettleCallbacks.onRefreshSweepQuote,
                                    onExecuteMainnetSweep = tapSettleCallbacks.onExecuteMainnetSweep,
                                    onExecuteDevnetVaultSweep = tapSettleCallbacks.onExecuteDevnetVaultSweep,
                                    onSwitchToMainnet = tapSettleCallbacks.onSwitchToMainnet,
                                    onSwitchClusterAndLoadPendingUri = tapSettleCallbacks.onSwitchClusterAndLoadPendingUri,
                                    onToggleMerchantAutoWatch = tapSettleCallbacks.onToggleMerchantAutoWatch,
                                    onSelectSpendWallet = tapSettleCallbacks.onSelectSpendWallet,
                                    onStartMerchantCreation = tapSettleCallbacks.onStartMerchantCreation,
                                    onToggleHideBuyerBalances = tapSettleCallbacks.onToggleHideBuyerBalances,
                                )
                            }
                        }
                    }
                    SolVeltTab.LensRug -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(lensRugScroll)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            LensRugScreen(
                                uiState = lensRug,
                                cluster = cluster,
                                wallet = wallet,
                                onToggleScanner = lensRugCallbacks.onToggleScanner,
                                onInspectMint = lensRugCallbacks.onInspectMint,
                                onOpenPasteDialog = lensRugCallbacks.onOpenPasteDialog,
                                onDismissPasteDialog = lensRugCallbacks.onDismissPasteDialog,
                                onPasteInputChange = lensRugCallbacks.onPasteInputChange,
                                onSubmitPaste = lensRugCallbacks.onSubmitPaste,
                                onSelectQuickBuyAmount = lensRugCallbacks.onSelectQuickBuyAmount,
                                onQuickBuyClick = lensRugCallbacks.onQuickBuyClick,
                                onDismissError = lensRugCallbacks.onDismissError,
                                onSearchQueryChange = lensRugCallbacks.onSearchQueryChange,
                                onClearSearch = lensRugCallbacks.onClearSearch,
                                onToggleWatchlist = lensRugCallbacks.onToggleWatchlist,
                                onClearHistory = lensRugCallbacks.onClearHistory,
                            )
                        }
                    }
                    SolVeltTab.Pulse -> {
                        PullToRefreshBox(
                            isRefreshing = pulse.refreshing,
                            onRefresh = pulseCallbacks.onRefresh,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(pulseScroll)
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                PulseScreen(
                                    uiState = pulse,
                                    wallet = wallet,
                                    cluster = cluster,
                                    userProfile = account.activeUser,
                                    onConnect = onConnect,
                                    onRefresh = pulseCallbacks.onRefresh,
                                    onOpenTokenInLensRug = pulseCallbacks.onOpenTokenInLensRug,
                                    onSyncWidget = pulseCallbacks.onSyncWidget,
                                    onDismissError = pulseCallbacks.onDismissError,
                                    onToggleHideBalances = pulseCallbacks.onToggleHideBalances,
                                    onQuickChargePos = pulseCallbacks.onQuickChargePos,
                                    onQuickScanToken = pulseCallbacks.onQuickScanToken,
                                    onQuickSweepRwa = pulseCallbacks.onQuickSweepRwa,
                                )
                            }
                        }
                    }
                    SolVeltTab.Settings -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(settingsScroll)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SettingsScreen(
                                uiState = account,
                                cluster = cluster,
                                connectedWalletPubkey = connectedWalletPubkey,
                                detectedWalletName = installedWalletInfo.primaryWalletName,
                                onSelectCluster = onSelectCluster,
                                onOpenAuth = accountCallbacks.onOpenAuthFromSettings,
                                onSignInWallet = accountCallbacks.onSignInWallet,
                                onLinkWallet = accountCallbacks.onLinkWallet,
                                onRefreshProfile = accountCallbacks.onRefreshProfile,
                                onSignOut = accountCallbacks.onSignOut,
                                onRestartOnboarding = accountCallbacks.onRestartOnboarding,
                                onUserDraftChange = accountCallbacks.onUserDraftChange,
                                onSaveUserProfile = accountCallbacks.onSaveUserProfile,
                                onMerchantDraftChange = accountCallbacks.onMerchantDraftChange,
                                onPickLogoUri = accountCallbacks.onPickLogoUri,
                                onRemoveLogo = accountCallbacks.onRemoveLogo,
                                onUseConnectedWallet = accountCallbacks.onUseConnectedWallet,
                                onSaveMerchantProfile = accountCallbacks.onSaveMerchantProfile,
                                onChangePassword = accountCallbacks.onChangePassword,
                                onClearMessages = accountCallbacks.onClearMessages,
                                testTx = testTx,
                                walletConnected = wallet is WalletUiState.Connected,
                                onTestSignAndBroadcast = onTestSignAndBroadcast,
                                onStartMerchantCreation = accountCallbacks.onStartMerchantCreation,
                                onAddManualWallet = accountCallbacks.onAddManualWallet,
                                onConnectAndAddWallet = accountCallbacks.onConnectAndAddWallet,
                                onSelectSpendWallet = accountCallbacks.onSelectSpendWallet,
                                onRemoveSavedWallet = accountCallbacks.onRemoveSavedWallet,
                                onUpdatePreferences = accountCallbacks.onUpdatePreferences,
                                onLoadActiveSessions = accountCallbacks.onLoadActiveSessions,
                                onRevokeOtherSessions = accountCallbacks.onRevokeOtherSessions,
                                onTestSoundbox = accountCallbacks.onTestSoundbox,
                                initialExpandedSection = settingsExpandedSection,
                                onConsumeExpandedSection = accountCallbacks.onConsumeExpandedSection,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SolVeltTopBar(
    cluster: ClusterConfig,
    wallet: WalletUiState,
    onSelectCluster: (ClusterConfig) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenSettings: () -> Unit = {},
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .statusBarsPadding()
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SolVeltEmblem(modifier = Modifier.size(22.dp))
                    Text(
                        text = "SolVelt",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ClusterMenuPill(
                        selected = cluster,
                        onSelect = onSelectCluster,
                    )
                    WalletTopPill(
                        wallet = wallet,
                        onConnect = onConnect,
                        onDisconnect = onDisconnect,
                        onOpenSettings = onOpenSettings,
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun SolVeltEmblem(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val outer = Path().apply {
            moveTo(w * 0.5f, 0f)
            lineTo(w, h * 0.5f)
            lineTo(w * 0.5f, h)
            lineTo(0f, h * 0.5f)
            close()
        }
        drawPath(
            path = outer,
            brush = Brush.linearGradient(listOf(primary, tertiary)),
        )
        val inner = Path().apply {
            moveTo(w * 0.5f, h * 0.24f)
            lineTo(w * 0.72f, h * 0.5f)
            lineTo(w * 0.5f, h * 0.76f)
            lineTo(w * 0.28f, h * 0.5f)
            close()
        }
        drawPath(
            path = inner,
            color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.22f),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WalletTopPill(
    wallet: WalletUiState,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenSettings: () -> Unit = {},
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var menuExpanded by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_400)
            copied = false
        }
    }

    val pubkey = when (wallet) {
        is WalletUiState.Connected -> wallet.pubkey
        is WalletUiState.Signing -> wallet.pubkey
        is WalletUiState.Error -> wallet.pubkey
        WalletUiState.Disconnected, WalletUiState.Connecting -> null
    }
    val walletLabel = (wallet as? WalletUiState.Connected)?.walletLabel?.trim()?.takeIf { it.isNotEmpty() }
    val isConnectingOrSigning = wallet is WalletUiState.Connecting || wallet is WalletUiState.Signing

    Box {
        when {
            isConnectingOrSigning -> {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.heightIn(min = 34.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        LoadingIndicator(modifier = Modifier.size(14.dp))
                        Text(
                            text = if (wallet is WalletUiState.Signing) "Signing…" else "Connecting…",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
            pubkey == null -> {
                Surface(
                    onClick = onConnect,
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                    modifier = Modifier.heightIn(min = 34.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = "Connect",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            else -> {
                val short = "${pubkey.take(4)}…${pubkey.takeLast(4)}"
                val pillText = when {
                    copied -> "Copied"
                    walletLabel != null -> walletLabel
                    else -> short
                }
                Surface(
                    onClick = { menuExpanded = true },
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .widthIn(max = 136.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.semantic.success),
                        )
                        Text(
                            text = pillText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Text(
                            text = "▾",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (walletLabel != null) "Copy address ($short)" else "Copy address",
                            )
                        },
                        onClick = {
                            scope.launch {
                                clipboard.setClipEntry(
                                    ClipEntry(ClipData.newPlainText("Wallet address", pubkey)),
                                )
                            }
                            copied = true
                            menuExpanded = false
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Account & Settings") },
                        onClick = {
                            menuExpanded = false
                            onOpenSettings()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Disconnect") },
                        colors = MenuDefaults.itemColors(textColor = MaterialTheme.colorScheme.error),
                        onClick = {
                            menuExpanded = false
                            onDisconnect()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun WalletErrorBanner(
    message: String,
    onDismiss: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onDismiss) {
                Text("Dismiss")
            }
        }
    }
}

@Preview(name = "Disconnected Light", showBackground = true)
@Preview(name = "Disconnected Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun SolVeltAppDisconnectedPreview() {
    SolVeltTheme {
        SolVeltApp(
            wallet = WalletUiState.Disconnected,
            cluster = ClusterConfig.DEVNET,
            testTx = TestTxState.Idle,
            onSelectCluster = {},
            onConnect = {},
            onDisconnect = {},
            onDismissError = {},
            onTestSignAndBroadcast = {},
        )
    }
}

@Preview(name = "Connected Success Light", showBackground = true)
@Preview(name = "Connected Success Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun SolVeltAppConnectedPreview() {
    SolVeltTheme {
        SolVeltApp(
            wallet = WalletUiState.Connected(
                pubkey = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU",
                authToken = "preview-token",
            ),
            cluster = ClusterConfig.DEVNET,
            testTx = TestTxState.Success(
                signature = "5verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW",
                explorerUrl = "https://explorer.solana.com/tx/5verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW?cluster=devnet",
            ),
            onSelectCluster = {},
            onConnect = {},
            onDisconnect = {},
            onDismissError = {},
            onTestSignAndBroadcast = {},
        )
    }
}

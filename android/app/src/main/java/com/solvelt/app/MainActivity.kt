package com.solvelt.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import com.solvelt.app.ui.SolVeltApp
import com.solvelt.app.ui.theme.SolVeltTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            SolVeltTheme {
                val viewModel: MainViewModel = viewModel()
                val wallet by viewModel.walletState.collectAsStateWithLifecycle()
                val cluster by viewModel.cluster.collectAsStateWithLifecycle()
                val testTx by viewModel.testTx.collectAsStateWithLifecycle()

                SolVeltApp(
                    wallet = wallet,
                    cluster = cluster,
                    testTx = testTx,
                    onSelectCluster = viewModel::selectCluster,
                    onConnect = { viewModel.connect(this) },
                    onDisconnect = viewModel::disconnect,
                    onDismissError = viewModel::dismissWalletError,
                    onTestSignAndBroadcast = { viewModel.testDevnetSignAndBroadcast(this) },
                )
                SeekerConnectDialogs(viewModel.dialogs)
            }
        }
    }
}

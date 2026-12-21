package com.hermitech.nomados

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material.icons.filled.Hub
import com.hermitech.nomados.api.NomadApiService
import com.hermitech.nomados.ui.AgentsScreen
import com.hermitech.nomados.wealth.ProposalStatus
import com.hermitech.nomados.wealth.WealthViewModel
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hermitech.nomados.reminders.ReminderScheduler
import com.hermitech.nomados.ui.CommandScreen
import com.hermitech.nomados.ui.ComplianceScreen
import com.hermitech.nomados.ui.FinanceScreen
import com.hermitech.nomados.ui.Ink
import com.hermitech.nomados.ui.NomadTheme
import com.hermitech.nomados.ui.PanelBg
import com.hermitech.nomados.ui.SafetyScreen
import com.hermitech.nomados.ui.TravelScreen
import com.hermitech.nomados.arbitrage.ArbitrageScreen
import com.hermitech.nomados.arbitrage.ArbitrageViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ReminderScheduler.ensureChannel(this)
        // Starts the local API if it's switched on (NOMAD OS → Agents → API).
        runCatching { NomadApiService.sync(this) }
        setContent { NomadTheme { NomadApp() } }
    }
}

private data class Tab(val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab("Command", Icons.Default.Dashboard),
    Tab("Finance", Icons.Default.AccountBalanceWallet),
    Tab("Travel", Icons.Default.Flight),
    Tab("Comply", Icons.Default.Gavel),
    Tab("Safety", Icons.Default.Shield),
    Tab("Arbitrage", Icons.Default.Storefront),
    Tab("Agents", Icons.Default.Hub)
)

@Composable
private fun NomadApp(vm: NomadViewModel = viewModel()) {
    val arbitrageVm: ArbitrageViewModel = viewModel()
    val wealthVm: WealthViewModel = viewModel()
    val pendingProposals by wealthVm.proposals.collectAsState()
    val state by vm.state.collectAsState()
    val message by vm.message.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    Scaffold(
        containerColor = Ink,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar(containerColor = PanelBg) {
                // Counts of things that need attention, so problems show without opening each tab.
                val badges = listOf(
                    state.overdue.size,
                    state.budgetStatuses.count { it.overBudget },
                    state.itineraryIssues.size,
                    state.assessments.count { it.overstay },
                    0,
                    0,
                    pendingProposals.count { it.status == ProposalStatus.PENDING }
                )
                TABS.forEachIndexed { i, t ->
                    val count = badges[i]
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = {
                            if (count > 0) {
                                BadgedBox(badge = { Badge { Text(if (count > 9) "9+" else count.toString()) } }) {
                                    Icon(t.icon, contentDescription = "${t.label}: $count need attention")
                                }
                            } else {
                                Icon(t.icon, contentDescription = null)
                            }
                        },
                        label = { Text(t.label) }
                    )
                }
            }
        }
    ) { padding ->
        Box(
            Modifier.fillMaxSize()
                .background(Brush.radialGradient(listOf(PanelBg, Ink), radius = 1100f))
                .padding(padding)
        ) {
            when (tab) {
                0 -> CommandScreen(state, onRecordIncome = { vm.recordRecurringIncome() })
                1 -> FinanceScreen(state, vm)
                2 -> TravelScreen(state, vm)
                3 -> ComplianceScreen(state, vm)
                4 -> SafetyScreen(state, vm)
                5 -> ArbitrageScreen(arbitrageVm)
                else -> AgentsScreen(wealthVm)
            }
        }
    }
}

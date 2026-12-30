package com.yopos.app.presentation.customers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yopos.app.domain.model.Customer
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.presentation.common.theme.YoEmerald
import com.yopos.app.presentation.common.theme.YoPurple
import com.yopos.app.presentation.common.theme.YoWarning

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomersScreen(
    orgId: String,
    outletId: String,
    config: OutletConfig,
    viewModel: CustomersViewModel = hiltViewModel()
) {
    LaunchedEffect(orgId, outletId) {
        viewModel.bind(orgId, outletId)
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showAddDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        viewModel.clearMessage()
    }

    fun tierFor(c: Customer): Pair<String, Color> {
        val spentRupees = c.totalSpentPaise / 100
        return when {
            spentRupees >= 20000 -> "Platinum" to Color(0xFF22D3EE)
            spentRupees >= 5000 -> "Gold" to YoWarning
            else -> "Silver" to Color(0xFF94A3B8)
        }
    }

    val filtered = remember(state.customers, state.searchQuery) {
        val q = state.searchQuery.trim().lowercase()
        if (q.isEmpty()) state.customers
        else state.customers.filter { it.name.lowercase().contains(q) || it.phone.contains(q) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = YoPurple,
                contentColor = Color.White
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add Customer")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            var selectedTab by remember { mutableIntStateOf(0) }
            Text("Customers, Loyalty & Offers", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface
            ) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Directory (${state.customers.size})") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Offers & Segments") })
            }

            if (selectedTab == 1) {
                LoyaltyOffersView(
                    segmentCounts = state.segmentCounts,
                    personalizedOffers = state.personalizedOffers,
                    campaigns = state.campaigns,
                    currency = config.currency,
                    onSaveCampaign = viewModel::saveCampaign,
                    onDeleteCampaign = viewModel::deleteCampaign
                )
            } else {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::setSearch,
                    placeholder = { Text("Search by name or phone...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (filtered.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No customers found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 84.dp)
                    ) {
                        items(filtered, key = { it.id }) { cust ->
                            val (tierName, tierColor) = tierFor(cust)
                            Surface(
                                onClick = { viewModel.selectCustomer(cust) },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(cust.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                            Surface(shape = RoundedCornerShape(6.dp), color = tierColor.copy(alpha = 0.16f)) {
                                                Text(tierName, style = MaterialTheme.typography.labelSmall, color = tierColor, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                            }
                                        }
                                        Text("${cust.phone} • ${cust.visits} visits", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("${cust.loyaltyPoints} pts", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = YoEmerald)
                                        Text(BusinessRules.formatCurrency(cust.totalSpentPaise, config.currency), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    state.selectedCustomer?.let { cust ->
        val (tierName, tierColor) = tierFor(cust)
        var deltaText by remember { mutableStateOf("") }

        ModalBottomSheet(
            onDismissRequest = { viewModel.selectCustomer(null) },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text(cust.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                        Text("${cust.phone} • $tierName Tier", color = tierColor, fontWeight = FontWeight.SemiBold)
                    }
                    Text("${cust.loyaltyPoints} pts", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = YoEmerald)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = deltaText,
                        onValueChange = { deltaText = it },
                        label = { Text("Adjust Points (+/-)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = {
                        val d = deltaText.toIntOrNull()
                        if (d != null && d != 0) {
                            viewModel.adjustPoints(cust.id, d)
                            deltaText = ""
                        }
                    }) { Text("Update") }
                }

                Text("Order History", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (state.isLoadingHistory) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                } else if (state.customerHistory.isEmpty()) {
                    Text("No past invoices linked.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 220.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(state.customerHistory, key = { it.id }) { inv ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(inv.invoiceNumber, fontWeight = FontWeight.SemiBold)
                                Text(BusinessRules.formatCurrency(inv.grandTotalPaise, config.currency), color = YoWarning, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Add Customer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name *") }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank() && phone.isNotBlank()) {
                        viewModel.addCustomer(name, phone)
                        showAddDialog = false
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } }
        )
    }
}

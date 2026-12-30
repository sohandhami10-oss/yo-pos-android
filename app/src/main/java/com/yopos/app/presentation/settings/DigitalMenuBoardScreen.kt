package com.yopos.app.presentation.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.presentation.common.theme.KeepScreenOn
import com.yopos.app.presentation.common.theme.YoCrimson
import com.yopos.app.presentation.common.theme.YoEmerald
import com.yopos.app.presentation.common.theme.YoPurple
import com.yopos.app.presentation.common.theme.YoWarning

@Composable
fun DigitalMenuBoardScreen(
    orgId: String,
    outletId: String,
    config: OutletConfig,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    KeepScreenOn(enabled = true)

    LaunchedEffect(orgId, outletId, config) {
        viewModel.bind(orgId, outletId, config)
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val categories = remember(state.menuItems) {
        listOf("All") + state.menuItems.map { it.category.ifBlank { "General" } }.distinct().sorted()
    }
    var selectedCat by remember { mutableStateOf("All") }
    val shown = remember(state.menuItems, selectedCat) {
        val base = if (selectedCat == "All") state.menuItems else state.menuItems.filter { it.category == selectedCat }
        base.filter { it.isAvailable && !it.outOfStock }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("${config.resName} • Digital Menu", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
            Surface(shape = RoundedCornerShape(999.dp), color = YoEmerald.copy(alpha = 0.16f)) {
                Text("LIVE", style = MaterialTheme.typography.labelSmall, color = YoEmerald, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(categories) { cat ->
                FilterChip(
                    selected = selectedCat == cat,
                    onClick = { selectedCat = cat },
                    label = { Text(cat) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = YoPurple, selectedLabelColor = Color.White)
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 180.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(shown, key = { it.id }) { item ->
                val isVeg = item.dietaryTag.equals("VEG", ignoreCase = true)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = (if (isVeg) YoEmerald else YoCrimson).copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = item.dietaryTag,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isVeg) YoEmerald else YoCrimson,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                BusinessRules.formatCurrency(item.pricePaise, config.currency),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = YoWarning
                            )
                        }
                        Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (item.description.isNotBlank()) {
                            Text(item.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                        }
                    }
                }
            }
        }
    }
}

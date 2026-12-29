package com.yopos.app.presentation.pos

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.yopos.app.domain.model.*
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.presentation.common.components.BillQrCard
import com.yopos.app.presentation.common.theme.*
import com.yopos.app.util.InvoicePdfGenerator
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun PosScreen(
    orgId: String,
    outletId: String,
    operator: OperatorContext,
    config: OutletConfig,
    widthSizeClass: WindowWidthSizeClass,
    viewModel: PosViewModel = hiltViewModel()
) {
    KeepScreenOn(enabled = true)

    LaunchedEffect(orgId, outletId, operator.uid, config) {
        viewModel.bindSession(orgId, outletId, operator, config)
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        viewModel.clearToast()
    }

    var showCartSheet by remember { mutableStateOf(false) }
    var showTableSheet by remember { mutableStateOf(false) }
    var showGuestDialog by remember { mutableStateOf(false) }
    var showDiscountDialog by remember { mutableStateOf(false) }
    var showChargesDialog by remember { mutableStateOf(false) }
    var showSplitDialog by remember { mutableStateOf(false) }
    var showVoidDialog by remember { mutableStateOf(false) }
    var modifierPickerItem by remember { mutableStateOf<MenuItem?>(null) }

    val isTablet = widthSizeClass == WindowWidthSizeClass.Expanded
    val curr = config.currency
    val totalItemCount = state.activeOrder.items.sumOf { it.qty }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Left / Main Menu Column
            Box(
                modifier = Modifier
                    .weight(if (isTablet) 0.6f else 1f)
                    .fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Top Action Header: Channel + Table Selector Pill (matching reference T-04 v)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OrderChannel.entries.forEach { ch ->
                                val active = state.activeOrder.channel == ch
                                FilterChip(
                                    selected = active,
                                    onClick = { viewModel.setOrderChannel(ch) },
                                    label = { Text(ch.label, style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = YoPurple,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }

                        // Purple Table / Token Pill (matching reference UI)
                        Button(
                            onClick = { showTableSheet = true },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = YoPurple),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = state.activeOrder.table ?: "Table",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    // Search + Quick Shelf Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = state.searchQuery,
                            onValueChange = viewModel::setSearchQuery,
                            placeholder = { Text("Search dishes...") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            trailingIcon = {
                                if (state.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                        Icon(Icons.Rounded.Clear, contentDescription = "Clear")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surface,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                focusedBorderColor = YoPurple,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Quick Shelf (Menu / Favorites / Recent) & Dietary Filter
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(PosQuickShelf.entries) { shelf ->
                            val selected = state.quickShelf == shelf
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.setQuickShelf(shelf) },
                                label = { Text(shelf.label) },
                                leadingIcon = {
                                    val ic = when (shelf) {
                                        PosQuickShelf.MENU -> Icons.Rounded.RestaurantMenu
                                        PosQuickShelf.FAVORITES -> Icons.Rounded.Star
                                        PosQuickShelf.RECENT -> Icons.Rounded.History
                                    }
                                    Icon(ic, contentDescription = null, modifier = Modifier.size(15.dp))
                                }
                            )
                        }
                        items(PosDietaryFilter.entries.filter { it != PosDietaryFilter.ALL }) { df ->
                            FilterChip(
                                selected = state.dietaryFilter == df,
                                onClick = {
                                    viewModel.setDietaryFilter(
                                        if (state.dietaryFilter == df) PosDietaryFilter.ALL else df
                                    )
                                },
                                label = { Text(df.label) }
                            )
                        }
                    }

                    // Category Chips (matching reference UI: All, Dosa, Idly, Rice, Snacks)
                    if (state.quickShelf == PosQuickShelf.MENU) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(state.categories) { cat ->
                                val selected = state.selectedCategory == cat
                                Surface(
                                    onClick = { viewModel.selectCategory(cat) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) YoPurple else MaterialTheme.colorScheme.surface,
                                    border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Text(
                                        text = cat,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }

                    // 3-Column Menu Grid (matching reference UI)
                    if (state.filteredMenu.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No menu items match your filter.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 108.dp),
                            contentPadding = PaddingValues(
                                start = 12.dp,
                                end = 12.dp,
                                top = 8.dp,
                                bottom = if (!isTablet && totalItemCount > 0) 92.dp else 16.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(state.filteredMenu, key = { it.id }) { item ->
                                val outOfStock = BusinessRules.isMenuItemOutOfStock(item, config)
                                val qtyInCart = state.activeOrder.items
                                    .filter { it.itemId == item.id }
                                    .sumOf { it.qty }
                                val isFav = state.favoriteIds.contains(item.id)

                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (qtyInCart > 0) YoPurple else MaterialTheme.colorScheme.outline
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .combinedClickable(
                                            onClick = {
                                                if (item.variants.isNotEmpty() || item.modifiers.isNotEmpty()) {
                                                    modifierPickerItem = item
                                                } else {
                                                    viewModel.addToCart(item)
                                                }
                                            },
                                            onLongClick = { viewModel.toggleFavorite(item.id) }
                                        )
                                ) {
                                    Box(modifier = Modifier.padding(8.dp)) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .aspectRatio(1.25f)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                            ) {
                                                if (item.imageUrl.isNotBlank()) {
                                                    AsyncImage(
                                                        model = item.imageUrl,
                                                        contentDescription = item.name,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Icon(
                                                        Icons.Rounded.Fastfood,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                                        modifier = Modifier
                                                            .size(32.dp)
                                                            .align(Alignment.Center)
                                                    )
                                                }

                                                // Favorite star top-left
                                                if (isFav) {
                                                    Icon(
                                                        Icons.Rounded.Star,
                                                        contentDescription = "Favorite",
                                                        tint = YoWarning,
                                                        modifier = Modifier
                                                            .align(Alignment.TopStart)
                                                            .padding(4.dp)
                                                            .size(16.dp)
                                                    )
                                                }

                                                // Stock or Out-of-stock badge
                                                if (outOfStock) {
                                                    Surface(
                                                        color = YoCrimson,
                                                        shape = RoundedCornerShape(6.dp),
                                                        modifier = Modifier
                                                            .align(Alignment.BottomStart)
                                                            .padding(4.dp)
                                                    ) {
                                                        Text(
                                                            "OUT",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = Color.White,
                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                        )
                                                    }
                                                }
                                            }

                                            Text(
                                                text = item.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )

                                            Text(
                                                text = BusinessRules.formatCurrency(item.pricePaise, curr),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }

                                        if (qtyInCart > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .size(24.dp)
                                                    .clip(CircleShape)
                                                    .background(YoPurple),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "$qtyInCart",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.White
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Floating Bottom Cart Bar (Phone mode, matching reference UI: "2 Items | ₹ 260" + "View Cart ->")
                androidx.compose.animation.AnimatedVisibility(
                    visible = !isTablet && totalItemCount > 0,
                    enter = slideInVertically(tween(240)) { it } + fadeIn(tween(220)),
                    exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(180)),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xFF1F163D),
                        border = BorderStroke(1.dp, YoPurple.copy(alpha = 0.55f)),
                        shadowElevation = 12.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.ShoppingCart, contentDescription = null, tint = YoPurpleLight)
                                Text(
                                    text = "$totalItemCount ${if (totalItemCount == 1) "Item" else "Items"}  |  ${
                                        BusinessRules.formatCurrency(state.totals.grandTotalPaise, curr)
                                    }",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Brush.horizontalGradient(listOf(YoPurpleDeep, YoPurple)))
                            ) {
                                TextButton(
                                    onClick = { showCartSheet = true },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Text("View Cart", color = Color.White, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Tablet Right-Hand Cart Pane
            if (isTablet) {
                VerticalDivider(color = MaterialTheme.colorScheme.outline)
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .weight(0.4f)
                        .fillMaxHeight()
                ) {
                    CartPanelContent(
                        state = state,
                        config = config,
                        onIncrementQty = { viewModel.updateItemQty(it, 1) },
                        onDecrementQty = { viewModel.updateItemQty(it, -1) },
                        onUpdateNote = viewModel::updateItemNote,
                        onAddUpsell = { viewModel.addToCart(it) },
                        onOpenGuestModal = { showGuestDialog = true },
                        onOpenDiscountModal = { showDiscountDialog = true },
                        onOpenChargesModal = { showChargesDialog = true },
                        onOpenSplitModal = { showSplitDialog = true },
                        onSendKot = viewModel::sendKot,
                        onGenerateBill = viewModel::generateBill,
                        onVoidOrder = { showVoidDialog = true }
                    )
                }
            }
        }
    }

    // Mobile Cart Bottom Sheet
    if (showCartSheet && !isTablet) {
        ModalBottomSheet(
            onDismissRequest = { showCartSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            CartPanelContent(
                state = state,
                config = config,
                onIncrementQty = { viewModel.updateItemQty(it, 1) },
                onDecrementQty = { viewModel.updateItemQty(it, -1) },
                onUpdateNote = viewModel::updateItemNote,
                onAddUpsell = { viewModel.addToCart(it) },
                onOpenGuestModal = { showGuestDialog = true },
                onOpenDiscountModal = { showDiscountDialog = true },
                onOpenChargesModal = { showChargesDialog = true },
                onOpenSplitModal = { showSplitDialog = true },
                onSendKot = {
                    viewModel.sendKot()
                    showCartSheet = false
                },
                onGenerateBill = {
                    viewModel.generateBill()
                    showCartSheet = false
                },
                onVoidOrder = {
                    showCartSheet = false
                    showVoidDialog = true
                },
                modifier = Modifier.padding(bottom = 16.dp)
            )
        }
    }

    if (showTableSheet) {
        TableAndOpenOrderSheet(
            tables = state.tables,
            openOrders = state.openOrders,
            activeTable = state.activeOrder.table,
            currencySymbol = curr,
            onSelectTable = viewModel::selectTable,
            onResumeOrder = viewModel::resumeOpenOrder,
            onStartChannel = viewModel::setOrderChannel,
            onDismiss = { showTableSheet = false }
        )
    }

    if (showGuestDialog) {
        GuestAttachDialog(
            customers = state.customers,
            onAttach = viewModel::attachGuest,
            onSelectCustomer = viewModel::selectExistingCustomer,
            onDismiss = { showGuestDialog = false }
        )
    }

    if (showDiscountDialog) {
        DiscountAndLoyaltyDialog(
            state = state,
            config = config,
            onApplyCoupon = viewModel::applyCoupon,
            onApplyManual = viewModel::applyManualDiscount,
            onToggleLoyalty = viewModel::toggleRedeemLoyalty,
            onClear = viewModel::clearDiscount,
            onDismiss = { showDiscountDialog = false }
        )
    }

    if (showChargesDialog) {
        ChargesAndTipDialog(
            order = state.activeOrder,
            currencySymbol = curr,
            onSave = viewModel::updateCharges,
            onDismiss = { showChargesDialog = false }
        )
    }

    if (showSplitDialog) {
        SplitBillPreviewDialog(
            totals = state.totals,
            currencySymbol = curr,
            onDismiss = { showSplitDialog = false }
        )
    }

    if (showVoidDialog) {
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showVoidDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Void / Cancel Order") },
            text = {
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reason *") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (reason.isNotBlank()) {
                            viewModel.voidActiveOrder(reason.trim())
                            showVoidDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = YoCrimson)
                ) { Text("Confirm Void") }
            },
            dismissButton = { TextButton(onClick = { showVoidDialog = false }) { Text("Cancel") } }
        )
    }

    // Variant / Modifier Picker Dialog
    modifierPickerItem?.let { item ->
        var selectedVariant by remember { mutableStateOf(item.variants.firstOrNull()) }
        val selectedMods = remember { mutableStateListOf<MenuModifier>() }
        AlertDialog(
            onDismissRequest = { modifierPickerItem = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(item.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (item.variants.isNotEmpty()) {
                        Text("Variant", style = MaterialTheme.typography.labelLarge)
                        item.variants.forEach { v ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                RadioButton(selected = selectedVariant == v, onClick = { selectedVariant = v })
                                Text("${v.name} (${BusinessRules.formatCurrency(v.pricePaise, curr)})")
                            }
                        }
                    }
                    if (item.modifiers.isNotEmpty()) {
                        Text("Add-ons / Modifiers", style = MaterialTheme.typography.labelLarge)
                        item.modifiers.forEach { m ->
                            val checked = selectedMods.contains(m)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        if (it) selectedMods += m else selectedMods -= m
                                    }
                                )
                                Text("${m.name} (+${BusinessRules.formatCurrency(m.pricePaise, curr)})")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.addToCart(item, selectedVariant, selectedMods.toList())
                    modifierPickerItem = null
                }) { Text("Add to Cart") }
            },
            dismissButton = { TextButton(onClick = { modifierPickerItem = null }) { Text("Cancel") } }
        )
    }

    // Immediate Generated Bill Preview Sheet with Payment UPI QR
    state.lastGeneratedInvoice?.let { genInv ->
        val context = LocalContext.current
        val coroutineScope = rememberCoroutineScope()
        ModalBottomSheet(
            onDismissRequest = viewModel::dismissGeneratedBill,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Bill Generated",
                            style = MaterialTheme.typography.labelLarge,
                            color = YoEmerald,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${genInv.invoiceNumber} • ${genInv.table ?: genInv.channel.label}",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Text(
                        text = BusinessRules.formatCurrency(genInv.grandTotalPaise, curr),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = YoWarning
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                // Embedded Dynamic Payment UPI QR Code
                BillQrCard(invoice = genInv, config = config)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { viewModel.printGeneratedInvoice(genInv) },
                        colors = ButtonDefaults.buttonColors(containerColor = YoPurple),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1.2f)
                            .height(48.dp)
                    ) {
                        Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Print Bill", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = viewModel::dismissGeneratedBill,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(0.8f)
                            .height(48.dp)
                    ) {
                        Text("Done", fontWeight = FontWeight.Bold)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AssistChip(
                        onClick = {
                            coroutineScope.launch { InvoicePdfGenerator.shareInvoicePdf(context, genInv, config) }
                        },
                        label = { Text("Share PDF") },
                        leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    AssistChip(
                        onClick = { InvoicePdfGenerator.shareWhatsAppText(context, genInv, config) },
                        label = { Text("WhatsApp") },
                        leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
            }
        }
    }
}

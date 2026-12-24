package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.api.models.APIRole
import ai.ciris.api.models.UserDetail
import ai.ciris.api.models.UserSummary
import ai.ciris.api.models.WARole
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.viewmodels.UsersFilter
import ai.ciris.mobile.shared.viewmodels.UsersPagination
import ai.ciris.mobile.shared.viewmodels.UsersScreenState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar

/**
 * Users management screen.
 *
 * Features:
 * - User list with pagination
 * - Search and filters (role, auth type, status)
 * - User details panel
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsersScreen(
    state: UsersScreenState,
    onRefresh: () -> Unit,
    onSearch: (String) -> Unit,
    onFilterChange: (UsersFilter) -> Unit,
    onSelectUser: (String) -> Unit,
    onClearSelection: () -> Unit,
    onNextPage: () -> Unit,
    onPreviousPage: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showFilters by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf(state.filter.search) }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.screen_users")) },
                navigationIcon = {
                    // Suppressed on compact viewports — the global 3-state
                    // overlay button in CIRISApp handles back navigation
                    // there to avoid the prior "back arrow + signet stacked"
                    // bug. Wider viewports (tablet/desktop) keep this arrow.
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testableClickable("btn_users_back") { onNavigateBack() }
                        ) {
                            Icon(CIRISIcons.arrowBack, contentDescription = localizedString("mobile.common_back"))
                        }
                    } else {
                        // Reserve the global signet/back overlay's footprint so the
                        // TopAppBar title doesn't slide underneath it on compact.
                        Spacer(Modifier.width(56.dp))
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showFilters = !showFilters },
                        modifier = Modifier.testableClickable("btn_users_filters") { showFilters = !showFilters }
                    ) {
                        Icon(
                            CIRISIcons.search,
                            contentDescription = localizedString("users_filters"),
                            tint = if (hasActiveFilters(state.filter))
                                MaterialTheme.colorScheme.primary
                            else
                                MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        enabled = !state.isLoading,
                        modifier = Modifier.testableClickable("btn_users_refresh", enabled = !state.isLoading) { onRefresh() }
                    ) {
                        Icon(CIRISIcons.refresh, contentDescription = localizedString("mobile.common_refresh"))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        },
        modifier = modifier
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .testable("state_users_list", usersListState(state))
        ) {
            // Search bar
            SearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                onSearch = { onSearch(searchQuery) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )

            // Filter chips (when expanded)
            if (showFilters) {
                FilterChipsRow(
                    filter = state.filter,
                    onFilterChange = onFilterChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            // Loading indicator
            if (state.isLoading) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().testable("users_loading")
                )
            }

            // Error message
            state.error?.let { error ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .testable("users_error", error),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Text(
                        text = error,
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }

            // Stats row
            if (state.pagination.totalItems > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val total = localizedString("users_count", mapOf("count" to state.pagination.totalItems.toString()))
                    Text(
                        text = total,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testable("stat_users_total", total)
                    )
                    val position = localizedString("users_page_count", mapOf(
                        "page" to state.pagination.page.toString(),
                        "total" to state.pagination.totalPages.toString()
                    ))
                    Text(
                        text = position,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testable("txt_users_page_position", position)
                    )
                }
            }

            // User list
            Box(modifier = Modifier.weight(1f)) {
                if (state.asked && state.users.isEmpty() && !state.isLoading) {
                    // Empty state
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp)
                            .testable("users_empty"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            CIRISIcons.person,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = if (hasActiveFilters(state.filter)) localizedString("users_no_filters")
                            else localizedString("users_no_users"),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
                        state = rememberTestableLazyListState(name = "users_list"),
                        modifier = Modifier.fillMaxSize().testable("users_list"),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(state.users, key = { it.userId }) { user ->
                            UserListItem(
                                user = user,
                                isSelected = state.selectedUser?.userId == user.userId,
                                onClick = { onSelectUser(user.userId) }
                            )
                        }
                    }
                }
            }

            // Pagination controls
            if (state.pagination.totalPages > 1) {
                PaginationControls(
                    pagination = state.pagination,
                    onPrevious = onPreviousPage,
                    onNext = onNextPage,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                )
            }
        }

        // User details bottom sheet
        state.selectedUser?.let { user ->
            ModalBottomSheet(
                onDismissRequest = onClearSelection,
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ) {
                UserDetailsPanel(
                    user = user,
                    isLoading = state.isLoadingDetails,
                    onClose = onClearSelection
                )
            }
        }
    }
}

/**
 * The state the list is in, as CSD-043 names it. A re-read is loading, though the rows held are still drawn. The one
 * error the view model holds is also a failed read of one account, and is drawn over the list either way.
 */
private fun usersListState(state: UsersScreenState): String = when {
    state.isLoading -> "loading"
    state.error != null -> "error"
    !state.asked -> "idle"
    state.users.isEmpty() -> "empty"
    else -> "populated"
}

@Composable
private fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    rememberTextInputDriver("input_users_search", query, onValueChange = onQueryChange)
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(localizedString("users_search_placeholder")) },
        leadingIcon = {
            IconButton(onClick = onSearch, modifier = Modifier.testableWithHandler("btn_users_search_submit") { onSearch() }) {
                Icon(CIRISIcons.search, contentDescription = localizedString("users_search_placeholder"))
            }
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange(""); onSearch() },
                    modifier = Modifier.testableClickable("btn_users_search_clear") { onQueryChange(""); onSearch() }
                ) {
                    Icon(CIRISIcons.clear, contentDescription = localizedString("users_search_clear"))
                }
            }
        },
        singleLine = true,
        modifier = modifier.testable("input_users_search", query),
        // The key's own meaning is named: without it Enter did nothing.
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(
            onSearch = { onSearch() }
        )
    )
}

@Composable
private fun FilterChipsRow(
    filter: UsersFilter,
    onFilterChange: (UsersFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        // API Role filter
        Text(
            text = localizedString("users_api_role"),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = filter.apiRole == null,
                onClick = { onFilterChange(filter.copy(apiRole = null)) },
                label = { Text(localizedString("mobile.common_all")) },
                modifier = Modifier.testableClickable("chip_api_role_all") { onFilterChange(filter.copy(apiRole = null)) }
            )
            APIRole.entries.forEach { role ->
                FilterChip(
                    selected = filter.apiRole == role,
                    onClick = { onFilterChange(filter.copy(apiRole = role)) },
                    label = { Text(role.value) },
                    modifier = Modifier.testableClickable("chip_api_role_${role.value.lowercase()}") { onFilterChange(filter.copy(apiRole = role)) }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Auth type filter
        Text(
            text = localizedString("users_auth_type"),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = filter.authType == null,
                onClick = { onFilterChange(filter.copy(authType = null)) },
                label = { Text(localizedString("mobile.common_all")) },
                modifier = Modifier.testableClickable("chip_auth_type_all") { onFilterChange(filter.copy(authType = null)) }
            )
            listOf("password", "oauth", "api_key").forEach { authType ->
                FilterChip(
                    selected = filter.authType == authType,
                    onClick = { onFilterChange(filter.copy(authType = authType)) },
                    label = { Text(authType.replace("_", " ").replaceFirstChar { it.uppercase() }) },
                    modifier = Modifier.testableClickable("chip_auth_type_$authType") { onFilterChange(filter.copy(authType = authType)) }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Status filter
        Text(
            text = localizedString("users_status"),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = filter.isActive == null,
                onClick = { onFilterChange(filter.copy(isActive = null)) },
                label = { Text(localizedString("mobile.common_all")) },
                modifier = Modifier.testableClickable("chip_status_all") { onFilterChange(filter.copy(isActive = null)) }
            )
            FilterChip(
                selected = filter.isActive == true,
                onClick = { onFilterChange(filter.copy(isActive = true)) },
                label = { Text(localizedString("users_active")) },
                modifier = Modifier.testableClickable("chip_status_active") { onFilterChange(filter.copy(isActive = true)) }
            )
            FilterChip(
                selected = filter.isActive == false,
                onClick = { onFilterChange(filter.copy(isActive = false)) },
                label = { Text(localizedString("users_inactive")) },
                modifier = Modifier.testableClickable("chip_status_inactive") { onFilterChange(filter.copy(isActive = false)) }
            )
        }
    }
}

@Composable
private fun UserListItem(
    user: UserSummary,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testableClickable("item_user_${user.userId}") { onClick() },
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected)
                MaterialTheme.colorScheme.primaryContainer
            else
                MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 4.dp else 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Avatar
            UserAvatar(
                username = user.username,
                photoUrl = user.oauthPicture,
                isActive = user.isActive ?: true
            )

            // User info
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = user.username,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                user.oauthEmail?.let { email ->
                    Text(
                        text = email,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Auth type badge
                    RoleBadge(
                        text = user.authType,
                        color = getAuthTypeColor(user.authType),
                        modifier = Modifier.testableResting("chip_users_user_auth_type.${user.userId}", user.authType.uppercase())
                    )
                    // API Role badge
                    RoleBadge(
                        text = user.apiRole.value,
                        color = getApiRoleColor(user.apiRole),
                        modifier = Modifier.testableResting("chip_users_user_api_role.${user.userId}", user.apiRole.value.uppercase())
                    )
                    // WA Role badge (if present)
                    user.waRole?.let { waRole ->
                        val waRoleText = localizedString("users_wa_role", mapOf("role" to waRole.value))
                        RoleBadge(
                            text = waRoleText,
                            color = getWaRoleColor(waRole),
                            modifier = Modifier.testableResting("chip_users_user_wa_role.${user.userId}", waRoleText.uppercase())
                        )
                    }
                }
            }

            // Status indicator
            Box(
                modifier = Modifier
                    .testableResting("chip_users_user_active.${user.userId}", (user.isActive == true).toString())
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(
                        if (user.isActive == true) SemanticColors.Default.success
                        else SemanticColors.Default.error
                    )
            )
        }
    }
}

@Composable
private fun UserAvatar(
    username: String,
    photoUrl: String?,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(
                if (isActive) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant
            ),
        contentAlignment = Alignment.Center
    ) {
        // TODO: Load photo from URL if available
        Text(
            text = username.take(2).uppercase(),
            style = MaterialTheme.typography.titleMedium,
            color = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun RoleBadge(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(4.dp),
        color = color.copy(alpha = 0.15f)
    ) {
        Text(
            text = text.uppercase(),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun UserDetailsPanel(
    user: UserDetail,
    isLoading: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testable("card_users_details")
            .testable("state_users_detail", if (isLoading) "loading" else "populated")
            .padding(16.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = localizedString("users_details"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            IconButton(
                onClick = onClose,
                modifier = Modifier.testableClickable("btn_user_details_close") { onClose() }
            ) {
                Icon(CIRISIcons.close, contentDescription = localizedString("users_close"))
            }
        }

        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .testable("state_users_detail__loading"),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            Spacer(modifier = Modifier.height(16.dp))

            // User header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                UserAvatar(
                    username = user.username,
                    photoUrl = user.oauthPicture,
                    isActive = user.isActive ?: true,
                    modifier = Modifier.size(64.dp)
                )
                Column {
                    Text(
                        text = user.username,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    user.oauthEmail?.let { email ->
                        Text(
                            text = email,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testable("txt_users_detail_email", email)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Details grid
            DetailRow(tag = "txt_users_detail_id", label = localizedString("users_user_id"), value = user.userId)
            DetailRow(tag = "txt_users_detail_auth_type", label = localizedString("users_auth_type"), value = user.authType)
            DetailRow(tag = "txt_users_detail_api_role", label = localizedString("users_api_role"), value = user.apiRole.value)
            user.waRole?.let {
                DetailRow(tag = "txt_users_detail_wa_role", label = localizedString("users_api_role").replace("API", "WA"), value = it.value)
            }
            user.waId?.let {
                DetailRow(tag = "txt_users_detail_wa_id", label = localizedString("users_api_role").replace("API Role", "WA ID"), value = it)
            }
            DetailRow(tag = "txt_users_detail_status", label = localizedString("users_status"), value = if (user.isActive == true) localizedString("users_active") else localizedString("users_inactive"))
            DetailRow(tag = "txt_users_detail_created", label = localizedString("users_created"), value = formatTimestamp(user.createdAt.toString()))
            user.lastLogin?.let {
                DetailRow(tag = "txt_users_detail_last_login", label = localizedString("users_last_login"), value = formatTimestamp(it.toString()))
            }

            // Permissions
            if (user.permissions.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = localizedString("users_permissions"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    user.permissions.forEach { permission ->
                        Surface(
                            modifier = Modifier.testable("txt_users_detail_permission.$permission", permission),
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = permission,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }

            // Custom permissions
            user.customPermissions?.takeIf { it.isNotEmpty() }?.let { customPerms ->
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = localizedString("users_custom_permissions"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    customPerms.forEach { permission ->
                        Surface(
                            modifier = Modifier.testable("txt_users_detail_custom_permission.$permission", permission),
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Text(
                                text = permission,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }

            // Linked OAuth accounts
            user.linkedOauthAccounts?.takeIf { it.isNotEmpty() }?.let { accounts ->
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = localizedString("users_oauth_accounts"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                accounts.forEach { account ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testable(
                                "txt_users_detail_linked.${account.provider}_${account.externalId}",
                                listOfNotNull(account.provider.uppercase(), account.accountName).joinToString(" ")
                            )
                            .padding(vertical = 4.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = account.provider.uppercase(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            account.accountName?.let { name ->
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
private fun DetailRow(
    tag: String,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testable(tag, value)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun PaginationControls(
    pagination: UsersPagination,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onPrevious,
            enabled = pagination.page > 1,
            modifier = Modifier.testableClickable("btn_users_previous_page", enabled = pagination.page > 1) { onPrevious() }
        ) {
            Icon(CIRISIcons.arrowLeft, contentDescription = localizedString("mobile.common_back"))
        }

        Text(
            text = "${pagination.page} / ${pagination.totalPages}",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        IconButton(
            onClick = onNext,
            enabled = pagination.page < pagination.totalPages,
            modifier = Modifier.testableClickable("btn_users_next_page", enabled = pagination.page < pagination.totalPages) { onNext() }
        ) {
            Icon(CIRISIcons.arrowRight, contentDescription = localizedString("mobile.common_next"))
        }
    }
}

// Helper functions

private fun hasActiveFilters(filter: UsersFilter): Boolean {
    return filter.search.isNotBlank() ||
            filter.authType != null ||
            filter.apiRole != null ||
            filter.waRole != null ||
            filter.isActive != null
}

private fun getAuthTypeColor(authType: String): Color {
    return when (authType) {
        "oauth" -> SemanticColors.Default.info // Blue
        "password" -> SemanticColors.Default.success // Green
        "api_key" -> SemanticColors.Default.warning // Amber
        else -> SemanticColors.Default.inactive // Gray
    }
}

private fun getApiRoleColor(role: APIRole): Color {
    return when (role) {
        APIRole.SYSTEM_ADMIN -> SemanticColors.Default.error // Red
        APIRole.AUTHORITY -> Color(0xFF8B5CF6) // Purple - special role color
        APIRole.ADMIN -> SemanticColors.Default.warning // Amber
        APIRole.OBSERVER -> SemanticColors.Default.success // Green
        APIRole.SERVICE_ACCOUNT -> SemanticColors.Default.inactive // Gray
    }
}

private fun getWaRoleColor(role: WARole): Color {
    return when (role) {
        WARole.ROOT -> SemanticColors.Default.error // Red
        WARole.AUTHORITY -> Color(0xFF8B5CF6) // Purple - special role color
        WARole.OBSERVER -> SemanticColors.Default.success // Green
    }
}

private fun formatTimestamp(timestamp: String): String {
    return try {
        val date = timestamp.substringBefore("T")
        val time = timestamp.substringAfter("T").substringBefore(".").substringBefore("Z")
        "$date $time"
    } catch (e: Exception) {
        timestamp
    }
}

@Composable
private fun FlowRow(
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable () -> Unit
) {
    // Simple implementation using Row with wrap
    // In production, use the FlowRow from Compose Foundation 1.4+
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = horizontalArrangement
    ) {
        content()
    }
}

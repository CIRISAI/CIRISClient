package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ceg.messageTime
import ai.ciris.mobile.shared.ceg.shortKey
import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.api.models.APIRole
import ai.ciris.api.models.UserDetail
import ai.ciris.api.models.UserSummary
import ai.ciris.api.models.WARole
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.primitives.RefreshAction
import ai.ciris.mobile.shared.ui.primitives.StateBlock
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
import ai.ciris.mobile.shared.ui.primitives.OutlinedTextField
import ai.ciris.mobile.shared.ui.primitives.Text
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
    /** The text in the search box was edited, and not yet searched. */
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    onFilterChange: (UsersFilter) -> Unit,
    onSelectUser: (String) -> Unit,
    onClearSelection: () -> Unit,
    onNextPage: () -> Unit,
    onPreviousPage: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showFilters by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.screen_users")) },
                actions = {
                    IconButton(
                        onClick = { showFilters = !showFilters },
                        modifier = Modifier.testableClickable("btn_users_filters") { showFilters = !showFilters }
                    ) {
                        Icon(
                            CIRISIcons.search,
                            contentDescription = localizedString("mobile.users_filters"),
                            tint = if (hasActiveFilters(state.filter))
                                MaterialTheme.colorScheme.primary
                            else
                                MaterialTheme.colorScheme.onSurface
                        )
                    }
                    RefreshAction("btn_users_refresh", reading = state.isLoading, onRefresh = onRefresh, reason = localizedString("mobile.common_loading"))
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
                onQueryChange = { searchQuery = it; onQueryChange(it) },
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

            // Stats row, of an answer that listed accounts
            if (state.users.isNotEmpty()) {
                // It wraps: with large text the two don't fit side by side.
                @OptIn(ExperimentalLayoutApi::class)
                androidx.compose.foundation.layout.FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val total = if (state.pagination.totalItems == 1) localizedString("mobile.users_count_one")
                    else localizedString("mobile.users_count", mapOf("count" to state.pagination.totalItems.toString()))
                    Text(
                        text = total,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 8.dp).testable("stat_users_total", total)
                    )
                    val position = pagePosition(state.pagination)
                    Text(
                        text = position,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testable("txt_users_page_position", position)
                    )
                }
            }

            // User list: what its read came to, and rows of an answer only
            Box(modifier = Modifier.weight(1f)) {
                if (state.failure != null) {
                    ReadFailureBlock(
                        state.failure,
                        tagPrefix = "state_users_list_",
                        refusedTag = "state_users_list__refused",
                        modifier = Modifier.padding(16.dp)
                    )
                } else if (usersListState(state) == "empty") {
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
                            text = if (hasActiveFilters(state.filter)) localizedString("mobile.users_no_filters")
                            else localizedString("mobile.users_no_users"),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else if (state.users.isNotEmpty()) {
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
                                isSelected = state.openedId == user.userId,
                                onClick = { onSelectUser(user.userId) }
                            )
                        }
                    }
                }
            }

            // Pagination controls
            if (state.users.isNotEmpty() && state.pagination.totalPages > 1) {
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

        // User details bottom sheet, from the press of a row on
        if (state.openedId != null) {
            ModalBottomSheet(
                onDismissRequest = onClearSelection,
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ) {
                UserDetailsPanel(
                    user = state.selectedUser,
                    failure = state.detailFailure,
                    onClose = onClearSelection
                )
            }
        }
    }
}

/** The state the list is in, as CSD-043 names it. */
private fun usersListState(state: UsersScreenState): String = when {
    state.isLoading -> "loading"
    state.failure != null -> state.failure.stateWord()
    !state.asked -> "idle"
    state.users.isEmpty() -> "empty"
    else -> "populated"
}

/** The state the sheet is in, as CSD-043 names it: a 404 for one account is an account that is gone. */
private fun usersDetailState(user: UserDetail?, failure: ReadFailure?): String = when {
    user != null -> "populated"
    failure is ReadFailure.NotOnThisNode -> "gone"
    failure != null -> failure.stateWord()
    else -> "loading"
}

@Composable
private fun pagePosition(pagination: UsersPagination): String = localizedString(
    "mobile.users_page_count",
    mapOf("page" to pagination.page.toString(), "total" to pagination.totalPages.toString())
)

/** How an account signs in, in words; one this app does not know stays as the AI assistant sent it. */
@Composable
private fun authTypeWord(authType: String): String = when (authType) {
    "password" -> localizedString("mobile.login_password_label")
    "oauth" -> localizedString("mobile.users_auth_linked")
    "api_key" -> localizedString("mobile.settings_api_key")
    "certificate" -> localizedString("mobile.users_auth_certificate")
    else -> authType
}

/** An API role in words. OBSERVER is the zero state, not a grant (CC 4.1.3): no role. */
@Composable
private fun apiRoleWord(role: APIRole): String = localizedString(
    when (role) {
        APIRole.ADMIN -> "mobile.users_api_role_admin"
        APIRole.AUTHORITY -> "mobile.users_api_role_authority"
        APIRole.SYSTEM_ADMIN -> "mobile.users_api_role_system_admin"
        APIRole.SERVICE_ACCOUNT -> "mobile.users_api_role_service_account"
        APIRole.OBSERVER -> "mobile.users_api_role_none"
    }
)

@Composable
private fun waRoleWord(role: WARole): String = localizedString(
    when (role) {
        WARole.ROOT -> "mobile.users_wa_role_root"
        WARole.AUTHORITY -> "mobile.users_api_role_authority"
        WARole.OBSERVER -> "mobile.users_wa_role_observer"
    }
)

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
        placeholder = { Text(localizedString("mobile.users_search_placeholder")) },
        leadingIcon = {
            IconButton(onClick = onSearch, modifier = Modifier.testableWithHandler("btn_users_search_submit") { onSearch() }) {
                Icon(CIRISIcons.search, contentDescription = localizedString("mobile.users_search_placeholder"))
            }
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange(""); onSearch() },
                    modifier = Modifier.testableClickable("btn_users_search_clear") { onQueryChange(""); onSearch() }
                ) {
                    Icon(CIRISIcons.clear, contentDescription = localizedString("mobile.users_search_clear"))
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
            text = localizedString("mobile.users_api_role"),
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
                modifier = Modifier.testableClickable("opt_users_api_role_filter.all") { onFilterChange(filter.copy(apiRole = null)) }
            )
            APIRole.entries.filter { it != APIRole.OBSERVER }.forEach { role ->
                FilterChip(
                    selected = filter.apiRole == role,
                    onClick = { onFilterChange(filter.copy(apiRole = role)) },
                    label = { Text(apiRoleWord(role)) },
                    modifier = Modifier.testableClickable("opt_users_api_role_filter.${role.value.lowercase()}") { onFilterChange(filter.copy(apiRole = role)) }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Auth type filter
        Text(
            text = localizedString("mobile.users_auth_type"),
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
                modifier = Modifier.testableClickable("opt_users_auth_type_filter.all") { onFilterChange(filter.copy(authType = null)) }
            )
            listOf("password", "oauth", "api_key").forEach { authType ->
                FilterChip(
                    selected = filter.authType == authType,
                    onClick = { onFilterChange(filter.copy(authType = authType)) },
                    label = { Text(authTypeWord(authType)) },
                    modifier = Modifier.testableClickable("opt_users_auth_type_filter.$authType") { onFilterChange(filter.copy(authType = authType)) }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Status filter
        Text(
            text = localizedString("mobile.users_status"),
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
                modifier = Modifier.testableClickable("opt_users_status_filter.all") { onFilterChange(filter.copy(isActive = null)) }
            )
            FilterChip(
                selected = filter.isActive == true,
                onClick = { onFilterChange(filter.copy(isActive = true)) },
                label = { Text(localizedString("mobile.users_active")) },
                modifier = Modifier.testableClickable("opt_users_status_filter.active") { onFilterChange(filter.copy(isActive = true)) }
            )
            FilterChip(
                selected = filter.isActive == false,
                onClick = { onFilterChange(filter.copy(isActive = false)) },
                label = { Text(localizedString("mobile.users_inactive")) },
                modifier = Modifier.testableClickable("opt_users_status_filter.inactive") { onFilterChange(filter.copy(isActive = false)) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
            .testableWithHandler("btn_users_open.${user.userId}") { onClick() }
            .testable("row_users_user.${user.userId}"),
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
            val name = accountName(user.username)
            UserAvatar(name = name, isActive = user.isActive ?: true)

            // User info
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name ?: localizedString("mobile.users_no_name"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testable("txt_users_user_name.${user.userId}", name ?: localizedString("mobile.users_no_name"))
                )
                // Without a name the id is what tells one account from another.
                if (name == null) {
                    val id = shortKey(user.userId)
                    Text(
                        text = id,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testable("txt_users_user_id.${user.userId}", id)
                    )
                }
                // They wrap: three chips in words are wider than a phone.
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Auth type badge
                    val signsInBy = authTypeWord(user.authType)
                    RoleBadge(
                        text = signsInBy,
                        color = getAuthTypeColor(user.authType),
                        modifier = Modifier.testableResting("chip_users_user_auth_type.${user.userId}", signsInBy.uppercase())
                    )
                    // API Role badge (OBSERVER is no role)
                    if (user.apiRole != APIRole.OBSERVER) {
                        val apiRoleText = apiRoleWord(user.apiRole)
                        RoleBadge(
                            text = apiRoleText,
                            color = getApiRoleColor(user.apiRole),
                            modifier = Modifier.testableResting("chip_users_user_api_role.${user.userId}", apiRoleText.uppercase())
                        )
                    }
                    // WA Role badge (if present)
                    user.waRole?.let { waRole ->
                        val waRoleText = localizedString("mobile.users_wa_role", mapOf("role" to waRoleWord(waRole)))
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

/**
 * What an account is called on this page, or null when it has no name. An address is no name: it was one where an older AI
 * assistant had nothing else, and the list shows nobody's (CSD-043).
 */
internal fun accountName(username: String?): String? = username?.trim()?.takeIf { it.isNotEmpty() && '@' !in it }

@Composable
private fun UserAvatar(
    name: String?,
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
        Text(
            text = name?.take(2)?.uppercase() ?: "?",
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
    user: UserDetail?,
    failure: ReadFailure?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testable("card_users_details")
            .testable("state_users_detail", usersDetailState(user, failure))
            .padding(16.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = localizedString("mobile.users_details"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            IconButton(
                onClick = onClose,
                modifier = Modifier.testableClickable("btn_users_details_close") { onClose() }
            ) {
                Icon(CIRISIcons.close, contentDescription = localizedString("mobile.users_close"))
            }
        }

        if (failure != null) {
            UserDetailsFailure(failure)
        } else if (user == null) {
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
                val name = accountName(user.username)
                UserAvatar(
                    name = name,
                    isActive = user.isActive ?: true,
                    modifier = Modifier.size(64.dp)
                )
                Column {
                    Text(
                        text = name ?: localizedString("mobile.users_no_name"),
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
            DetailRow(tag = "txt_users_detail_id", label = localizedString("mobile.users_user_id"), value = user.userId)
            DetailRow(tag = "txt_users_detail_auth_type", label = localizedString("mobile.users_auth_type"), value = authTypeWord(user.authType))
            DetailRow(tag = "txt_users_detail_api_role", label = localizedString("mobile.users_api_role"), value = apiRoleWord(user.apiRole))
            user.waRole?.let {
                DetailRow(tag = "txt_users_detail_wa_role", label = localizedString("mobile.users_wa_role_label"), value = waRoleWord(it))
            }
            user.waId?.let {
                DetailRow(tag = "txt_users_detail_wa_id", label = localizedString("mobile.users_wa_id"), value = it)
            }
            DetailRow(tag = "txt_users_detail_status", label = localizedString("mobile.users_status"), value = if (user.isActive == true) localizedString("mobile.users_active") else localizedString("mobile.users_inactive"))
            DetailRow(tag = "txt_users_detail_created", label = localizedString("mobile.users_created"), value = messageTime(user.createdAt.toString()))
            user.lastLogin?.let {
                DetailRow(tag = "txt_users_detail_last_login", label = localizedString("mobile.users_last_login"), value = messageTime(it.toString()))
            }

            // Permissions
            if (user.permissions.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = localizedString("mobile.users_permissions"),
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
                    text = localizedString("mobile.users_custom_permissions"),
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
                    text = localizedString("mobile.users_oauth_accounts"),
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

/** Why the sheet has no account to show. Not the shared block: a 404 for one account is not a device without the route. */
@Composable
private fun UserDetailsFailure(failure: ReadFailure) {
    val why = (failure as? ReadFailure.Refused)?.textKey ?: (failure as? ReadFailure.Failed)?.because
    val block = failure.listState(
        notOnThisNode = localizedString("mobile.users_gone"),
        failedTitle = localizedString("mobile.state_read_failed"),
        failedBody = localizedString("mobile.state_read_failed_body"),
        said = why?.let { localizedString(it) }.orEmpty()
    )
    when (failure) {
        is ReadFailure.NotOnThisNode -> StateBlock(block, tag = "state_users_detail__gone")
        is ReadFailure.Refused -> StateBlock(block, tag = "state_users_detail__refused")
        is ReadFailure.Failed -> StateBlock(block, tag = "state_users_detail__error")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailRow(
    tag: String,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    // It wraps: a long value goes under its label, and is not squeezed into what that leaves of the line.
    androidx.compose.foundation.layout.FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .testable(tag, value)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 8.dp)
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
    val hasPrevious = pagination.page > 1
    val hasNext = pagination.page < pagination.totalPages
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onPrevious,
            enabled = hasPrevious,
            modifier = Modifier.testableClickable("btn_users_previous_page", enabled = hasPrevious) { onPrevious() }
        ) {
            Icon(CIRISIcons.arrowLeft, contentDescription = localizedString("mobile.common_back"))
        }

        // Which page this is of how many: at an end, also why that arrow is off
        val position = pagePosition(pagination)
        Text(
            text = position,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .then(if (hasPrevious) Modifier else Modifier.testable("btn_users_previous_page__reason", position))
                .then(if (hasNext) Modifier else Modifier.testable("btn_users_next_page__reason", position))
        )

        IconButton(
            onClick = onNext,
            enabled = hasNext,
            modifier = Modifier.testableClickable("btn_users_next_page", enabled = hasNext) { onNext() }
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

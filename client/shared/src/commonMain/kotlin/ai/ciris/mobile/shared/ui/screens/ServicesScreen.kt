package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.ui.primitives.RefreshAction
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import ai.ciris.mobile.shared.utils.DisplayNames
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Services screen for service status management
 * Based on ~/CIRISGUI-Standalone/apps/agui/app/services/page.tsx
 *
 * Features:
 * - Service health overview (healthy/unhealthy counts)
 * - Handler-specific and global services listing
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServicesScreen(
    servicesData: ServicesData,
    isLoading: Boolean,
    expandedServiceIds: Set<String> = emptySet(),
    onToggleServiceExpanded: (String) -> Unit = {},
    onRefresh: () -> Unit,
    onDiagnose: () -> Unit,
    onResetCircuitBreakers: (serviceType: String?) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    // `onDiagnose` and `onResetCircuitBreakers` are still accepted so the
    // caller compiles, and are no longer offered: there is no diagnostics route
    // (the old one re-counted this list) and no breaker-reset route (the old
    // one reported a reset it never made). CSD-016.

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.screen_service_management")) },
                navigationIcon = {
                    // Suppressed on compact viewports — the global 3-state
                    // overlay button in CIRISApp handles back navigation
                    // there to avoid the prior "back arrow + signet stacked"
                    // bug. Wider viewports (tablet/desktop) keep this arrow.
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testableClickable("btn_services_back") { onNavigateBack() }
                        ) {
                            Icon(
                                imageVector = CIRISIcons.arrowBack,
                                contentDescription = localizedString("mobile.common_back")
                            )
                        }
                    } else {
                        // Reserve the global signet/back overlay's footprint so the
                        // TopAppBar title doesn't slide underneath it on compact.
                        Spacer(Modifier.width(56.dp))
                    }
                },
                actions = {
                    RefreshAction("btn_services_refresh", isLoading, onRefresh)
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { paddingValues ->
        if (servicesListState(servicesData, isLoading) == "loading") {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .testable("services_loading")
                    .testable("state_services_list", "loading"),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
                state = rememberTestableLazyListState(name = "services_list"),
                modifier = modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(16.dp)
                    .testable("services_list")
                    .testable("state_services_list", servicesListState(servicesData, isLoading)),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // A failed or absent read is said, and nothing below draws: the
                // overview's zeros and "No Services Found" are claims about a
                // list nobody read (CSD-016, CSD/3 §2.2).
                servicesData.readFailure?.let { failure ->
                    item {
                        ReadFailureBlock(
                            failure = failure,
                            tagPrefix = "services",
                            refusedTag = "state_services_list__refused",
                            notOnThisNode = localizedString("mobile.services_not_on_this_node"),
                        )
                    }
                }

                if (servicesData.hasReading) {
                // Service Health Overview
                item {
                    ServiceHealthOverviewCard(
                        totalServices = servicesData.totalServices,
                        healthyServices = servicesData.healthyServices,
                        unhealthyServices = servicesData.unhealthyServices
                    )
                }

                // Global Services Section
                if (servicesData.globalServices.isNotEmpty()) {
                    item {
                        Text(
                            text = localizedString("mobile.services_global"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    servicesData.globalServices.forEach { (serviceType, providers) ->
                        item {
                            ServiceTypeCard(
                                serviceType = serviceType,
                                providers = providers,
                                scope = "global",
                                expandedServiceIds = expandedServiceIds,
                                onToggleServiceExpanded = onToggleServiceExpanded
                            )
                        }
                    }
                }

                // Handler-Specific Services Section
                if (servicesData.handlerServices.isNotEmpty()) {
                    item {
                        Text(
                            text = localizedString("mobile.services_handler"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    servicesData.handlerServices.forEach { (handler, serviceTypes) ->
                        item {
                            HandlerServicesCard(
                                handler = handler,
                                serviceTypes = serviceTypes,
                                expandedServiceIds = expandedServiceIds,
                                onToggleServiceExpanded = onToggleServiceExpanded
                            )
                        }
                    }
                }

                // Empty state — a successful read that listed nothing.
                if (servicesData.globalServices.isEmpty() && servicesData.handlerServices.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth().testable("services_empty")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = localizedString("mobile.services_no_services"),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
                } // hasReading
            }
        }
    }
}

/**
 * Which state the service list is in (CSD-016). The read is asked as the page opens, so a page that holds neither an answer nor a failure
 * has it out; a press of Refresh is loading too.
 */
private fun servicesListState(data: ServicesData, isLoading: Boolean): String = when {
    isLoading || (!data.hasReading && data.readFailure == null) -> "loading"
    data.readFailure != null -> data.readFailure.stateWord()
    data.globalServices.isEmpty() && data.handlerServices.isEmpty() -> "empty"
    else -> "populated"
}

@Composable
private fun ServiceHealthOverviewCard(
    totalServices: Int,
    healthyServices: Int,
    unhealthyServices: Int,
    modifier: Modifier = Modifier
) {
    val semantic = SemanticColors.Default
    Card(
        modifier = modifier.fillMaxWidth().testable("card_services_overview"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = localizedString("mobile.services_health"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                // Total Services
                HealthMetricItem(
                    label = localizedString("mobile.common_all"),
                    value = totalServices.toString(),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.testable("stat_services_total", totalServices.toString())
                )

                // Healthy Services
                HealthMetricItem(
                    label = localizedString("mobile.services_healthy"),
                    value = healthyServices.toString(),
                    color = semantic.success,
                    modifier = Modifier.testable("stat_services_healthy", healthyServices.toString())
                )

                // Unhealthy Services
                HealthMetricItem(
                    label = localizedString("mobile.services_unhealthy"),
                    value = unhealthyServices.toString(),
                    color = if (unhealthyServices > 0) semantic.error else semantic.success,
                    modifier = Modifier.testable("stat_services_unhealthy", unhealthyServices.toString())
                )
            }
        }
    }
}

@Composable
private fun HealthMetricItem(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
        )
    }
}

/**
 * What a group of services is called: the type the AI assistant sent, in the person's words. One it could not place
 * (`unknown`) is said to be that, and one this app has no word for is drawn as sent (CSD-016).
 */
@Composable
private fun serviceTypeTitle(type: String): String = when (type.lowercase()) {
    "graph" -> localizedString("mobile.services_type_graph")
    "infrastructure" -> localizedString("mobile.services_type_infrastructure")
    "governance" -> localizedString("mobile.nav_governance")
    "runtime" -> localizedString("nav.surface.runtime")
    "tool" -> localizedString("nav.surface.tools")
    "adapter" -> localizedString("nav.surface.adapters")
    "unknown" -> localizedString("mobile.services_type_unknown")
    else -> type
}

@Composable
private fun ServiceTypeCard(
    serviceType: String,
    providers: List<ServiceProvider>,
    scope: String,
    expandedServiceIds: Set<String>,
    onToggleServiceExpanded: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val typeTitle = serviceTypeTitle(serviceType)
    Card(modifier = modifier.fillMaxWidth().testable("card_services_group.$serviceType", typeTitle)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = typeTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = localizedString("mobile.services_count", "n", providers.size.toString()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testable("stat_services_providers.$serviceType", providers.size.toString())
                )
            }

            providers.forEachIndexed { index, provider ->
                // Use index to ensure unique serviceId even when display names collide
                val serviceId = "${serviceType}_${provider.name}_${index}"
                ServiceProviderRow(
                    serviceId = serviceId,
                    provider = provider,
                    isExpanded = serviceId in expandedServiceIds,
                    onToggleExpand = { onToggleServiceExpanded(serviceId) }
                )
            }
        }
    }
}

@Composable
private fun ServiceProviderRow(
    serviceId: String,
    provider: ServiceProvider,
    isExpanded: Boolean = false,
    onToggleExpand: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val rotationAngle by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        label = "chevron_rotation"
    )

    val semantic = SemanticColors.Default
    // From `healthy`, the one health fact the wire carries.
    val statusColor = when (provider.healthy) {
        true -> semantic.success
        false -> semantic.error
        null -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusText = when (provider.healthy) {
        true -> localizedString("mobile.services_healthy")
        false -> localizedString("mobile.services_unhealthy")
        null -> NOT_READ
    }

    val serviceName = DisplayNames.humanizeServiceName(provider.name)
    Column(modifier = modifier.fillMaxWidth().testable("row_services_service.$serviceId", serviceName)) {
        // Header row (clickable to expand)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testableClickable("btn_services_toggle.$serviceId") { onToggleExpand() }
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                // Health dot
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )

                // Human-friendly service name
                Text(
                    text = serviceName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Human-friendly status badge
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = statusColor.copy(alpha = 0.2f),
                    modifier = Modifier.testableResting("chip_services_health.$serviceId", statusText)
                ) {
                    Text(
                        text = statusText,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor
                    )
                }

                // Expand chevron
                Icon(
                    imageVector = CIRISIcons.arrowDown,
                    contentDescription = localizedString(if (isExpanded) "mobile.common_collapse" else "mobile.common_expand"),
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(rotationAngle),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Expandable details section
        AnimatedVisibility(
            visible = isExpanded,
            enter = expandVertically(),
            exit = shrinkVertically()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Priority, strategy, capabilities and breaker state are not on `GET /v1/system/services` (CIRISAgent#1208).
                Text(
                    text = localizedString("mobile.services_details_not_reported"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testable("services_details_not_reported"),
                )
            }
        }
    }
}

@Composable
private fun HandlerServicesCard(
    handler: String,
    serviceTypes: Map<String, List<ServiceProvider>>,
    expandedServiceIds: Set<String>,
    onToggleServiceExpanded: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = localizedString("mobile.services_handler_label", "handler", handler),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            serviceTypes.forEach { (serviceType, providers) ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = serviceTypeTitle(serviceType),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    providers.forEachIndexed { index, provider ->
                        // Use index to ensure unique serviceId even when display names collide
                        val serviceId = "${handler}_${serviceType}_${provider.name}_${index}"
                        ServiceProviderRow(
                            serviceId = serviceId,
                            provider = provider,
                            isExpanded = serviceId in expandedServiceIds,
                            onToggleExpand = { onToggleServiceExpanded(serviceId) }
                        )
                    }
                }

                if (serviceType != serviceTypes.keys.last()) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                }
            }
        }
    }
}

// Data classes

/**
 * Complete services data model
 */
data class ServicesData(
    val totalServices: Int = 0,
    val healthyServices: Int = 0,
    val unhealthyServices: Int = 0,
    val globalServices: Map<String, List<ServiceProvider>> = emptyMap(),
    val handlerServices: Map<String, Map<String, List<ServiceProvider>>> = emptyMap(),
    /** True only when the fields above came from a successful read. */
    val hasReading: Boolean = false,
    /** Why the last read produced no reading; null after a success. */
    val readFailure: ReadFailure? = null,
)

/** One service, as the answer gives it: [healthy] is null when the host did not send it (CSD-016). */
data class ServiceProvider(
    val name: String,
    val healthy: Boolean? = null,
)

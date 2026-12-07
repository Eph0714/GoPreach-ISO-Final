package com.emfitsolutions.gopreach.ui.components

import androidx.compose.material.icons.rounded.HowToReg
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.SupervisorAccount
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.runtime.mutableStateMapOf
import com.emfitsolutions.gopreach.shared.resources.Res
import com.emfitsolutions.gopreach.shared.resources.app_name
import com.emfitsolutions.gopreach.shared.resources.home_dashboard_header
import com.emfitsolutions.gopreach.shared.resources.home_nav_calendar
import com.emfitsolutions.gopreach.shared.resources.home_tile_find_location_title
import com.emfitsolutions.gopreach.shared.resources.home_tile_weather_title
import com.emfitsolutions.gopreach.shared.resources.home_tile_meeting_cart_assignment_title
import com.emfitsolutions.gopreach.shared.resources.side_account_management
import com.emfitsolutions.gopreach.shared.resources.side_account_settings
import com.emfitsolutions.gopreach.shared.resources.side_admins
import com.emfitsolutions.gopreach.shared.resources.side_announcements
import com.emfitsolutions.gopreach.shared.resources.side_appearance_app_logo
import com.emfitsolutions.gopreach.shared.resources.side_backup_restore
import com.emfitsolutions.gopreach.shared.resources.side_congregations_groups
import com.emfitsolutions.gopreach.shared.resources.side_contact_record
import com.emfitsolutions.gopreach.shared.resources.side_credit_hour_categories
import com.emfitsolutions.gopreach.shared.resources.side_elders
import com.emfitsolutions.gopreach.shared.resources.side_forward_requests
import com.emfitsolutions.gopreach.shared.resources.side_group_chat_setting
import com.emfitsolutions.gopreach.shared.resources.side_groups
import com.emfitsolutions.gopreach.shared.resources.side_householder_visit_history
import com.emfitsolutions.gopreach.shared.resources.side_interested_records_scoped
import com.emfitsolutions.gopreach.shared.resources.side_ministerial_servant
import com.emfitsolutions.gopreach.shared.resources.side_ministry_report_app
import com.emfitsolutions.gopreach.shared.resources.side_publisher
import com.emfitsolutions.gopreach.shared.resources.side_publisher_assignment
import com.emfitsolutions.gopreach.shared.resources.side_section_control_panel
import com.emfitsolutions.gopreach.shared.resources.side_section_enrollment
import com.emfitsolutions.gopreach.shared.resources.side_section_reports
import com.emfitsolutions.gopreach.shared.resources.side_share_location_settings
import com.emfitsolutions.gopreach.shared.resources.side_sign_out
import com.emfitsolutions.gopreach.shared.resources.side_territory_assignments
import com.emfitsolutions.gopreach.shared.resources.side_territory_map
import com.emfitsolutions.gopreach.shared.resources.side_theme_color_settings
import com.emfitsolutions.gopreach.shared.resources.side_user_logs
import com.emfitsolutions.gopreach.shared.resources.side_user_management
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Assignment
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.AssignmentInd
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.LaunchedEffect
import com.emfitsolutions.gopreach.ui.navigation.Destinations

/** One leaf item in the Side Panel's treeview (spec §2). */
data class SideItem(val label: String, val icon: ImageVector, val route: String)

/** One collapsible group (spec §2: "Side Panel Treeview" — Enrollment / Control
 * Panel / Other modules), built from whichever [items] the caller already
 * decided this session is authorized to see — this composable does no
 * permission checks of its own, matching the rest of the app's "gating
 * decisions live with the caller, not the widget" convention. */
private data class SideSection(val title: String, val items: List<SideItem>)

/**
 * The Side Panel content (spec §1-§2) — a role-filtered, collapsible-section
 * navigation drawer. [activeRoute] highlights the current destination (spec
 * §1: "Highlight the active menu"); every list here is pre-filtered by the
 * caller (see AdminHomeScreen) using the exact same booleans that already
 * gate the dashboard's own tile grid, so the drawer can never offer a route
 * the grid itself wouldn't — one source of truth for "what can this session
 * navigate to," not two that could drift apart.
 */
@Composable
fun GoPreachSidePanelContent(
    activeRoute: String?,
    /** What the consolidated roles of this session may open (see [AdminCapabilities]); the panel does no permission checks of its own. */
    caps: AdminCapabilities,
    onSwitchToPublisher: (() -> Unit)?,
    onNavigate: (String) -> Unit,
    onSignOut: () -> Unit,
    /** Reports every module this session may open, so Quick Access can resolve (and permission-check) cards copied from here. */
    onItemsAvailable: (List<SideItem>) -> Unit = {},
    /** Long-press-and-drag a module toward Quick Access; null disables dragging. */
    dragState: com.emfitsolutions.gopreach.ui.screens.home.QuickAccessDragState? = null,
    onDragStarted: () -> Unit = {},
    /** The signed-in user, shown compactly at the top of the panel (nothing sensitive: name, active role, scope, picture). */
    userName: String = "",
    roleLabel: String = "",
    scopeLabel: String = "",
    profileImageUrl: String? = null,
) {
    val availableItems = adminSideItems(caps)
    LaunchedEffect(availableItems.map { it.route }) { onItemsAvailable(availableItems) }

    // The same design system for every role: the modules this session is authorized to see (decided above, unchanged) are shown under
    // CONTROL PANEL / INPUT / RECORD / REPORTS / MANAGEMENT / SETTINGS / TOOLS - a group a role has no modules in is simply not shown.
    // Every group starts COLLAPSED and each is toggled on its own; nothing here expands one group because another was opened or because
    // a module was visited.
    val grouped = NavGroup.entries.mapNotNull { group ->
        availableItems.filter { navGroupOf(it.route) == group }.map { it.withStandardIcon() }.takeIf { it.isNotEmpty() }?.let { group to it }
    }
    val expanded = remember { mutableStateMapOf<NavGroup, Boolean>() }

    ModalDrawerSheet {
        NavProfileHeader(
            appName = stringResource(Res.string.app_name),
            userName = userName,
            roleLabel = roleLabel,
            scopeLabel = scopeLabel,
            profileImageUrl = profileImageUrl,
        )
        HorizontalDivider()
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(grouped, key = { it.first }) { (group, groupItems) ->
                NavGroupSection(
                    group = group,
                    expanded = expanded[group] == true,
                    containsActive = groupItems.any { it.route == activeRoute },
                    itemCount = groupItems.size,
                    onToggle = { expanded[group] = expanded[group] != true },
                ) {
                    groupItems.forEach { item -> SideDrawerItem(item, group, activeRoute, onNavigate, dragState, onDragStarted) }
                }
            }
        }
        // Footer: secondary actions, kept apart from the navigation groups; Sign out is visually distinct so it is not tapped by accident.
        HorizontalDivider()
        Column(Modifier.padding(vertical = 4.dp)) {
            FooterRow(Icons.Rounded.Settings, "Settings", selected = activeRoute == Destinations.SETTINGS || activeRoute == Destinations.ACCOUNT_SETTINGS) { onNavigate(Destinations.SETTINGS) }
            if (onSwitchToPublisher != null) FooterRow(Icons.Rounded.SwapHoriz, stringResource(Res.string.side_ministry_report_app), selected = false, onClick = onSwitchToPublisher)
            FooterRow(Icons.AutoMirrored.Rounded.Logout, stringResource(Res.string.side_sign_out), selected = false, danger = true, onClick = onSignOut)
        }
    }
}

/**
 * Where a module is shown. This is only a display decision - authorization is made by the caller's own booleans before an item ever reaches
 * the panel, and the route is never changed. A module not listed here falls under TOOLS so every item always belongs to a group.
 */
internal fun navGroupOf(route: String): NavGroup = when (route) {
    Destinations.DASHBOARD_REPORTS -> NavGroup.CONTROL_PANEL

    Destinations.MANUAL_FIELD_SERVICE, Destinations.MEETING_ATTENDANCE, Destinations.MEETING_ASSIGNMENTS, Destinations.PUBLISHER_ASSIGNMENT -> NavGroup.INPUT

    Destinations.SCOPED_INTERESTED_RECORDS, Destinations.HOUSEHOLDER_VISIT_HISTORY, Destinations.FORWARD_REQUESTS, Destinations.DELETED_RECORDS,
    Destinations.CONTACT_RECORD, Destinations.USER_LOGS, Destinations.CIRCUIT_CONGREGATIONS,
    Destinations.circuitPublishers(), Destinations.circuitLeaders() -> NavGroup.RECORD

    Destinations.FIELD_SERVICE_REPORT, Destinations.CIRCUIT_FS_REPORTS, Destinations.CIRCUIT_REPORTS_INBOX, Destinations.CIRCUIT_REPORT,
    Destinations.RECEIVED_REPORTS, Destinations.MONTHLY_SNAPSHOTS, Destinations.EDIT_REQUESTS, Destinations.RECEIVED_SNAPSHOTS, Destinations.SENT_REPORTS, Destinations.RECEIVED_ATTENDANCE, Destinations.ADMIN_COMPARATIVE,
    Destinations.REPORT_SUBMISSION, Destinations.COMPARATIVE_REPORT, Destinations.CONGREGATION_COMPARATIVE -> NavGroup.REPORTS

    Destinations.MANAGE_CONGREGATIONS, Destinations.MANAGE_ADMINS, Destinations.MANAGE_ELDERS, Destinations.MANAGE_MINISTERIAL_SERVANTS,
    Destinations.MANAGE_GROUPS, Destinations.MANAGE_PUBLISHERS, Destinations.MANAGE_TERRITORY_ASSIGNMENTS, Destinations.ACCOUNT_MANAGEMENT, Destinations.GROUP_HOUSEHOLDER_RECORDS,
    Destinations.MANAGE_USERS, Destinations.ADMIN_CO_FILES, Destinations.CIRCUIT_MANAGEMENT, Destinations.MANAGE_CIRCUIT_CODES, Destinations.MANAGE_CIRCUIT_OVERSEERS,
    Destinations.CIRCUIT_ASSIGNMENT, Destinations.CO_CONGREGATIONS, Destinations.CO_ENROLL_CONGREGATION -> NavGroup.MANAGEMENT

    Destinations.ADMIN_DEVICES, Destinations.ADMIN_SECURITY_LOG -> NavGroup.MANAGEMENT

    Destinations.CONTROL_PANEL, Destinations.THEME_COLOR_SETTINGS, Destinations.SESSION_TIMEOUT_SETTING, Destinations.CREDIT_HOUR_CATEGORIES, Destinations.SECURITY -> NavGroup.SETTINGS

    else -> NavGroup.TOOLS
}

/** One consistent, function-based icon per module: the duplicates and look-alikes of the old drawer are replaced; the destination is untouched. */
internal fun SideItem.withStandardIcon(): SideItem {
    val icon = when (route) {
        Destinations.MANAGE_ELDERS -> Icons.Rounded.SupervisorAccount
        Destinations.MANAGE_MINISTERIAL_SERVANTS -> Icons.Rounded.Badge
        Destinations.circuitLeaders() -> Icons.Rounded.SupervisorAccount
        Destinations.CIRCUIT_ASSIGNMENT -> Icons.Rounded.AltRoute
        Destinations.MANAGE_CIRCUIT_CODES -> Icons.Rounded.VpnKey
        Destinations.CREDIT_HOUR_CATEGORIES -> Icons.Rounded.Category
        Destinations.ACCOUNT_MANAGEMENT -> Icons.Rounded.Key
        Destinations.CONGREGATION_COMPARATIVE, Destinations.COMPARATIVE_REPORT, Destinations.ADMIN_COMPARATIVE -> Icons.Rounded.CompareArrows
        Destinations.CIRCUIT_REPORTS_INBOX, Destinations.RECEIVED_REPORTS -> Icons.Rounded.Inbox
        Destinations.MEETING_ATTENDANCE -> Icons.Rounded.HowToReg
        else -> this.icon
    }
    return if (icon === this.icon) this else copy(icon = icon)
}

@Composable
private fun FooterRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, selected: Boolean, danger: Boolean = false, onClick: () -> Unit) {
    val tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 1.dp)
            .heightIn(min = 46.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** One side-panel entry. Tap navigates; long-press-and-drag lifts it toward the Quick Access grid (the drawer closes so the
 * grid is visible, and the finger keeps driving [dragState] in window coordinates until release). */
@Composable
private fun SideDrawerItem(
    item: SideItem,
    group: NavGroup,
    activeRoute: String?,
    onNavigate: (String) -> Unit,
    dragState: com.emfitsolutions.gopreach.ui.screens.home.QuickAccessDragState?,
    onDragStarted: () -> Unit,
) {
    var coords by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    var lifted by remember { mutableStateOf(false) }
    val scale by androidx.compose.animation.core.animateFloatAsState(if (lifted) 1.06f else 1f, androidx.compose.animation.core.tween(140), label = "sideLift")
    var modifier = Modifier
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .onGloballyPositioned { coords = it }
    if (dragState != null) {
        modifier = modifier.pointerInput(item.route) {
            detectDragGesturesAfterLongPress(
                onDragStart = { offset ->
                    lifted = true
                    dragState.item = item
                    coords?.let { dragState.rootPos = it.localToRoot(offset) }
                    onDragStarted()
                },
                onDrag = { change, _ ->
                    change.consume()
                    coords?.let { dragState.rootPos = it.localToRoot(change.position) }
                },
                onDragEnd = {
                    lifted = false
                    dragState.item?.let { dragState.onDrop?.invoke(it, dragState.rootPos) }
                    dragState.item = null
                },
                onDragCancel = {
                    lifted = false
                    dragState.item = null
                },
            )
        }
    }
    NavMenuRow(
        icon = item.icon,
        label = item.label,
        group = group,
        selected = activeRoute == item.route,
        onClick = { onNavigate(item.route) },
        modifier = modifier,
    )
}

/**
 * Every module the consolidated roles in [caps] may open, as one flat list in which a route appears once even when several roles grant it.
 * [includeTabModules] adds the modules the Admin Main Form reaches through its tab strip (Publishers, Field Service, Attendance, Territory Map):
 * the unified Publisher Main Form has no tab strip, so it asks for them here.
 */
@Composable
fun adminSideItems(caps: AdminCapabilities, includeTabModules: Boolean = false): List<SideItem> = with(caps) {
    // "Admin Dashboard Menu Reorganization" spec — the drawer's existing
    // collapsible-section treeview (this composable already had exactly
    // that shape) regrouped into ENROLLMENT / REPORTS / CONTROL PANEL, in
    // that exact order (spec §1/§26-28), instead of the old Enrollment/
    // Control Panel/"Other" split. Every item keeps the *exact same* gating
    // boolean it already had — this only moves *where* an already-authorized
    // item is displayed, never who is authorized to see it (spec §34: "Do
    // not hard-code access based on menu location").
    val sections = buildList {
        // ENROLLMENT — "Everything related to enrolling and managing users,
        // publishers, congregation personnel, congregation records, and
        // organizational enrollment" (spec §2/final requirement). Territory
        // Map/Meeting & Cart Assignment/Announcements moved out to CONTROL
        // PANEL below — spec §4/§9/§36 explicitly list all three there, not
        // here.
        val enrollmentItems = buildList {
            if (canManageCongregationsAndAdmins) add(SideItem(stringResource(Res.string.side_congregations_groups), Icons.Rounded.AccountBalance, Destinations.MANAGE_CONGREGATIONS))
            if (canManageCongregationsAndAdmins) add(SideItem(stringResource(Res.string.side_admins), Icons.Rounded.AdminPanelSettings, Destinations.MANAGE_ADMINS))
            // "Consolidate Elder, Coordinator Elder, Service Overseer and
            // Secretary Enrollment" — one "Elders" item (spec §1/§43)
            // replaces the separate Coordinator Elder/Service Overseer/
            // Regular Elder items this drawer used to show; gated the same
            // way Coordinator Elder enrollment itself always was
            // ([canEnrollRegularElderOrPublisher] already implies
            // [canEnrollCoordinatorElder]/[canEnrollServiceOverseer] — see
            // AdminHomeScreen's own derivation of all three).
            if (canEnrollRegularElderOrPublisher) add(SideItem(stringResource(Res.string.side_elders), Icons.Rounded.PersonAdd, Destinations.MANAGE_ELDERS))
            if (canEnrollMinisterialServant) add(SideItem(stringResource(Res.string.side_ministerial_servant), Icons.Rounded.PersonAdd, Destinations.MANAGE_MINISTERIAL_SERVANTS))
            if (canManageGroups) add(SideItem(stringResource(Res.string.side_groups), Icons.Rounded.Groups, Destinations.MANAGE_GROUPS))
            if (canManageCircuits) {
                add(SideItem("Circuit Overseer Management", Icons.Rounded.Groups, Destinations.CIRCUIT_MANAGEMENT))
                add(SideItem("Circuit Codes", Icons.Rounded.Tune, Destinations.MANAGE_CIRCUIT_CODES))
                // Circuit Overseer Accounts is reached from Account Management.
                add(SideItem("Circuit Assignment", Icons.Rounded.Assignment, Destinations.CIRCUIT_ASSIGNMENT))
            }
            if (canManageTerritoryAssignments) add(SideItem(stringResource(Res.string.side_territory_assignments), Icons.Rounded.Assignment, Destinations.MANAGE_TERRITORY_ASSIGNMENTS))
            // Routes to the Manage Publishers *list* screen (which has its own
            // onAddNew FAB into ENROLL_PUBLISHER), matching every other entry
            // in this section (Congregations/Admins/Coordinator Elder/Regular
            // Elder all go to their list screen too) — this used to jump
            // straight to enrollment instead, which meant Admin/Coordinator
            // Elder had no way to reach the Publisher list/edit screen at all
            // once the old tile grid (their only other route to it) was
            // hidden for them.
        }
        if (enrollmentItems.isNotEmpty()) add(SideSection(stringResource(Res.string.side_section_enrollment), enrollmentItems))

        // REPORTS — "Everything related to reporting, report submission,
        // report management, report history, statistics, preaching records,
        // and report exports" (spec §3/final requirement). House Holder
        // Visit History and Preaching Time Records land here per spec §14/
        // §15/§36 explicitly; Interested Records/Forward Requests join them
        // as the same underlying-record review/approval domain (spec §3's
        // own "Report Approval/Unlocking" example already treats a review
        // queue as a Reports-shaped action, not Enrollment or Control Panel).
        val reportsItems = buildList {
            // "Elder Dashboard Consistent with Admin/Super-Admin Dashboard"
            // spec — these two used to be reachable only via the old tile-grid
            // Main Form body, which is now hidden for every admin-track role
            // (Super-Admin/Admin already, Coordinator/Regular Elder as of this
            // change too, see AdminHomeScreen). Every session reaching this
            // drawer already has an admin-track role, so no extra gating
            // boolean is needed here — this restores the same reach the tile
            // grid used to give everyone, rather than stranding whoever's
            // tile grid gets hidden next.
            if (isCircuitOverseer) {
                add(SideItem("Congregations", Icons.Rounded.AccountBalance, Destinations.CIRCUIT_CONGREGATIONS))
                add(SideItem("Congregation Management", Icons.Rounded.AdminPanelSettings, Destinations.CO_CONGREGATIONS))
                add(SideItem("Announcements", Icons.Rounded.Campaign, Destinations.CO_ANNOUNCEMENTS))
                add(SideItem("Publishers", Icons.Rounded.People, Destinations.circuitPublishers()))
                add(SideItem("Elders", Icons.Rounded.PersonAdd, Destinations.circuitLeaders(kind = "elders")))
                add(SideItem("Ministerial Servants", Icons.Rounded.PersonAdd, Destinations.circuitLeaders(kind = "servants")))
                add(SideItem("Report Submission", Icons.Rounded.Assessment, Destinations.REPORT_SUBMISSION))
            }
            // The Circuit Overseer's dashboard is their Main Form (and the Circuit Dashboard above) — the general Dashboard is not offered to them.
            if (!isCircuitOverseer) add(SideItem(stringResource(Res.string.home_dashboard_header), Icons.Rounded.BarChart, Destinations.DASHBOARD_REPORTS))
            // The Circuit Overseer reaches the Field Service Report through Received Reports (above), not as a separate module.
            if (canViewSentReports && !isCircuitOverseer) add(SideItem("My Submitted Reports", Icons.Rounded.Inbox, Destinations.SENT_REPORTS))
            if (canViewSentReports && !isCircuitOverseer) add(SideItem("Comparative Report", Icons.Rounded.Assessment, Destinations.ADMIN_COMPARATIVE))
            // FS Group Report Edit Requests: an FS Group officer (own group) and the congregation-wide roles (the whole congregation).
            if (canOpenEditRequests) add(SideItem("FS Group Report Edit Requests", Icons.Rounded.History, Destinations.EDIT_REQUESTS))
            // Account Management for an FS Group officer who is not a congregation-wide manager: the plain publishers of their own group.
            if (isGroupOfficer && !canManageAccountCredentials && !isCircuitOverseer) add(SideItem(stringResource(Res.string.side_account_management), Icons.Rounded.Key, Destinations.ACCOUNT_MANAGEMENT))
            // Monthly Report Snapshots: an FS Group officer's own group, or the whole congregation for the Admin / Coordinator Elder / Service Overseer / Secretary.
            if (canOpenSnapshots) add(SideItem("Saved Field Service Records", Icons.Rounded.History, Destinations.MONTHLY_SNAPSHOTS))
            // Publisher Assignment for an FS Group officer who is not a congregation-wide manager: the same module, limited to their own group.
            if (isGroupOfficer && !canManageHouseholderAssignment && !isCircuitOverseer) add(SideItem(stringResource(Res.string.side_publisher_assignment), Icons.Rounded.AssignmentInd, Destinations.PUBLISHER_ASSIGNMENT))
            // Householder Records: an FS Group officer (their own group) and a congregation-wide role (the whole congregation); both also see their own.
            if ((isGroupOfficer || canReadAllSnapshots) && !isCircuitOverseer) add(SideItem("Householder Records", Icons.Rounded.Groups, Destinations.GROUP_HOUSEHOLDER_RECORDS))
            if (canViewDeletedRecords) add(SideItem("Deleted Records", Icons.Rounded.RestoreFromTrash, Destinations.DELETED_RECORDS))
            // "Consolidate 'Forward Request' Modules for Super Admin" — one
            // entry only. For Super-Admin, GoPreachNavGraph passes
            // isSuperAdmin = true into this same destination, which then
            // shows every status across all congregations plus edit/delete
            // (see ForwardRequestsScreen's own doc comment) instead of a
            // second, separate drawer item/screen.
            if (canViewForwardRequests) {
                add(SideItem(stringResource(Res.string.side_forward_requests), Icons.Rounded.SwapHoriz, Destinations.FORWARD_REQUESTS))
            }
            // "Add a New Module: House Holder Assignment" — Super-Admin/
            // Admin/Service Overseer only (see AdminHomeScreen's own
            // derivation of this flag for the exact access set).
            if (canManageHouseholderAssignment) {
                add(SideItem(stringResource(Res.string.side_publisher_assignment), Icons.Rounded.AssignmentInd, Destinations.PUBLISHER_ASSIGNMENT))
                add(SideItem("Searching & Study Comparison", Icons.Rounded.BarChart, Destinations.COMPARATIVE_REPORT))
            }
            // The Circuit Overseer reaches House Holder Records from the Quick Access tiles of the Main Form instead.
            if (canViewInterestedPeopleScope && !isCircuitOverseer) add(SideItem(stringResource(Res.string.side_interested_records_scoped), Icons.Rounded.Groups, Destinations.SCOPED_INTERESTED_RECORDS))
            // "The super admin can see all congregation Search[ing]/Bible
            // Study/Return Visit record[s]... Add, Edit, [and permanently]
            // Delete the record" — Super-Admin only, unlike every other
            // Searching/Return Visit/Bible Study entry point in this app
            // (Publisher context, own records only).
            // "House Holder Visit History" — Super-Admin only in this
            // drawer; a Publisher reaches the same screen via their own Main
            // Form tile instead (see PublisherHomeScreen).
            if (isSuperAdmin) add(SideItem(stringResource(Res.string.side_householder_visit_history), Icons.AutoMirrored.Rounded.ListAlt, Destinations.HOUSEHOLDER_VISIT_HISTORY))
        }
        if (reportsItems.isNotEmpty()) add(SideSection(stringResource(Res.string.side_section_reports), reportsItems))

        // CONTROL PANEL — "Everything related to system settings,
        // configuration, assignments, communication controls, logs,
        // administrative controls, and Theme Color Settings" (spec §4/final
        // requirement).
        val controlPanelItems = buildList {
            if (isSuperAdmin) add(SideItem(stringResource(Res.string.side_backup_restore), Icons.Rounded.Backup, Destinations.BACKUP_RESTORE))
            if (canAccessControlPanel) add(SideItem(stringResource(Res.string.side_appearance_app_logo), Icons.Rounded.Tune, Destinations.CONTROL_PANEL))
            // Circuit Overseer: no Group Chat, Calendar, Share Location or Find Location.
            if (!isCircuitOverseer) add(SideItem(stringResource(Res.string.side_group_chat_setting), Icons.AutoMirrored.Rounded.Chat, Destinations.GROUP_CHAT_SETTING))
            if (canManageAnnouncements) add(SideItem(stringResource(Res.string.side_announcements), Icons.Rounded.Campaign, Destinations.MANAGE_ANNOUNCEMENTS))
            if (!isCircuitOverseer) add(SideItem(stringResource(Res.string.home_nav_calendar), Icons.Rounded.CalendarMonth, Destinations.CALENDAR))
            if (canEditMeetingAssignments) add(SideItem(stringResource(Res.string.home_tile_meeting_cart_assignment_title), Icons.Rounded.Event, Destinations.MEETING_ASSIGNMENTS))
            if (canManageTerritories && (isCircuitOverseer || simpleMenu)) add(SideItem(stringResource(Res.string.side_territory_map), Icons.Rounded.Map, Destinations.MANAGE_TERRITORIES_BASE))
            if (!isCircuitOverseer) add(SideItem(stringResource(Res.string.side_share_location_settings), Icons.Rounded.LocationOn, Destinations.SHARE_LOCATION))
            add(SideItem(stringResource(Res.string.home_tile_weather_title), Icons.Rounded.WbSunny, Destinations.WEATHER))
            add(SideItem("Offline Maps", Icons.Rounded.Map, Destinations.OFFLINE_MAPS))
            add(SideItem("Voice Notes & Minutes", Icons.Rounded.Mic, Destinations.VOICE_NOTES))
            if (canViewUserLogs) add(SideItem(stringResource(Res.string.side_user_logs), Icons.Rounded.History, Destinations.USER_LOGS))
            if (canMonitorDevices) add(SideItem("Device & Session Management", Icons.Rounded.Security, Destinations.ADMIN_DEVICES))
            if (canViewSecurityLog) add(SideItem("Security Audit Logs", Icons.Rounded.Security, Destinations.ADMIN_SECURITY_LOG))
            // Every account has its own security settings: two-factor sign-in, its devices and its trusted devices.
            add(SideItem("Security & Device Management", Icons.Rounded.Security, Destinations.SECURITY))
            if (canViewContactRecord) add(SideItem(stringResource(Res.string.side_contact_record), Icons.Rounded.Contacts, Destinations.CONTACT_RECORD))
            // "Theme Color Settings — Simplified User Experience" (spec §16/
            // §24) — a per-device preference every signed-in role already
            // had (via the profile menu's Settings screen); shown here
            // unconditionally, same as Account Settings at the bottom of
            // this drawer, not gated by [canAccessControlPanel] — being
            // listed under Control Panel doesn't narrow who could already
            // reach it (spec §34).
            add(SideItem(stringResource(Res.string.side_theme_color_settings), Icons.Rounded.Palette, Destinations.THEME_COLOR_SETTINGS))
            if (canManageSessionTimeout) add(SideItem("Session Timeout Setting", Icons.Rounded.Timer, Destinations.SESSION_TIMEOUT_SETTING))
            // User Management (restricted users) is reached from Account Management.
            if (canManageAccountCredentials) add(SideItem(stringResource(Res.string.side_account_management), Icons.Rounded.ManageAccounts, Destinations.ACCOUNT_MANAGEMENT))
            if (isSuperAdmin) add(SideItem("CO File Management", Icons.Rounded.Folder, Destinations.ADMIN_CO_FILES))
            if (canAccessControlPanel) add(SideItem(stringResource(Res.string.side_credit_hour_categories), Icons.Rounded.Timer, Destinations.CREDIT_HOUR_CATEGORIES))
        }
        if (controlPanelItems.isNotEmpty()) add(SideSection(stringResource(Res.string.side_section_control_panel), controlPanelItems))
    }
    val tabItems = if (!includeTabModules) emptyList() else buildList {
        if (canEnrollPublisher) add(SideItem("Publishers", Icons.Rounded.People, Destinations.MANAGE_PUBLISHERS))
        if (canViewFieldServiceGroupReport) add(SideItem("Field Service Group Report", Icons.Rounded.Assessment, Destinations.FIELD_SERVICE_REPORT))
        if (canEnterManualFieldService) add(SideItem("Manual Field Service Entry", Icons.Rounded.EditNote, Destinations.MANUAL_FIELD_SERVICE))
        if (canManageMeetingAttendance) add(SideItem("Meeting Attendance", Icons.Rounded.HowToReg, Destinations.MEETING_ATTENDANCE))
        if (canViewTerritoryMap) add(SideItem(stringResource(Res.string.side_territory_map), Icons.Rounded.Map, Destinations.MANAGE_TERRITORIES_BASE))
    }
    val simpleRoutes = setOf(Destinations.DASHBOARD_REPORTS, Destinations.MANAGE_TERRITORIES_BASE, Destinations.CALENDAR, Destinations.WEATHER, Destinations.SECURITY)
    val all = (sections.flatMap { it.items } + tabItems).let { all -> if (simpleMenu) all.filter { it.route in simpleRoutes } else all }
    all.distinctBy { it.route }
}

package com.emfitsolutions.gopreach.ui.screens.home

import androidx.compose.foundation.horizontalScroll

import com.emfitsolutions.gopreach.ui.components.ActionKind
import com.emfitsolutions.gopreach.ui.components.ActionButton
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.emfitsolutions.gopreach.ui.theme.heroBackground
import com.emfitsolutions.gopreach.ui.theme.glass
import com.emfitsolutions.gopreach.shared.resources.app_name
import androidx.compose.runtime.mutableStateMapOf
import com.emfitsolutions.gopreach.ui.components.AdminCapabilities
import com.emfitsolutions.gopreach.ui.components.SideItem
import com.emfitsolutions.gopreach.ui.components.adminSideItems
import com.emfitsolutions.gopreach.ui.components.navGroupOf as navGroupOfRoute
import com.emfitsolutions.gopreach.ui.components.withStandardIcon
import com.emfitsolutions.gopreach.ui.components.NavProfileHeader
import com.emfitsolutions.gopreach.ui.components.NavMenuRow
import com.emfitsolutions.gopreach.ui.components.NavGroupSection
import com.emfitsolutions.gopreach.ui.components.NavGroup
import com.emfitsolutions.gopreach.shared.resources.Res
import com.emfitsolutions.gopreach.shared.resources.action_cancel
import com.emfitsolutions.gopreach.shared.resources.dashboard_layout_confirm_to_main_form
import com.emfitsolutions.gopreach.shared.resources.dashboard_layout_confirm_to_side_panel
import com.emfitsolutions.gopreach.shared.resources.dashboard_layout_move_module
import com.emfitsolutions.gopreach.shared.resources.dashboard_layout_move_to_main_form
import com.emfitsolutions.gopreach.shared.resources.dashboard_layout_move_to_side_panel
import com.emfitsolutions.gopreach.shared.resources.dashboard_layout_moved_success
import com.emfitsolutions.gopreach.shared.resources.dashboard_layout_reset_confirm
import com.emfitsolutions.gopreach.shared.resources.dashboard_layout_reset_confirm_button
import com.emfitsolutions.gopreach.shared.resources.dashboard_layout_reset_success
import com.emfitsolutions.gopreach.shared.resources.dashboard_layout_reset_title
import com.emfitsolutions.gopreach.shared.resources.dashboard_layout_side_panel_empty
import com.emfitsolutions.gopreach.shared.resources.dashboard_layout_side_panel_title
import com.emfitsolutions.gopreach.shared.resources.home_exit_cancel
import com.emfitsolutions.gopreach.shared.resources.home_exit_confirm
import com.emfitsolutions.gopreach.shared.resources.home_exit_message
import com.emfitsolutions.gopreach.shared.resources.home_exit_title
import com.emfitsolutions.gopreach.shared.resources.home_no
import com.emfitsolutions.gopreach.shared.resources.home_status_all_synced_suffix
import com.emfitsolutions.gopreach.shared.resources.home_status_offline
import com.emfitsolutions.gopreach.shared.resources.home_status_online
import com.emfitsolutions.gopreach.shared.resources.home_status_pending_sync_suffix
import com.emfitsolutions.gopreach.shared.resources.home_switch_to_admin
import com.emfitsolutions.gopreach.shared.resources.home_tile_announcement_subtitle
import com.emfitsolutions.gopreach.shared.resources.home_tile_announcement_title
import com.emfitsolutions.gopreach.shared.resources.home_tile_bible_study_subtitle
import com.emfitsolutions.gopreach.shared.resources.home_tile_bible_study_title
import com.emfitsolutions.gopreach.shared.resources.home_tile_find_location_subtitle
import com.emfitsolutions.gopreach.shared.resources.home_tile_weather_subtitle
import com.emfitsolutions.gopreach.shared.resources.home_tile_find_location_title
import com.emfitsolutions.gopreach.shared.resources.home_tile_weather_title
import com.emfitsolutions.gopreach.shared.resources.home_tile_forwarded_to_me_subtitle
import com.emfitsolutions.gopreach.shared.resources.home_tile_forwarded_to_me_title
import com.emfitsolutions.gopreach.shared.resources.home_tile_group_chat_subtitle
import com.emfitsolutions.gopreach.shared.resources.home_tile_group_chat_title
import com.emfitsolutions.gopreach.shared.resources.home_tile_householder_visit_history_subtitle
import com.emfitsolutions.gopreach.shared.resources.home_tile_householder_visit_history_title
import com.emfitsolutions.gopreach.shared.resources.home_tile_incoming_assignments_subtitle
import com.emfitsolutions.gopreach.shared.resources.home_tile_incoming_assignments_title
import com.emfitsolutions.gopreach.shared.resources.home_tile_meeting_cart_assignment_subtitle
import com.emfitsolutions.gopreach.shared.resources.home_tile_meeting_cart_assignment_title
import com.emfitsolutions.gopreach.shared.resources.home_tile_monthly_report_subtitle
import com.emfitsolutions.gopreach.shared.resources.home_tile_monthly_report_title
import com.emfitsolutions.gopreach.shared.resources.home_tile_my_assignments_subtitle
import com.emfitsolutions.gopreach.shared.resources.home_tile_my_assignments_title
import com.emfitsolutions.gopreach.shared.resources.home_tile_my_bible_text_record_subtitle
import com.emfitsolutions.gopreach.shared.resources.home_tile_my_bible_text_record_title
import com.emfitsolutions.gopreach.shared.resources.home_tile_my_calendar_subtitle
import com.emfitsolutions.gopreach.shared.resources.home_tile_my_calendar_title
import com.emfitsolutions.gopreach.shared.resources.home_tile_my_total_hours_subtitle
import com.emfitsolutions.gopreach.shared.resources.home_tile_my_total_hours_title
import com.emfitsolutions.gopreach.shared.resources.home_tile_publisher_schedules_subtitle
import com.emfitsolutions.gopreach.shared.resources.home_tile_publisher_schedules_title
import com.emfitsolutions.gopreach.shared.resources.home_tile_return_visit_subtitle
import com.emfitsolutions.gopreach.shared.resources.home_tile_return_visit_title
import com.emfitsolutions.gopreach.shared.resources.home_tile_searching_subtitle
import com.emfitsolutions.gopreach.shared.resources.home_tile_searching_title
import com.emfitsolutions.gopreach.shared.resources.home_tile_share_my_location_subtitle
import com.emfitsolutions.gopreach.shared.resources.home_tile_share_my_location_title
import com.emfitsolutions.gopreach.shared.resources.home_tile_territory_map_subtitle
import com.emfitsolutions.gopreach.shared.resources.home_tile_territory_map_title
import com.emfitsolutions.gopreach.shared.resources.home_welcome
import com.emfitsolutions.gopreach.shared.resources.home_yes
import com.emfitsolutions.gopreach.shared.resources.role_label_publisher
import com.emfitsolutions.gopreach.platform.rememberPermissionRequester
import com.emfitsolutions.gopreach.platform.AppPermission
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.material3.SegmentedButton
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.runtime.mutableStateListOf
import com.emfitsolutions.gopreach.data.model.PipelineStage
import com.emfitsolutions.gopreach.ui.screens.planner.plannerPersonListRoute
import com.emfitsolutions.gopreach.ui.screens.planner.plannerPersonRoute
import com.emfitsolutions.gopreach.ui.screens.planner.LocalOpenCreditCategoryManager
import com.emfitsolutions.gopreach.ui.screens.planner.LocalPlannerVisibility
import com.emfitsolutions.gopreach.ui.screens.planner.PlannerSectionsDialog
import com.emfitsolutions.gopreach.ui.screens.planner.PlannerVisibility
import com.emfitsolutions.gopreach.ui.screens.planner.UnifiedPlannerHeader
import com.emfitsolutions.gopreach.data.model.PlannerSection
import com.emfitsolutions.gopreach.data.model.isPlannerSectionVisible
import com.emfitsolutions.gopreach.ui.components.DateRange
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContactPage
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Forward
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Assignment
import androidx.compose.material.icons.rounded.AssignmentInd
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Assignment
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.SatelliteAlt
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.PeopleAlt
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Timer
import com.emfitsolutions.gopreach.ui.components.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.koin.compose.viewmodel.koinViewModel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.emfitsolutions.gopreach.data.model.DashboardModuleId
import com.emfitsolutions.gopreach.data.model.DashboardModuleLocation
import com.emfitsolutions.gopreach.data.model.PublisherCategory
import com.emfitsolutions.gopreach.data.model.RoleType
import com.emfitsolutions.gopreach.data.model.mainFormModules
import com.emfitsolutions.gopreach.data.model.sidePanelModules
import com.emfitsolutions.gopreach.ui.components.DateRangeFilterBar
import com.emfitsolutions.gopreach.ui.components.NotificationBell
import com.emfitsolutions.gopreach.ui.components.ProfileMenuButton
import com.emfitsolutions.gopreach.ui.components.QuickDateRange
import com.emfitsolutions.gopreach.ui.components.RoundIconActionButton
import com.emfitsolutions.gopreach.ui.components.SyncToServerButton
import com.emfitsolutions.gopreach.ui.components.rememberActionToast
import com.emfitsolutions.gopreach.ui.navigation.Destinations
import com.emfitsolutions.gopreach.ui.screens.announcements.ManageAnnouncementsViewModel
import com.emfitsolutions.gopreach.ui.screens.notifications.NotificationCenterViewModel
import com.emfitsolutions.gopreach.ui.screens.planner.PlannerComparativeContent
import com.emfitsolutions.gopreach.ui.screens.planner.PlannerDayContent
import com.emfitsolutions.gopreach.ui.screens.planner.PlannerDayViewModel
import com.emfitsolutions.gopreach.ui.screens.planner.PlannerMonthContent
import com.emfitsolutions.gopreach.ui.screens.planner.PlannerMonthViewModel
import com.emfitsolutions.gopreach.ui.screens.planner.PlannerWeekContent
import com.emfitsolutions.gopreach.ui.screens.planner.PlannerWeekViewModel
import com.emfitsolutions.gopreach.ui.screens.planner.PlannerYearContent
import com.emfitsolutions.gopreach.ui.screens.planner.PlannerYearViewModel
import androidx.compose.ui.window.DialogProperties

/**
 * Landing point for the Ministry Report App / Publisher context (spec §5.2).
 *
 * Redesigned per a supplied reference mockup: a gradient welcome header, a
 * "Dashboard" card wrapping the existing date-range filter, a two-column
 * feature tile grid with notification-style badges, a Quick Summary of real
 * (never fabricated — spec §1/§24) figures, a sync card, and a bottom
 * navigation bar. Colors are drawn entirely from [MaterialTheme.colorScheme]
 * (the user's chosen [com.emfitsolutions.gopreach.ui.theme.ThemeColorOption],
 * purple by default) rather than the reference's own green/amber/blue
 * per-tile palette — this app's design language deliberately stays to one
 * accent color, tonal shades only (see Color.kt: "do not leave old
 * green/blue/yellow accents").
 *
 * "Role-Based Publisher Dashboard" spec §1/§21 — the square statistic cards
 * differ by [PublisherCategory]: Pioneer gets My Bible Studies/My Return
 * Visits/Preaching Hours; Regular/Unbaptized get My Bible Studies/Attended
 * Preaching only, never Preaching Hours or Preaching Time Record access
 * (spec §17/§20). Every value comes from [PublisherDashboardViewModel]'s
 * real database queries — never hard-coded.
 */
@Composable
fun PublisherHomeScreen(
    onSwitchToAdmin: (() -> Unit)?,
    onNavigate: (String) -> Unit,
    // Who may add a captured coordinate to which Ministry list (the same rules as the Capture Coordinate screen).
    captureEnrollmentAccess: com.emfitsolutions.gopreach.ui.screens.findlocation.FindLocationEnrollmentAccess =
        com.emfitsolutions.gopreach.ui.screens.findlocation.FindLocationEnrollmentAccess(isPublisher = false, isSuperAdmin = false, congregationId = null),
    // Super-Admin / Admin — lets the Credit Hours form's empty state link
    // straight to category management; Publishers get a "contact an
    // administrator" message instead.
    canManageCreditHourCategories: Boolean = false,
    viewModel: HomeViewModel = koinViewModel(),
    dashboardViewModel: PublisherDashboardViewModel = koinViewModel(),
    announcementsViewModel: ManageAnnouncementsViewModel = koinViewModel(),
    publisherForwardViewModel: com.emfitsolutions.gopreach.ui.screens.pipeline.PublisherForwardRequestsViewModel = koinViewModel(),
    householderAssignmentViewModel: com.emfitsolutions.gopreach.ui.screens.householderassignment.HouseholderAssignmentViewModel = koinViewModel(),
    notificationCenterViewModel: NotificationCenterViewModel = koinViewModel(),
    groupChatViewModel: com.emfitsolutions.gopreach.ui.screens.groupchat.GroupChatViewModel = koinViewModel(),
    // "Publishers App – Customizable Module Navigation Redesign".
    layoutViewModel: PublisherDashboardLayoutViewModel = koinViewModel(),
) {
    val session by viewModel.state.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val pendingSyncCount by viewModel.pendingSyncCount.collectAsStateWithLifecycle()
    val showToast = rememberActionToast()
    val currentPersonId = session.person?.id.orEmpty()
    LaunchedEffect(currentPersonId) { layoutViewModel.setPersonId(currentPersonId) }
    val moduleLayout by layoutViewModel.layout.collectAsStateWithLifecycle()
    // Unified multi-role account: this is the Main Form of everyone who holds a Publisher category, whatever other roles they have too.
    // [caps] is what those other (Admin-track) roles may open; it is offered in the side panel, never on the main dashboard.
    val ownPublisherAssignment = session.publisherAssignment
    // The "Field Service Record" tab: only for the Overseer, Servant or Assistant of an FS Group, read from the group's own slots (one tab, however many slots the person holds).
    val groupRepositoryForTab = org.koin.compose.koinInject<com.emfitsolutions.gopreach.data.repository.GroupRepository>()
    val allGroupsForTab by groupRepositoryForTab.observeAll().collectAsStateWithLifecycle(initialValue = emptyList())
    val mySlotGroup = allGroupsForTab.firstOrNull { g -> g.congregationId == ownPublisherAssignment?.congregationId && currentPersonId in listOfNotNull(g.overseerPersonId, g.servantPersonId, g.assistantPersonId) }
    val showFieldServiceRecord = mySlotGroup != null
    val caps = remember(session.person, session.roleAssignments, session.grant, session.groups) { AdminCapabilities.of(session) }
    val adminScope: Set<String>? = if (caps.isSuperAdmin) null else setOfNotNull(session.primaryAdminAssignment?.congregationId)
    val hasAdminRoles = session.primaryAdminAssignment != null && !caps.isCircuitOverseer
    val category = (ownPublisherAssignment?.resolvedRoleTypeOrNull() as? RoleType.Publisher)?.category
    val isPioneer = isPioneerCategory(category)

    val congregations by announcementsViewModel.congregations.collectAsStateWithLifecycle()
    val congregationName = congregations.firstOrNull { it.id == ownPublisherAssignment?.congregationId }?.name

    // "Announcement Module" — the notification balloon's unseen count, scoped
    // to this Publisher's own congregation.
    val unseenAnnouncementsFlow = remember(ownPublisherAssignment?.congregationId, currentPersonId) {
        announcementsViewModel.unseenCountFor(ownPublisherAssignment?.congregationId, currentPersonId)
    }
    val unseenAnnouncements by unseenAnnouncementsFlow.collectAsStateWithLifecycle(initialValue = 0)

    // Unified notification balloon (spec: transfer requests, announcements,
    // calendar schedule — no Monthly Report category for a Publisher) —
    // congregation-scoped to this Publisher's own congregation, never "all".
    val notificationItemsFlow = remember(ownPublisherAssignment?.congregationId, currentPersonId, hasAdminRoles, adminScope) {
        val own = notificationCenterViewModel.itemsForPublisher(currentPersonId, ownPublisherAssignment?.congregationId)
        if (!hasAdminRoles) own
        else kotlinx.coroutines.flow.combine(own, notificationCenterViewModel.itemsForAdmin(adminScope, false)) { a, b -> (a + b).distinctBy { it.id } }
    }
    val visibleNotificationItemsFlow = remember(notificationItemsFlow, currentPersonId) {
        notificationCenterViewModel.visibleItemsFor(notificationItemsFlow, currentPersonId)
    }
    val notificationItems by visibleNotificationItemsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val notificationUnseenFlow = remember(visibleNotificationItemsFlow, currentPersonId) {
        notificationCenterViewModel.unseenCountFor(visibleNotificationItemsFlow, currentPersonId)
    }
    val notificationUnseenCount by notificationUnseenFlow.collectAsStateWithLifecycle(initialValue = 0)
    // "Fix the Notification Sound system" — the sound-triggering side of the
    // balloon above (and of Group Chat/Transfer Request updates below) now
    // runs Application-wide via NotificationSoundCoordinator (started once
    // from GoPreachApp.onCreate()), not nested in this Composable — see its
    // own doc comment for why: a Composable tied to this one screen's
    // lifecycle could never reliably ring while the Publisher was anywhere
    // else in the app, or while it was merely backgrounded.

    // "Group Chat Setting" Chat Box icon (spec §6) — same membership-by-
    // personId flow AdminHomeScreen wires in, so it's the identical set of
    // group chats whether this account is currently in its Publisher or a
    // higher-rank context.
    val chatBoxEntriesFlow = remember(currentPersonId) { groupChatViewModel.chatBoxEntriesFor(currentPersonId) }
    val chatBoxEntries by chatBoxEntriesFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    // "FORWARD TO OTHER PUBLISHER" — this Publisher's own incoming queue
    // count, for the "Forwarded to Me" tile's badge (same pattern as the
    // Announcement badge above).
    val incomingForwardsFlow = remember(currentPersonId) { publisherForwardViewModel.incomingRequestsFor(currentPersonId) }
    val incomingForwards by incomingForwardsFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    // "House Holder Assignment" — this Publisher's own incoming queue count,
    // for the "Incoming Assignments" tile's badge (same pattern as
    // "Forwarded to Me"'s above).
    val incomingAssignmentsFlow = remember(currentPersonId) { householderAssignmentViewModel.incomingAssignmentsFor(currentPersonId) }
    val incomingAssignments by incomingAssignmentsFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    // "Back Button and Page Navigation" spec §7 — this is the Main Form for the
    // Publisher context; there's nothing left in the nav stack to pop to here,
    // so Back needs its own "Exit GoPreach?" confirmation rather than silently
    // closing the app.
    val activity = LocalContext.current as? ComponentActivity
    var showExitConfirm by remember { mutableStateOf(false) }
    BackHandler { showExitConfirm = true }

    // Monthly Report reminder notifications (see ReminderWorker) need this
    // granted on Android 13+ — asked once here, the Main Form, rather than
    // buried behind a settings toggle nobody would find.
    val notificationPermissionLauncher = rememberPermissionRequester() {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(AppPermission.NOTIFICATIONS)
        }
    }
    if (showExitConfirm) {
        AlertDialog(
            properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = true),
            onDismissRequest = { showExitConfirm = false },
            title = { Text(stringResource(Res.string.home_exit_title)) },
            text = { Text(stringResource(Res.string.home_exit_message)) },
            confirmButton = { ActionButton(ActionKind.Save, onClick = { activity?.finish() }, label = stringResource(Res.string.home_exit_confirm)) },
            dismissButton = { ActionButton(ActionKind.Cancel, onClick = { showExitConfirm = false }, label = stringResource(Res.string.home_exit_cancel)) },
        )
    }

    // "Publishers App – Customizable Module Navigation Redesign" — every
    // module this Publisher can reach, then split across the two panels
    // per their own saved [moduleLayout] (spec §5: per-account, restored on
    // any device). [allTiles] only needs to change when the badge counts or
    // Pioneer-gating actually do; [moduleLayout] changing (a move, a reset,
    // or the initial load from another device) re-splits the same catalog
    // without re-fetching anything.
    // Duplicate audit: Meeting and Cart Assignment exists as a read-only publisher view and as the editor; one entry only - the editor when
    // any of the account's roles may edit, else the read-only view. Same route-level de-duplication for every other module below.
    val meetingRoute = if (caps.canEditMeetingAssignments) Destinations.MEETING_ASSIGNMENTS else Destinations.PUBLISHER_MEETING_ASSIGNMENTS
    val allTiles = publisherModuleTiles(isPioneer, unseenAnnouncements, incomingForwards.size, incomingAssignments.size, meetingRoute)
    val tileRoutes = remember(allTiles) { allTiles.map { it.route }.toSet() }
    // An FS Group officer who holds no Admin-track role (an Assistant is often an ordinary publisher) still gets the officer's own modules, read from the group's slots.
    val officerItems = buildList {
        if (caps.isGroupOfficer && !caps.canManageHouseholderAssignment) add(SideItem("Publisher Assignment", Icons.Rounded.AssignmentInd, Destinations.PUBLISHER_ASSIGNMENT))
        if (caps.canOpenEditRequests) add(SideItem("FS Group Report Edit Requests", Icons.Rounded.History, Destinations.EDIT_REQUESTS))
        if (caps.canOpenSnapshots) add(SideItem("Saved Field Service Records", Icons.Rounded.History, Destinations.MONTHLY_SNAPSHOTS))
        if (caps.isGroupOfficer) add(SideItem("Account Management", Icons.Rounded.AssignmentInd, Destinations.ACCOUNT_MANAGEMENT))
        if (caps.isGroupOfficer || caps.canReadAllSnapshots) add(SideItem("Householder Records", Icons.Rounded.Groups, Destinations.GROUP_HOUSEHOLDER_RECORDS))
    }
    val responsibilityItems: List<SideItem> = if (!hasAdminRoles) listOf(SideItem("Security & Device Management", Icons.Rounded.Security, Destinations.SECURITY)) + officerItems else adminSideItems(caps, includeTabModules = true)
        .filter { it.route !in tileRoutes }
        .map { if (it.route == Destinations.MANAGE_ANNOUNCEMENTS) it.copy(label = "Manage Announcements") else it }
    val tilesById = remember(allTiles) { allTiles.associateBy { it.id } }
    val mainFormTiles = remember(moduleLayout, tilesById) { moduleLayout.mainFormModules().mapNotNull { tilesById[it] } }
    val sidePanelTiles = remember(moduleLayout, tilesById) { moduleLayout.sidePanelModules().mapNotNull { tilesById[it] } }

    androidx.compose.runtime.SideEffect { com.emfitsolutions.gopreach.ui.components.AdminTabsStore.allowed = emptySet() }
    // Main Form tabs (see [MainTab]). Coordinate is the first tab and where the Main Form opens after sign-in or app start; anything
    // opened from here (a notification, a record, a module) still opens on top of it, and Back returns to the tab it was opened from.
    var mainTab by rememberSaveable { mutableStateOf(MainTab.COORDINATE) }
    var ministryStage by rememberSaveable { mutableStateOf(0) }
    // Whose records: 0 My (default), 1 My FS Group, 2 Congregation.
    var ministryScope by rememberSaveable { mutableStateOf(0) }
    // The recycle-bin icon: also list the records that were moved to Inactive.
    var ministryShowInactive by rememberSaveable { mutableStateOf(false) }
    val mainScroll = rememberScrollState()
    val coordinateScroll = rememberScrollState()
    BackHandler(enabled = mainTab != MainTab.COORDINATE) { mainTab = MainTab.COORDINATE }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val drawerScope = rememberCoroutineScope()
    // "If the publisher opens a form [from the Side Panel] and closes it, do
    // not close the entire side panel — continue to where it was left" —
    // tapping a Side Panel tile always closes the drawer to reveal the
    // screen it opens (normal drawer behavior), but that used to be the end
    // of it: backing out of that screen left the Publisher on a fully closed
    // drawer, with no way back to it except reopening and re-navigating from
    // scratch. [rememberSaveable] survives this composable being disposed
    // while that screen is on top and restored (via the back stack entry's
    // own SavedStateRegistry) when the Publisher returns to it, so the
    // one-shot [LaunchedEffect] below can reopen the drawer automatically —
    // its scroll position ([rememberScrollState] inside
    // [SidePanelDrawerContent] is itself already `rememberSaveable`) comes
    // back exactly where it was, same as the drawer's own open state.
    var reopenSidePanelOnReturn by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (reopenSidePanelOnReturn) {
            reopenSidePanelOnReturn = false
            drawerState.open()
        }
    }
    // The module a long-press just targeted, and (once chosen) which panel
    // the Publisher is being asked to confirm moving it to — null/null means
    // no dialog is showing (spec §2's exact two-step flow: action menu,
    // then confirmation).
    var pendingModuleId by remember { mutableStateOf<DashboardModuleId?>(null) }
    var pendingTarget by remember { mutableStateOf<DashboardModuleLocation?>(null) }
    var showResetConfirm by remember { mutableStateOf(false) }
    val movedSuccessMessage = stringResource(Res.string.dashboard_layout_moved_success)
    val resetSuccessMessage = stringResource(Res.string.dashboard_layout_reset_success)

    val onLongPressModule: (DashboardModuleId) -> Unit = { id ->
        pendingModuleId = id
        pendingTarget = null
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        // On the Territory Map tab a drag belongs to the map (pan / rotate), so the swipe-to-open gesture is off there; the menu button still opens
        // the panel, and an open panel can still be swiped shut.
        gesturesEnabled = mainTab != MainTab.TERRITORY || drawerState.isOpen,
        drawerContent = {
            SidePanelDrawerContent(
                tiles = sidePanelTiles,
                responsibilities = responsibilityItems,
                onNavigate = { route -> reopenSidePanelOnReturn = true; drawerScope.launch { drawerState.close() }; onNavigate(route) },
                onLongPressModule = onLongPressModule,
                onResetLayout = { showResetConfirm = true },
                userName = session.person?.fullName.orEmpty(),
                roleLabel = if (hasAdminRoles) session.activeRoleLabel.orEmpty() else category?.displayLabel() ?: stringResource(Res.string.role_label_publisher),
                scopeLabel = congregationName.orEmpty(),
                profileImageUrl = session.person?.profileImageUrl,
            )
        },
    ) {
    // "Remove the Home, Reports, Calendar, Bible Study from main form" — the
    // bottom navigation bar those four (plus Profile, moved into the profile
    // menu above) used to live in is gone; every one of those destinations
    // remains reachable from the Side Panel exactly as before, this only
    // removes the second, redundant path to them. No more weight(1f) split
    // with a bottom bar below it — the scrolling content is the whole screen.
    // My Planner and Coordinate scroll as a page (each keeps its own place); the Territory Map and Ministry tabs fill the space under the tabs themselves.
    Column(
        modifier = Modifier.fillMaxSize().then(
            when (mainTab) {
                MainTab.PLANNER -> Modifier.verticalScroll(mainScroll)
                MainTab.COORDINATE -> Modifier.verticalScroll(coordinateScroll)
                else -> Modifier
            },
        ),
    ) {
            com.emfitsolutions.gopreach.ui.components.AlarmRingingBanner()
            com.emfitsolutions.gopreach.ui.components.OfflineSessionBanner()
            if (mainTab == MainTab.PLANNER || mainTab == MainTab.WEATHER || mainTab == MainTab.COORDINATE) PublisherWelcomeHeader(
                weatherFooter = { com.emfitsolutions.gopreach.ui.screens.weather.WeatherSummaryLine(currentPersonId, onClick = { onNavigate(Destinations.WEATHER) }) },
                greetingName = session.person?.firstName?.takeIf { it.isNotBlank() } ?: "there",
                fullName = session.person?.fullName ?: "—",
                profileImageUrl = session.person?.profileImageUrl,
                congregationName = congregationName,
                categoryLabel = category?.displayLabel(),
                isOnline = isOnline,
                pendingSyncCount = pendingSyncCount,
                notificationItems = notificationItems,
                notificationUnseenCount = notificationUnseenCount,
                onOpenNotifications = { notificationCenterViewModel.markAllSeen(currentPersonId) },
                onNotificationClick = onNavigate,
                onDismissNotification = { notificationCenterViewModel.dismiss(it, currentPersonId) },
                onClearAllNotifications = { notificationCenterViewModel.dismissAll(notificationItems, currentPersonId) },
                chatBoxEntries = chatBoxEntries,
                onOpenGroupChat = { chatId -> onNavigate(Destinations.groupChatDetail(chatId)) },
                onViewAllGroupChats = { onNavigate(Destinations.GROUP_CHAT_SETTING) },
                onOpenSettings = { onNavigate(Destinations.SETTINGS) },
                onOpenAccountSettings = { onNavigate(Destinations.ACCOUNT_SETTINGS) },
                onOpenSidePanel = { drawerScope.launch { drawerState.open() } },
                onImagePicked = { uri ->
                    viewModel.updateProfileImage(uri, onImageUploadFailed = {
                        showToast("Profile image failed to upload. Try again.")
                    })
                },
                onSignOut = viewModel::signOut,
                compact = mainTab != MainTab.PLANNER,
            )

            if (mainTab == MainTab.PLANNER || mainTab == MainTab.WEATHER || mainTab == MainTab.COORDINATE) PublisherMainTabs(selected = mainTab, onSelect = { mainTab = it }, showFieldServiceRecord = showFieldServiceRecord)

            // "Coordinate" tab (the first, and the landing tab): capture the GPS position, see its accuracy and Province / Municipality /
            // Barangay, save it or use it, add it to Searching / Return Visit / Bible Study / Unassigned HH, and manage Saved Locations.
            if (mainTab == MainTab.COORDINATE) com.emfitsolutions.gopreach.ui.screens.findlocation.CoordinateCaptureContent(
                currentPersonId = currentPersonId,
                enrollmentAccess = captureEnrollmentAccess,
                onLookAround = { lat, lng -> onNavigate(Destinations.territoryMapFocusedOn(lat, lng, "Captured location")) },
                onOpenRecord = { stage, id -> onNavigate(com.emfitsolutions.gopreach.ui.screens.pipeline.ministryRecordRoute(stage, id)) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).navigationBarsPadding(),
            )

            // "Territory Map" tab: the same screen and the same scope/role restrictions the Territory Map route uses for a Publisher
            // (own congregation only, view-only).
            if (mainTab == MainTab.TERRITORY) Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                // A full-screen form of its own, like Ministry: a back bar, then the map (the planner header and tab strip are not shown here).
                Row(modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { mainTab = MainTab.COORDINATE }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                    Text("Territory Map", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth().consumeWindowInsets(WindowInsets.statusBars)) {
                    com.emfitsolutions.gopreach.ui.screens.territories.TerritoryMapScreen(
                        fixedCongregationId = ownPublisherAssignment?.congregationId,
                        currentPersonId = currentPersonId,
                        embedded = true,
                        onBack = { mainTab = MainTab.COORDINATE },
                    )
                }
            }

            // "Ministry" tab: pick Searching / Return Visit / Bible Study, then manage that list (same screen and rules as the modules).
            if (mainTab == MainTab.MINISTRY) Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                // A full-screen form of its own: a back bar, the three tabs, then the list (the planner header and tab strip are not shown here).
                Row(modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { mainTab = MainTab.COORDINATE }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                    Text("Ministry", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                MinistrySubTabs(ministryStage) { ministryStage = it; ministryScope = 0 }
                MinistryScopeButtons(ministryStage, ministryScope) { ministryScope = it }
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (ministryShowInactive) {
                        // The Ministry Recycle Bin: deleted and inactive records of the three lists, to restore or delete for good.
                        com.emfitsolutions.gopreach.ui.screens.ministry.MinistryRecycleBinScreen(
                            congregationId = ownPublisherAssignment?.congregationId.orEmpty(),
                            currentPersonId = currentPersonId,
                            canHandleOthers = caps.canViewDeletedRecords || caps.isGroupOfficer, // the server decides which others (an officer: their own FS Group's)
                            onBack = { ministryShowInactive = false },
                        )
                    } else if (ministryStage == 3) {
                        // History: everything done in the Ministry (enrolling, visit logs, moves, assignments, edits), newest first; a tap shows the details.
                        com.emfitsolutions.gopreach.ui.screens.ministry.MinistryHistoryScreen(
                            scope = ministryScope,
                            onOpenRecord = { e ->
                                onNavigate(
                                    when (e.stage) {
                                        "BIBLE_STUDY" -> Destinations.bibleStudyPerson(e.recordId)
                                        "RETURN_VISIT" -> Destinations.returnVisitPerson(e.recordId)
                                        "UNASSIGNED_HH" -> { com.emfitsolutions.gopreach.ui.screens.pipeline.PublisherAssignmentPreset.set(e.recordId); Destinations.PUBLISHER_ASSIGNMENT }
                                        else -> Destinations.searchingPerson(e.recordId)
                                    },
                                )
                            },
                        )
                    } else androidx.compose.runtime.key(ministryStage, ministryScope) {
                        com.emfitsolutions.gopreach.ui.screens.pipeline.PipelineScreen(
                            publisherPersonId = currentPersonId,
                            currentPersonId = currentPersonId,
                            congregationId = ownPublisherAssignment?.congregationId.orEmpty(),
                            stage = when (ministryStage) {
                                1 -> com.emfitsolutions.gopreach.data.model.PipelineStage.RETURN_VISIT
                                2 -> com.emfitsolutions.gopreach.data.model.PipelineStage.BIBLE_STUDY
                                else -> com.emfitsolutions.gopreach.data.model.PipelineStage.SEARCHING
                            },
                            canPermanentlyDelete = ownPublisherAssignment != null,
                            embedded = true,
                            ministryScope = ministryScope,
                            householderHistory = true,
                            showInactive = ministryShowInactive,
                            onShowInactiveChange = { ministryShowInactive = it },
                            onOpenMap = { lat, lng, name -> onNavigate(Destinations.territoryMapFocusedOn(lat, lng, name)) },
                            onBack = { mainTab = MainTab.COORDINATE },
                        )
                    }
                }
            }

            // "Weather" tab: the same screen as the Weather route; territory places limited to the publisher's own congregation.
            if (mainTab == MainTab.WEATHER) Box(modifier = Modifier.weight(1f).fillMaxWidth().consumeWindowInsets(WindowInsets.statusBars)) {
                com.emfitsolutions.gopreach.ui.screens.weather.WeatherScreen(
                    personId = currentPersonId,
                    territoryScope = com.emfitsolutions.gopreach.ui.screens.weather.TerritoryWeatherScope(
                        congregationId = ownPublisherAssignment?.congregationId,
                        allCongregations = false,
                    ),
                    onBack = { mainTab = MainTab.COORDINATE },
                    embedded = true,
                )
            }

            // "Field Service Record" tab: the Field Service Report of the Admin App (same fields, validation and totals), limited to the people of this FS Group.
            if (mainTab == MainTab.FIELD_SERVICE && mySlotGroup != null) Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                com.emfitsolutions.gopreach.ui.screens.fieldservicereport.FieldServiceReportScreen(
                    fixedCongregationId = mySlotGroup.congregationId,
                    currentPersonId = currentPersonId,
                    recordScope = com.emfitsolutions.gopreach.domain.RecordScope(congregationId = mySlotGroup.congregationId, groupId = mySlotGroup.id),
                    activeRoleLabel = when (currentPersonId) {
                        mySlotGroup.overseerPersonId -> "Group Overseer"
                        mySlotGroup.servantPersonId -> "Group Servant"
                        else -> "Group Assistant"
                    } + " · " + mySlotGroup.name,
                    currentRole = null,
                    canSendToCircuit = false,
                    canManageLocks = false,
                    onOpenSnapshots = { onNavigate(Destinations.MONTHLY_SNAPSHOTS) },
                    onBack = { mainTab = MainTab.COORDINATE },
                )
            }

            if (mainTab == MainTab.PLANNER) Column(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // "Make the sync to server smaller, put it on the right
                // upper side, make it simple. Hide 'Keep Your Data Safe' and
                // 'Sync your data regularly...'" — that whole card (title,
                // message, status indicator, full-width button) is gone; the
                // actual sync control is now the compact icon button in the
                // header above (see PublisherWelcomeHeader), and the header's
                // own Online/Offline status caption already covers what
                // SyncStatusIndicator showed here.
                // Capture Coordinate is the Coordinate tab now (the first tab), so My Planner no longer carries its own bar for it.
                if (currentPersonId.isNotBlank()) {
                    // "Merge the Dashboard and My Planner" — one unified card:
                    // header (today's date, reporting period, Planner Sections
                    // settings), the Today/Week/Month/Year selector (still the
                    // shared DateRangeStore every report screen uses), then the
                    // matching planner view. The old separate Dashboard card
                    // (date-range picker + Show/Hide toggle) is gone.
                    val plannerDateRange by dashboardViewModel.dateRange.collectAsStateWithLifecycle()
                    val plannerDayViewModel: PlannerDayViewModel = koinViewModel()
                    val plannerWeekViewModel: PlannerWeekViewModel = koinViewModel()
                    val plannerMonthViewModel: PlannerMonthViewModel = koinViewModel()
                    val plannerYearViewModel: PlannerYearViewModel = koinViewModel()

                    // "Dashboard Date Range = My Planner Date Range" (Final
                    // Integration Rule) — every time the Dashboard's range
                    // actually changes to one of the four quick presets, snap
                    // the matching planner view to that exact period, even if
                    // the Publisher had previously paged forward/back inside
                    // it, and remember which view that was. Custom isn't one
                    // of the spec's four named planner views, so it's left
                    // alone — whichever view was already showing just stays.
                    var activePlannerView by remember { mutableStateOf(QuickDateRange.TODAY) }
                    // Drill-down trail (Year → Month → Day, Week → Day):
                    // tapping a month/day inside a planner view opens that
                    // period in the finer view and remembers where it came
                    // from, so "Back to …" (or system Back) returns there.
                    // Any Dashboard range change resets it — the Dashboard
                    // stays the one source of truth for the planner period.
                    val plannerTrail = remember { mutableStateListOf<QuickDateRange>() }
                    fun drillInto(target: QuickDateRange) {
                        plannerTrail.add(activePlannerView)
                        activePlannerView = target
                    }
                    BackHandler(enabled = plannerTrail.isNotEmpty()) {
                        activePlannerView = plannerTrail.removeAt(plannerTrail.lastIndex)
                    }
                    val openPlannerPerson: (PipelineStage, String) -> Unit = { stage, personId -> onNavigate(plannerPersonRoute(stage, personId)) }
                    val openPlannerPersonList: (PipelineStage) -> Unit = { onNavigate(plannerPersonListRoute(it)) }
                    LaunchedEffect(plannerDateRange) {
                        plannerTrail.clear()
                        when (plannerDateRange.option) {
                            QuickDateRange.TODAY -> {
                                plannerDayViewModel.goToDate(plannerDateRange.startMillis)
                                activePlannerView = QuickDateRange.TODAY
                            }
                            QuickDateRange.THIS_WEEK -> {
                                plannerWeekViewModel.goToWeek(plannerDateRange.startMillis)
                                activePlannerView = QuickDateRange.THIS_WEEK
                            }
                            QuickDateRange.THIS_MONTH -> {
                                plannerMonthViewModel.goToMonth(plannerDateRange.startMillis)
                                activePlannerView = QuickDateRange.THIS_MONTH
                            }
                            QuickDateRange.THIS_YEAR -> {
                                plannerYearViewModel.goToYear(plannerDateRange.startMillis)
                                activePlannerView = QuickDateRange.THIS_YEAR
                            }
                            QuickDateRange.CUSTOM -> Unit
                        }
                    }

                    // Bug fix: tapping a calendar day (Month) or a month (Year)
                    // used to only re-point the *hidden* Day/Month view model
                    // without ever switching to it, so the tap did nothing
                    // visible. Every drill-down now switches views too.
                    val openPlannerDay: (Long) -> Unit = { dayStart ->
                        plannerDayViewModel.goToDate(dayStart)
                        drillInto(QuickDateRange.TODAY)
                    }
                    var showPlannerSections by remember { mutableStateOf(false) }
                    // "Compare" is its own selection, independent of the
                    // Dashboard/Planner shared [plannerDateRange] — see
                    // [UnifiedPlannerHeader]'s isCompareActive/onSelectCompare
                    // doc comment for why it can't just be a QuickDateRange.
                    var showCompareView by remember { mutableStateOf(false) }
                    val plannerVisibility = PlannerVisibility(
                        hours = moduleLayout.isPlannerSectionVisible(PlannerSection.HOURS),
                        creditHours = moduleLayout.isPlannerSectionVisible(PlannerSection.CREDIT_HOURS),
                        returnVisits = moduleLayout.isPlannerSectionVisible(PlannerSection.RETURN_VISITS),
                        bibleStudies = moduleLayout.isPlannerSectionVisible(PlannerSection.BIBLE_STUDIES),
                    )
                    // Months whose report is already submitted are closed in My Planner.
                    val plannerReportViewModel: com.emfitsolutions.gopreach.ui.screens.planner.PlannerReportViewModel = koinViewModel()
                    val submittedMonths by remember(currentPersonId) { plannerReportViewModel.submittedMonths(currentPersonId) }
                        .collectAsStateWithLifecycle(initialValue = emptyMap())
                    val congregationLocked by remember(ownPublisherAssignment?.congregationId) { plannerReportViewModel.congregationLockedMonths(ownPublisherAssignment?.congregationId) }
                        .collectAsStateWithLifecycle(initialValue = emptySet())
                    val plannerLock = remember(submittedMonths, congregationLocked) { com.emfitsolutions.gopreach.ui.screens.planner.PlannerLock(submittedMonths, congregationLocked) }
                    CompositionLocalProvider(
                        com.emfitsolutions.gopreach.ui.screens.planner.LocalPlannerLock provides plannerLock,
                        LocalPlannerVisibility provides plannerVisibility,
                        LocalOpenCreditCategoryManager provides
                            if (canManageCreditHourCategories) ({ onNavigate(Destinations.CREDIT_HOUR_CATEGORIES) }) else null,
                    ) {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth().animateContentSize().glass(RoundedCornerShape(20.dp)),
                        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                    ) {
                        UnifiedPlannerHeader(
                            range = plannerDateRange,
                            backLabel = plannerTrail.lastOrNull()?.let { previous ->
                                when (previous) {
                                    QuickDateRange.THIS_WEEK -> "Weekly"
                                    QuickDateRange.THIS_MONTH -> "Monthly"
                                    QuickDateRange.THIS_YEAR -> "Yearly"
                                    else -> "Today"
                                }
                            },
                            onBack = { activePlannerView = plannerTrail.removeAt(plannerTrail.lastIndex) },
                            onOpenSections = { showPlannerSections = true },
                            onSelectPeriod = { option ->
                                showCompareView = false
                                dashboardViewModel.setDateRange(
                                    when (option) {
                                        QuickDateRange.THIS_WEEK -> DateRange.thisWeek()
                                        QuickDateRange.THIS_MONTH -> DateRange.thisMonth()
                                        QuickDateRange.THIS_YEAR -> DateRange.thisYear()
                                        else -> DateRange.today()
                                    },
                                )
                            },
                            isCompareActive = showCompareView,
                            onSelectCompare = { showCompareView = true },
                            showTitle = false,
                        )
                        run {
                            if (showCompareView) {
                                PlannerComparativeContent(currentPersonId = currentPersonId)
                            } else when (activePlannerView) {
                                QuickDateRange.THIS_WEEK -> PlannerWeekContent(
                                    currentPersonId = currentPersonId,
                                    viewModel = plannerWeekViewModel,
                                    onOpenDay = openPlannerDay,
                                    onOpenPerson = openPlannerPerson,
                                    onOpenPersonList = openPlannerPersonList,
                                )
                                QuickDateRange.THIS_MONTH -> PlannerMonthContent(
                                    currentPersonId = currentPersonId,
                                    viewModel = plannerMonthViewModel,
                                    onOpenDay = openPlannerDay,
                                    onOpenPerson = openPlannerPerson,
                                    onOpenPersonList = openPlannerPersonList,
                                    isPioneer = isPioneer,
                                    onSendReport = { periodMonth -> onNavigate(Destinations.monthlyReportForMonth(periodMonth)) },
                                )
                                QuickDateRange.THIS_YEAR -> PlannerYearContent(
                                    currentPersonId = currentPersonId,
                                    viewModel = plannerYearViewModel,
                                    onOpenMonth = { monthStart ->
                                        plannerMonthViewModel.goToMonth(monthStart)
                                        drillInto(QuickDateRange.THIS_MONTH)
                                    },
                                    onOpenDay = openPlannerDay,
                                    onOpenPerson = openPlannerPerson,
                                    onOpenPersonList = openPlannerPersonList,
                                )
                                else -> PlannerDayContent(currentPersonId, plannerDayViewModel, onNavigate)
                            }
                        }
                        Spacer(modifier = Modifier.heightIn(min = 4.dp))
                    }
                    }
                    if (showPlannerSections) {
                        PlannerSectionsDialog(
                            visibility = plannerVisibility,
                            onToggle = { section, visible -> layoutViewModel.setPlannerSectionVisible(section, visible) },
                            onDismiss = { showPlannerSections = false },
                        )
                    }
                    // "Do not show duplicate timer. Remove the other one." —
                    // the standalone Ministry Timer card that used to render
                    // here unconditionally is gone; the one embedded inside
                    // My Planner → Today (see PlannerDayContent) is the only
                    // one now, so it only shows while Today is the active
                    // view — same underlying Firestore-backed session either
                    // way, this just stops it appearing twice at once.
                }

                // "Recently Visited" — the latest Return Visit / Bible Study visits this Publisher is allowed to see
                // (same visibility rules as the modules); opening one goes through the module, which re-checks access.
                ownPublisherAssignment?.congregationId?.let { publisherCongregationId ->
                    DashboardActivitySections(
                        viewer = RecentlyVisitedViewer.Publisher(currentPersonId, publisherCongregationId),
                        onOpen = { item ->
                            onNavigate(
                                when (item.person.pipelineStage) {
                                    com.emfitsolutions.gopreach.data.model.PipelineStage.BIBLE_STUDY -> Destinations.bibleStudyPerson(item.person.id)
                                    com.emfitsolutions.gopreach.data.model.PipelineStage.RETURN_VISIT -> Destinations.returnVisitPerson(item.person.id)
                                    com.emfitsolutions.gopreach.data.model.PipelineStage.SEARCHING -> Destinations.searchingPerson(item.person.id)
                                    com.emfitsolutions.gopreach.data.model.PipelineStage.UNASSIGNED_HH -> { com.emfitsolutions.gopreach.ui.screens.pipeline.PublisherAssignmentPreset.set(item.person.id); Destinations.PUBLISHER_ASSIGNMENT }
                                },
                            )
                        },
                    )
                }

                FeatureTileGrid(
                    tiles = mainFormTiles,
                    onNavigate = onNavigate,
                    onLongPressModule = onLongPressModule,
                )

                if (onSwitchToAdmin != null) {
                    Card(modifier = Modifier.fillMaxWidth(), onClick = onSwitchToAdmin) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(stringResource(Res.string.home_switch_to_admin), style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
    }
    } // ModalNavigationDrawer content

    // "Long Press Icon → Select Move → Confirm → Module Moves → Dashboard
    // Refreshes" (spec §2/§11) — the two-step dialog itself; [moduleLayout]
    // already reflects the move the instant it's saved, since it's the same
    // StateFlow this whole screen renders from, so there is nothing else to
    // "refresh" here.
    val pendingId = pendingModuleId
    if (pendingId != null) {
        val tile = tilesById[pendingId]
        val currentLocation = if (pendingId in moduleLayout.sidePanelModules()) DashboardModuleLocation.SIDE_PANEL else DashboardModuleLocation.MAIN_FORM
        val target = pendingTarget
        if (target == null) {
            // Step 1 — "Move Module" action menu.
            val moveTarget = if (currentLocation == DashboardModuleLocation.MAIN_FORM) DashboardModuleLocation.SIDE_PANEL else DashboardModuleLocation.MAIN_FORM
            val moveLabel = stringResource(
                if (moveTarget == DashboardModuleLocation.SIDE_PANEL) Res.string.dashboard_layout_move_to_side_panel else Res.string.dashboard_layout_move_to_main_form,
            )
            AlertDialog(
                properties = DialogProperties(dismissOnClickOutside = true, dismissOnBackPress = true),
                onDismissRequest = { pendingModuleId = null },
                title = { Text(tile?.title ?: stringResource(Res.string.dashboard_layout_move_module)) },
                text = {
                    TextButton(onClick = { pendingTarget = moveTarget }, modifier = Modifier.fillMaxWidth()) {
                        Text(moveLabel)
                    }
                },
                confirmButton = {},
                dismissButton = { ActionButton(ActionKind.Cancel, onClick = { pendingModuleId = null }, label = stringResource(Res.string.action_cancel)) },
            )
        } else {
            // Step 2 — confirmation (spec §2: "Do you want to move this
            // module to the Side Panel/Main Form?").
            AlertDialog(
                properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = true),
                onDismissRequest = { pendingModuleId = null; pendingTarget = null },
                title = { Text(stringResource(Res.string.dashboard_layout_move_module)) },
                text = {
                    Text(
                        stringResource(
                            if (target == DashboardModuleLocation.SIDE_PANEL) Res.string.dashboard_layout_confirm_to_side_panel else Res.string.dashboard_layout_confirm_to_main_form,
                        ),
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        layoutViewModel.moveModule(pendingId, target)
                        pendingModuleId = null
                        pendingTarget = null
                        showToast(movedSuccessMessage)
                    }) { Text(stringResource(Res.string.home_yes)) }
                },
                dismissButton = {
                    TextButton(onClick = { pendingModuleId = null; pendingTarget = null }) { Text(stringResource(Res.string.home_no)) }
                },
            )
        }
    }

    // "Reset Dashboard Layout" (spec §9).
    if (showResetConfirm) {
        AlertDialog(
            properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = true),
            onDismissRequest = { showResetConfirm = false },
            title = { Text(stringResource(Res.string.dashboard_layout_reset_title)) },
            text = { Text(stringResource(Res.string.dashboard_layout_reset_confirm)) },
            confirmButton = {
                ActionButton(ActionKind.Save, onClick = {
                    layoutViewModel.resetLayout()
                    showResetConfirm = false
                    drawerScope.launch { drawerState.close() }
                    showToast(resetSuccessMessage)
                }, label = stringResource(Res.string.dashboard_layout_reset_confirm_button))
            },
            dismissButton = { ActionButton(ActionKind.Cancel, onClick = { showResetConfirm = false }, label = stringResource(Res.string.action_cancel)) },
        )
    }
}

/** The Main Form's tabs. The numbers are what a rotation or process restore remembers, so they never change; the strip's order is set in [PublisherMainTabs]. */
private object MainTab {
    const val PLANNER = 0
    const val TERRITORY = 1
    const val MINISTRY = 2
    const val WEATHER = 3
    const val FIELD_SERVICE = 4
    const val COORDINATE = 5
}

private data class MainTabSpec(val id: Int, val label: String, val icon: ImageVector, val color: Color)

/** The Main Form's tabs, each with its own colour (coordinate teal, planner blue, map green, ministry violet, weather amber): an icon over a label, the open tab filled with a soft tint and underlined in its colour, a thin line between
 * the tabs and another under the whole strip, so the tabs read as buttons rather than plain text. Coordinate comes first. */
@Composable
private fun PublisherMainTabs(selected: Int, onSelect: (Int) -> Unit, showFieldServiceRecord: Boolean = false) {
    val tabs = listOf(
        MainTabSpec(MainTab.COORDINATE, "Coordinate", Icons.Rounded.SatelliteAlt, Color(0xFF00838F)),
        MainTabSpec(MainTab.PLANNER, "My Planner", Icons.Rounded.CalendarMonth, Color(0xFF1E6FD9)),
        MainTabSpec(MainTab.TERRITORY, "Territory Map", Icons.Rounded.Map, Color(0xFF2E8B57)),
        MainTabSpec(MainTab.MINISTRY, "Ministry", Icons.Rounded.PeopleAlt, Color(0xFF7E57C2)),
        MainTabSpec(MainTab.WEATHER, "Weather", Icons.Rounded.WbSunny, Color(0xFFE39A00)),
    ) + if (showFieldServiceRecord) listOf(MainTabSpec(MainTab.FIELD_SERVICE, "Field Service Record", Icons.Rounded.Assignment, Color(0xFF00897B))) else emptyList()
    val line = MaterialTheme.colorScheme.outlineVariant
    androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp) {
        Column {
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                tabs.forEachIndexed { index, tab ->
                    val isSelected = selected == tab.id
                    if (index > 0) Box(modifier = Modifier.width(1.dp).fillMaxHeight().padding(vertical = 10.dp).background(line))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .background(if (isSelected) tab.color.copy(alpha = 0.12f) else Color.Transparent)
                            .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(tab.id) })
                            .padding(top = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(tab.icon, contentDescription = null, tint = if (isSelected) tab.color else tab.color.copy(alpha = 0.7f), modifier = Modifier.size(24.dp))
                        // Every label sits in the same fixed-height slot, centred, so one- and two-line labels line up and every tab ends at the same underline.
                        Box(modifier = Modifier.fillMaxWidth().height(32.dp).padding(horizontal = 2.dp), contentAlignment = Alignment.Center) {
                        Text(
                            tab.label,
                            fontSize = if (tabs.size > 5) 10.sp else 11.sp,
                            lineHeight = if (tabs.size > 5) 12.sp else 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) tab.color else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(modifier = Modifier.fillMaxWidth().height(3.dp).background(if (isSelected) tab.color else tab.color.copy(alpha = 0.3f)))
                    }
                }
            }
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(line))
        }
    }
}

private val ministryKinds = listOf("Searching", "Return Visit", "Bible Study", "History")
private val ministryTones = listOf(Color(0xFF212121), Color(0xFF2E7D32), Color(0xFF1565C0))

/** The three sub-tabs of the Ministry tab: Searching (the first), Return Visit and Bible Study, in the colour of each list (black, green, blue). */
@Composable
private fun MinistrySubTabs(stage: Int, onStage: (Int) -> Unit) {
    // A flat tab bar like the website's: text tabs, an underline in the open tab's colour (theme, green, blue), a thin line under the whole bar. It scrolls sideways on a very narrow screen.
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState())) {
            ministryKinds.forEachIndexed { index, label ->
                val tone = when (index) { 1 -> Color(0xFF2E7D32); 2 -> Color(0xFF1565C0); 3 -> Color(0xFF6A4FD1); else -> MaterialTheme.colorScheme.primary }
                val on = index == stage
                Column(
                    modifier = Modifier.clickable(role = Role.Tab) { onStage(index) }.semantics { this.selected = on },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(modifier = Modifier.heightIn(min = 46.dp).padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
                        Text(
                            label, fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (on) tone else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                        )
                    }
                    Box(Modifier.fillMaxWidth().height(3.dp).background(if (on) tone else Color.Transparent))
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
    }
}

/** Under a sub-tab, one labelled dropdown of three: whose records to list - mine, my FS Group's, or the whole congregation's. Choosing one lists its records at once. */
@Composable
private fun MinistryScopeButtons(stage: Int, scope: Int, onScope: (Int) -> Unit) {
    val names = when (stage) {
        1 -> listOf("My Return Visits", "My FS Group Return Visits", "Congregation Return Visits")
        2 -> listOf("My Bible Studies", "My FS Group Bible Studies", "Congregation Bible Studies")
        3 -> listOf("My History", "My FS Group History", "Congregation History")
        else -> listOf("My Searching", "My FS Group Searching", "Congregation Searching")
    }
    var open by remember { mutableStateOf(false) }
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Show", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(end = 8.dp))
        Box(modifier = Modifier.weight(1f)) {
            androidx.compose.material3.OutlinedButton(
                onClick = { open = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = "Whose records to list: ${names[scope]}" },
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(names[scope], modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
            }
            androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                names.forEachIndexed { index, label ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(label, fontWeight = if (index == scope) FontWeight.Bold else FontWeight.Normal) },
                        onClick = { open = false; onScope(index) },
                    )
                }
            }
        }
    }
}

/** Welcome header — a flat, solid panel in the theme's own primary color
 * (never hard-coded green/blue, and no gradient — "use solid color in
 * themes, not gradient color"), rounded at the bottom to read as one soft
 * panel, matching the reference's shape. */
@Composable
private fun PublisherWelcomeHeader(
    greetingName: String,
    fullName: String,
    profileImageUrl: String?,
    congregationName: String?,
    categoryLabel: String?,
    isOnline: Boolean,
    pendingSyncCount: Int,
    notificationItems: List<com.emfitsolutions.gopreach.ui.screens.notifications.NotificationItem>,
    notificationUnseenCount: Int,
    onOpenNotifications: () -> Unit,
    onNotificationClick: (String) -> Unit,
    onDismissNotification: (com.emfitsolutions.gopreach.ui.screens.notifications.NotificationItem) -> Unit,
    onClearAllNotifications: () -> Unit,
    chatBoxEntries: List<com.emfitsolutions.gopreach.ui.components.ChatBoxEntry>,
    onOpenGroupChat: (String) -> Unit,
    onViewAllGroupChats: () -> Unit,
    onOpenSettings: () -> Unit,
    // "Publishers App – Customizable Module Navigation Redesign" — opens the
    // Side Panel drawer (spec §4), same hamburger-icon convention the Admin
    // Main Form already uses for its own Side Panel.
    onOpenSidePanel: () -> Unit,
    onImagePicked: (android.net.Uri) -> Unit,
    onSignOut: () -> Unit,
    // "Add Module: Preaching Availability" — a Publisher's only path to
    // AccountSettingsScreen (name/username/password, and now Preaching
    // Availability); see ProfileMenuButton's own doc comment on why this
    // was missing before.
    onOpenAccountSettings: () -> Unit,
    weatherFooter: @Composable () -> Unit = {},
    // Shorter header on the Territory Map / Ministry tabs so the content below gets the room.
    compact: Boolean = false,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .heroBackground()
            .padding(bottom = if (compact) 8.dp else 20.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onOpenSidePanel) {
                    Icon(Icons.Rounded.Menu, contentDescription = stringResource(Res.string.dashboard_layout_side_panel_title), tint = Color.White)
                }
                Box(modifier = Modifier.weight(1f))
                // Unified notification balloon — transfer requests,
                // announcements, calendar schedule; opening it marks
                // everything currently in scope seen (see
                // NotificationCenterViewModel.markAllSeen).
                NotificationBell(
                    items = notificationItems,
                    unseenCount = notificationUnseenCount,
                    onOpen = onOpenNotifications,
                    onItemClick = { onNotificationClick(it.route) },
                    onDismiss = onDismissNotification,
                    onClearAll = onClearAllNotifications,
                )
                com.emfitsolutions.gopreach.ui.components.ChatBoxIcon(
                    entries = chatBoxEntries,
                    onOpenGroupChat = onOpenGroupChat,
                    onViewAll = onViewAllGroupChats,
                )
                // "Add a refresh button only not sync" — a plain re-fetch
                // from the server, deliberately separate from "Sync to
                // Server" right next to it: this one never touches the
                // local pending-upload queue.
                com.emfitsolutions.gopreach.ui.components.RefreshButton()
                // "Make the sync to server smaller, put it on the right
                // upper side, make it simple" — the compact icon variant,
                // right in the header's own icon row.
                SyncToServerButton(compact = true)
                // "Move the Profile next to Account Settings" — the standalone
                // top-bar Settings gear (used to sit here) moved into the
                // profile dropdown, right next to Account Settings, instead
                // of its own icon. Folds Sign Out into the same menu (name +
                // role, View/Update Profile Image, Log Out) too.
                ProfileMenuButton(
                    fullName = fullName,
                    roleLabel = categoryLabel ?: stringResource(Res.string.role_label_publisher),
                    profileImageUrl = profileImageUrl,
                    onImagePicked = onImagePicked,
                    onSignOut = onSignOut,
                    onOpenAccountSettings = onOpenAccountSettings,
                    onOpenSettings = onOpenSettings,
                )
            }

            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
                Text(
                    stringResource(Res.string.home_welcome, greetingName),
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                val subtitle = listOfNotNull(congregationName, categoryLabel).joinToString(" · ")
                if (subtitle.isNotBlank()) {
                    Text(subtitle, color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium)
                }
                if (!compact) Box(Modifier.padding(top = 6.dp, bottom = 4.dp)) { weatherFooter() }
                // Preserves the pre-existing behavior exactly (only "Online"
                // ever shows for the online case, no sync suffix) — this is
                // just the same three pieces now sourced from strings.xml.
                val statusCaption = if (isOnline) {
                    stringResource(Res.string.home_status_online)
                } else {
                    stringResource(Res.string.home_status_offline) + if (pendingSyncCount > 0) {
                        stringResource(Res.string.home_status_pending_sync_suffix, pendingSyncCount)
                    } else {
                        stringResource(Res.string.home_status_all_synced_suffix)
                    }
                }
                if (!compact) Row(verticalAlignment = Alignment.CenterVertically) {
                    // "Show the icon if online and the other online users
                    // just like before" — restores the 🟢/🔴 connectivity
                    // glyph and the tappable Online Users count next to it,
                    // same as the old SyncStatusIndicator row.
                    Text(if (isOnline) "🟢 " else "🔴 ", style = MaterialTheme.typography.bodySmall)
                    Text(
                        statusCaption,
                        color = Color.White.copy(alpha = 0.75f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    com.emfitsolutions.gopreach.ui.components.OnlineUsersIndicator(
                        modifier = Modifier.padding(start = 12.dp),
                        textColor = Color.White.copy(alpha = 0.75f),
                        onlineTint = Color(0xFF69F0AE),
                        offlineTint = Color(0xFFFF8A80),
                    )
                }
            }
        }
    }
}

/** One feature tile — an icon circle (theme tonal color), title/subtitle,
 * and an optional notification-style badge count. Long-pressing opens the
 * "Move Module" action menu (spec §2/§11); a short haptic tick and a
 * momentary scale-up on press are the "slightly enlarge the selected icon...
 * subtle selection effect" (spec §12) — the move itself never happens until
 * the Publisher explicitly confirms a destination in the dialog that follows. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FeatureTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconContainerColor: Color,
    iconTint: Color,
    badgeCount: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    Card(
        modifier = modifier
            .combinedClickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
                onLongClickLabel = stringResource(Res.string.dashboard_layout_move_module),
            ),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp, pressedElevation = 4.dp),
    ) {
        Box {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(44.dp).clip(CircleShape).background(iconContainerColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = iconTint)
                }
                // weight(1f) so this column is actually constrained to the
                // space left after the icon, instead of measuring at its own
                // "wanted" text width — without it, a longer title/subtitle
                // (e.g. "Forwarded to Me", "Share My Location") could overflow
                // past the icon into the Card's rounded edge and get visually
                // clipped there instead of wrapping/ellipsizing in place.
                Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (badgeCount > 0) {
                Badge(modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) { Text(badgeCount.toString()) }
            }
        }
    }
}

/** Two-column grid of every Main Form destination this Publisher can reach —
 * Preaching Time Record ("My Total Hours") is Pioneer-only (spec §17/§20).
 * Icon circles alternate between [MaterialTheme.colorScheme.primaryContainer]
 * and `.secondaryContainer` — still one theme, just enough tonal variety to
 * tell tiles apart at a glance, the way the reference's per-tile colors did
 * without reintroducing arbitrary hues. */
/** One catalog entry for a Publisher's customizable Main Form/Side Panel
 * module (spec: "Publishers App – Customizable Module Navigation Redesign").
 * [id] is the permanent, stored identity ([DashboardModuleId]); everything
 * else here is display-only and safe to change freely without touching any
 * Publisher's saved layout. */
private data class PublisherModuleTile(
    val id: DashboardModuleId,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val route: String,
    val badge: Int = 0,
)

/** Every module a Publisher can reach today, still gated by the exact same
 * conditions [FeatureTileGrid] always used ([isPioneer] for "My Total
 * Hours") — customization only changes *where* an already-authorized module
 * is drawn, never which modules exist (spec §10). */
@Composable
private fun publisherModuleTiles(
    isPioneer: Boolean,
    unseenAnnouncements: Int,
    pendingPublisherForwards: Int,
    pendingHouseholderAssignments: Int,
    meetingAssignmentsRoute: String = Destinations.PUBLISHER_MEETING_ASSIGNMENTS,
): List<PublisherModuleTile> = buildList {
    add(PublisherModuleTile(DashboardModuleId.MONTHLY_REPORT, stringResource(Res.string.home_tile_monthly_report_title), stringResource(Res.string.home_tile_monthly_report_subtitle), Icons.Rounded.Assignment, Destinations.MONTHLY_REPORT))
    // "Allow the publisher to see all his submitted Report record" —
    // its own tile since MONTHLY_REPORT's form only ever shows the
    // current/previous month, not the full history.
    // "FORWARD TO OTHER PUBLISHER" — this Publisher's own incoming queue.
    add(PublisherModuleTile(DashboardModuleId.FORWARDED_TO_ME, stringResource(Res.string.home_tile_forwarded_to_me_title), stringResource(Res.string.home_tile_forwarded_to_me_subtitle), Icons.AutoMirrored.Rounded.Forward, Destinations.PUBLISHER_FORWARD_REQUESTS, pendingPublisherForwards))
    // "House Holder Assignment" — this Publisher's own incoming queue, same
    // "actionable inbox with a live badge" shape as "Forwarded to Me" above.
    add(PublisherModuleTile(DashboardModuleId.INCOMING_HOUSEHOLDER_ASSIGNMENTS, stringResource(Res.string.home_tile_incoming_assignments_title), stringResource(Res.string.home_tile_incoming_assignments_subtitle), Icons.Rounded.AssignmentInd, Destinations.INCOMING_HOUSEHOLDER_ASSIGNMENTS, pendingHouseholderAssignments))
    // House Holder Visit History is consolidated into the Ministry tab (My / Congregation Searching, Return Visit and Bible Study records).
    // "My Total Hours" is no longer offered here: hours are entered in My Planner.
    // "My Bible Text Record" module — every Publisher, not just Pioneers.
    // A distinct icon from "Bible Study" (also MenuBook) — this is a
    // personal saved-reference collection, not the ministry module.
    // My Householder Records: only the records assigned to this publisher (read-only; exports their own records only).
    add(PublisherModuleTile(DashboardModuleId.MY_HOUSEHOLDER_RECORDS, "My Householder Records", "Your Searching, Return Visit and Bible Study records", Icons.Rounded.ContactPage, Destinations.MY_HOUSEHOLDER_RECORDS))
    add(PublisherModuleTile(DashboardModuleId.MY_BIBLE_TEXT_RECORD, stringResource(Res.string.home_tile_my_bible_text_record_title), stringResource(Res.string.home_tile_my_bible_text_record_subtitle), Icons.Rounded.Bookmarks, Destinations.MY_BIBLE_TEXT_RECORD))
    add(PublisherModuleTile(DashboardModuleId.MY_CALENDAR, stringResource(Res.string.home_tile_my_calendar_title), stringResource(Res.string.home_tile_my_calendar_subtitle), Icons.Rounded.CalendarMonth, Destinations.CALENDAR))
    add(PublisherModuleTile(DashboardModuleId.SHARE_MY_LOCATION, stringResource(Res.string.home_tile_share_my_location_title), stringResource(Res.string.home_tile_share_my_location_subtitle), Icons.Rounded.LocationOn, Destinations.SHARE_LOCATION))
    add(PublisherModuleTile(DashboardModuleId.FIND_LOCATION, stringResource(Res.string.home_tile_find_location_title), stringResource(Res.string.home_tile_find_location_subtitle), Icons.Rounded.Navigation, Destinations.FIND_LOCATION))
    add(PublisherModuleTile(DashboardModuleId.WEATHER, stringResource(Res.string.home_tile_weather_title), stringResource(Res.string.home_tile_weather_subtitle), Icons.Rounded.WbSunny, Destinations.WEATHER))
    add(PublisherModuleTile(DashboardModuleId.VOICE_NOTES, "Voice Notes & Minutes", "Record, transcribe and summarise", Icons.Rounded.Mic, Destinations.VOICE_NOTES))
    add(PublisherModuleTile(DashboardModuleId.OFFLINE_MAPS, "Offline Maps", "Download the map for use without internet", Icons.Rounded.Map, Destinations.OFFLINE_MAPS))
    // "Add the Territory Module in Publisher. The publisher can see all
    // the location but cannot edit or delete, view only" — the screen
    // itself has no edit/delete actions for anyone anymore (see
    // TerritoryMapScreen), so reaching it here is already read-only by
    // construction; scoped to the Publisher's own congregation (see
    // GoPreachNavGraph's MANAGE_TERRITORIES composable).
    // "The record will be seen in the publishers module... called
    // 'Meeting Assignments.' The publisher will see only meeting
    // assignments under their congregation" — read-only, see
    // GoPreachNavGraph's PUBLISHER_MEETING_ASSIGNMENTS composable.
    add(PublisherModuleTile(DashboardModuleId.MEETING_CART_ASSIGNMENT, stringResource(Res.string.home_tile_meeting_cart_assignment_title), stringResource(Res.string.home_tile_meeting_cart_assignment_subtitle), Icons.Rounded.Event, meetingAssignmentsRoute))
    // "Add a Button under Meeting [and Cart] Assignment[:] 'My
    // Assignments'... the publisher can see all the assignments under
    // his name" — a cross-cut of every Midweek/Public Talk/Cart
    // Assignment record naming this publisher, not just the module's
    // own currently-selected week/date (see GoPreachNavGraph's
    // MY_ASSIGNMENTS composable / MeetingAssignmentsViewModel
    // .myAssignmentsFor).
    add(PublisherModuleTile(DashboardModuleId.MY_ASSIGNMENTS, stringResource(Res.string.home_tile_my_assignments_title), stringResource(Res.string.home_tile_my_assignments_subtitle), Icons.Rounded.Assignment, Destinations.MY_ASSIGNMENTS))
    add(PublisherModuleTile(DashboardModuleId.ANNOUNCEMENT, stringResource(Res.string.home_tile_announcement_title), stringResource(Res.string.home_tile_announcement_subtitle), Icons.Rounded.Campaign, Destinations.PUBLISHER_ANNOUNCEMENTS, unseenAnnouncements))
    // "Group Chat Setting" module — also reachable from the persistent
    // Chat Box icon in the header (see PublisherWelcomeHeader), this
    // tile is just a second, more discoverable entry point to the same
    // GROUP_CHAT_SETTING list.
    add(PublisherModuleTile(DashboardModuleId.GROUP_CHAT, stringResource(Res.string.home_tile_group_chat_title), stringResource(Res.string.home_tile_group_chat_subtitle), Icons.AutoMirrored.Rounded.Chat, Destinations.GROUP_CHAT_SETTING))
    // "Make a module for publisher to see the available schedule of the
    // other publishers" — same PublisherSchedulesScreen Account Settings'
    // own "View Other Publishers' Schedules" link already opens, now also
    // reachable as its own Main Form tile; congregation-scoped by the
    // Destinations.PUBLISHER_SCHEDULES composable itself, not this tile.
    add(PublisherModuleTile(DashboardModuleId.PUBLISHER_SCHEDULES, stringResource(Res.string.home_tile_publisher_schedules_title), stringResource(Res.string.home_tile_publisher_schedules_subtitle), Icons.Rounded.Schedule, Destinations.PUBLISHER_SCHEDULES))
    // My Planner is no longer a movable module (see this function's other
    // callers) — it's a fixed card directly on the Main Form now, so it's
    // deliberately absent from this customizable catalog.
}

/** The Main Form grid — [tiles] is already the resolved, ordered set for
 * this panel (see [PublisherDashboardLayoutViewModel]/[DashboardModuleLayout
 * .mainFormModules]); this composable only lays them out and wires long-press
 * (spec §2/§11: "Long Press Icon → Select Move"). */
@Composable
private fun FeatureTileGrid(
    tiles: List<PublisherModuleTile>,
    onNavigate: (String) -> Unit,
    onLongPressModule: (DashboardModuleId) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEachIndexed { index, tile ->
                    val useSecondary = (tiles.indexOf(tile)) % 2 == 1
                    FeatureTile(
                        title = tile.title,
                        subtitle = tile.subtitle,
                        icon = tile.icon,
                        iconContainerColor = if (useSecondary) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer,
                        iconTint = if (useSecondary) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                        badgeCount = tile.badge,
                        onClick = { onNavigate(tile.route) },
                        onLongClick = { onLongPressModule(tile.id) },
                        modifier = Modifier.weight(1f),
                    )
                }
                // Odd tile count on the last row — balance it so the lone
                // tile stays the same width as every other one instead of
                // stretching to fill the row alone.
                if (row.size == 1) Box(modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * Which navigation group a Publisher module is shown under. A display decision only: which modules this Publisher has in the Side Panel
 * (the ones moved off the Main Form) and their routes are unchanged.
 */
private fun navGroupOf(id: DashboardModuleId): NavGroup = when (id) {
    DashboardModuleId.MONTHLY_REPORT, DashboardModuleId.SEARCHING, DashboardModuleId.RETURN_VISIT, DashboardModuleId.BIBLE_STUDY,
    DashboardModuleId.MY_PLANNER, DashboardModuleId.MY_TOTAL_HOURS -> NavGroup.INPUT

    DashboardModuleId.MY_BIBLE_TEXT_RECORD, DashboardModuleId.HOUSEHOLDER_VISIT_HISTORY, DashboardModuleId.FORWARDED_TO_ME, DashboardModuleId.MY_HOUSEHOLDER_RECORDS,
    DashboardModuleId.INCOMING_HOUSEHOLDER_ASSIGNMENTS, DashboardModuleId.MY_ASSIGNMENTS -> NavGroup.RECORD

    DashboardModuleId.MY_SUBMITTED_REPORTS -> NavGroup.REPORTS

    else -> NavGroup.TOOLS
}

/**
 * "Publishers App - Customizable Module Navigation Redesign" - the drawer content for the Side Panel (spec section 4): every module this
 * Publisher has moved (or defaults to) off the Main Form, now in the same collapsible, colour-coded groups every other role uses (all
 * collapsed until tapped), plus a "Reset Dashboard Layout" action. Long-pressing any row opens the same move dialog as a Main Form tile -
 * the dialog itself is hosted once, inline, near the end of [PublisherHomeScreen], driven by the state [onLongPressModule] sets.
 */
@Composable
private fun SidePanelDrawerContent(
    tiles: List<PublisherModuleTile>,
    /** The modules of the account's other (Admin-track) roles, already de-duplicated against [tiles]; shown in the same collapsible groups. */
    responsibilities: List<SideItem>,
    onNavigate: (String) -> Unit,
    onLongPressModule: (DashboardModuleId) -> Unit,
    onResetLayout: () -> Unit,
    userName: String,
    roleLabel: String,
    scopeLabel: String,
    profileImageUrl: String?,
) {
    // Two sections: PUBLISHER MODULES (the person's own ministry: their tiles, their own security and their own group's assignments) and CONGREGATION MANAGEMENT MODULES (what their
    // other roles allow). A module is listed once; being listed never grants access, every screen and the server check it again.
    val expandedOwn = remember { mutableStateMapOf<NavGroup, Boolean>() }
    val expandedManagement = remember { mutableStateMapOf<NavGroup, Boolean>() }
    val personalRoutes = setOf(Destinations.SECURITY)
    val mineItems = responsibilities.filter { it.route in personalRoutes }.map { it.withStandardIcon() }
    val managementItems = responsibilities.filter { it.route !in personalRoutes }.map { it.withStandardIcon() }
    val ownGroups = NavGroup.entries.mapNotNull { group ->
        val own = tiles.filter { navGroupOf(it.id) == group }
        val extra = mineItems.filter { navGroupOfRoute(it.route) == group }
        if (own.isEmpty() && extra.isEmpty()) null else Triple(group, own, extra)
    }
    val managementGroups = NavGroup.entries.mapNotNull { group -> managementItems.filter { navGroupOfRoute(it.route) == group }.takeIf { it.isNotEmpty() }?.let { group to it } }
    ModalDrawerSheet {
        NavProfileHeader(
            appName = stringResource(Res.string.app_name),
            userName = userName, roleLabel = roleLabel, scopeLabel = scopeLabel, profileImageUrl = profileImageUrl,
        )
        HorizontalDivider()
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            SectionHeading("PUBLISHER MODULES")
            if (tiles.isEmpty() && mineItems.isEmpty()) {
                Text(
                    stringResource(Res.string.dashboard_layout_side_panel_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(20.dp),
                )
            }
            ownGroups.forEach { (group, groupTiles, groupOthers) ->
                NavGroupSection(
                    group = group,
                    expanded = expandedOwn[group] == true,
                    containsActive = false,
                    itemCount = groupTiles.size + groupOthers.size,
                    onToggle = { expandedOwn[group] = expandedOwn[group] != true },
                ) {
                    groupTiles.forEach { tile ->
                        NavMenuRow(
                            icon = tile.icon, label = tile.title, group = group, selected = false, badge = tile.badge,
                            onClick = { onNavigate(tile.route) }, onLongClick = { onLongPressModule(tile.id) },
                        )
                    }
                    groupOthers.forEach { item ->
                        NavMenuRow(icon = item.icon, label = item.label, group = group, selected = false, onClick = { onNavigate(item.route) })
                    }
                }
            }
            if (managementGroups.isNotEmpty()) {
                SectionHeading("CONGREGATION MANAGEMENT MODULES")
                managementGroups.forEach { (group, groupItems) ->
                    NavGroupSection(
                        group = group,
                        expanded = expandedManagement[group] == true,
                        containsActive = false,
                        itemCount = groupItems.size,
                        onToggle = { expandedManagement[group] = expandedManagement[group] != true },
                    ) {
                        groupItems.forEach { item ->
                            NavMenuRow(icon = item.icon, label = item.label, group = group, selected = false, onClick = { onNavigate(item.route) })
                        }
                    }
                }
            }
        }
        HorizontalDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .heightIn(min = 46.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onResetLayout)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Text(stringResource(Res.string.dashboard_layout_reset_title), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun SectionHeading(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
    )
}

private fun PublisherCategory.displayLabel(): String =
    name.split('_').joinToString(" ") { it.lowercase().replaceFirstChar(Char::uppercase) }


// "Fix the Notification Sound system" — the two notifiers that used to live
// here (PublisherForwardNotifier, ForwardToCongregationSenderNotifier) are
// now ported into NotificationSoundCoordinator, running at Application scope
// instead of nested in this screen — see that class's own doc comment.

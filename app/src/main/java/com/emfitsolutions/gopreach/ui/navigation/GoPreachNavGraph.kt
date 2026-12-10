package com.emfitsolutions.gopreach.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import org.koin.compose.viewmodel.koinViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.emfitsolutions.gopreach.data.export.IncomingBibleTextImportHolder
import com.emfitsolutions.gopreach.data.model.AdminRole
import com.emfitsolutions.gopreach.data.model.PipelineStage
import com.emfitsolutions.gopreach.data.model.RoleType
import com.emfitsolutions.gopreach.data.model.displayLabel
import com.emfitsolutions.gopreach.ui.components.rememberActionToast
import com.emfitsolutions.gopreach.ui.screens.about.AboutScreen
import com.emfitsolutions.gopreach.ui.screens.accountmanagement.AccountManagementScreen
import com.emfitsolutions.gopreach.ui.screens.account.AccountSettingsScreen
import com.emfitsolutions.gopreach.ui.screens.credithours.CreditHourCategoriesScreen
import com.emfitsolutions.gopreach.ui.screens.account.PublisherSchedulesScreen
import com.emfitsolutions.gopreach.data.export.TableReportData
import com.emfitsolutions.gopreach.data.export.TableReportExporter
import com.emfitsolutions.gopreach.ui.screens.auth.ForcedPasswordChangeScreen
import com.emfitsolutions.gopreach.ui.screens.auth.ForgotPasswordScreen
import com.emfitsolutions.gopreach.ui.screens.admins.ManageAdminsScreen
import com.emfitsolutions.gopreach.ui.screens.backup.BackupRestoreScreen
import com.emfitsolutions.gopreach.ui.screens.calendar.CalendarScope
import com.emfitsolutions.gopreach.ui.screens.calendar.CalendarScreen
import com.emfitsolutions.gopreach.ui.screens.congregations.ManageCongregationsScreen
import com.emfitsolutions.gopreach.ui.screens.contactrecord.ContactRecordScreen
import com.emfitsolutions.gopreach.ui.screens.controlpanel.ControlPanelScreen
import com.emfitsolutions.gopreach.ui.screens.dashboard.DashboardReportsScreen
import com.emfitsolutions.gopreach.ui.screens.elders.ManageEldersScreen
import com.emfitsolutions.gopreach.ui.screens.elders.ManageEldersViewModel
import com.emfitsolutions.gopreach.ui.screens.elders.ManageMinisterialServantsScreen
import com.emfitsolutions.gopreach.ui.screens.enrollment.AdminEnrollmentScreen
import com.emfitsolutions.gopreach.ui.screens.enrollment.CongregationEnrollmentScreen
import com.emfitsolutions.gopreach.ui.screens.enrollment.EldersEnrollmentScreen
import com.emfitsolutions.gopreach.ui.screens.enrollment.MinisterialServantEnrollmentScreen
import com.emfitsolutions.gopreach.ui.screens.enrollment.PublisherEnrollmentScreen
import com.emfitsolutions.gopreach.ui.screens.findlocation.FindLocationEnrollmentAccess
import com.emfitsolutions.gopreach.ui.screens.findlocation.FindLocationScreen
import com.emfitsolutions.gopreach.ui.screens.weather.TerritoryWeatherScope
import com.emfitsolutions.gopreach.ui.screens.weather.WeatherScreen
import com.emfitsolutions.gopreach.ui.screens.groups.ManageGroupsScreen
import com.emfitsolutions.gopreach.ui.screens.territoryassignments.TerritoryAssignmentWizardScreen
import com.emfitsolutions.gopreach.ui.screens.territoryassignments.TerritoryAssignmentsScreen
import com.emfitsolutions.gopreach.ui.screens.home.AdminHomeScreen
import com.emfitsolutions.gopreach.ui.screens.home.PublisherHomeScreen
import com.emfitsolutions.gopreach.ui.screens.householderassignment.IncomingHouseholderAssignmentsScreen
import com.emfitsolutions.gopreach.ui.screens.pipeline.ForwardRequestsScreen
import com.emfitsolutions.gopreach.ui.screens.pipeline.PipelineScreen
import com.emfitsolutions.gopreach.ui.screens.pipeline.PublisherForwardRequestsScreen
import com.emfitsolutions.gopreach.ui.screens.pipeline.HouseHolderRecordsScreen
import com.emfitsolutions.gopreach.ui.screens.pipeline.PublisherAssignmentScreen
import com.emfitsolutions.gopreach.ui.screens.bibletext.BibleTextRecordScreen
import com.emfitsolutions.gopreach.ui.screens.preachingtime.PreachingTimeRecordScreen
import com.emfitsolutions.gopreach.ui.screens.monthlyreport.MonthlyReportScreen
import com.emfitsolutions.gopreach.ui.screens.login.LoginScreen
import com.emfitsolutions.gopreach.ui.screens.publishers.ManagePublishersScreen
import com.emfitsolutions.gopreach.ui.screens.announcements.AnnouncementsScreen
import com.emfitsolutions.gopreach.ui.screens.meetingassignments.MeetingAssignmentsScreen
import com.emfitsolutions.gopreach.ui.screens.meetingassignments.MyAssignmentsScreen
import com.emfitsolutions.gopreach.ui.screens.groupchat.GroupChatListScreen
import com.emfitsolutions.gopreach.ui.screens.groupchat.GroupChatScreen
import com.emfitsolutions.gopreach.ui.screens.settings.SettingsScreen
import com.emfitsolutions.gopreach.ui.screens.sharelocation.ShareLocationScreen
import com.emfitsolutions.gopreach.ui.screens.territories.TerritoryMapScreen
import com.emfitsolutions.gopreach.ui.screens.userlogs.UserLogsScreen
import com.emfitsolutions.gopreach.ui.screens.circuit.CircuitAssignmentMigrationScreen
import com.emfitsolutions.gopreach.ui.screens.circuit.CircuitCodesScreen
import com.emfitsolutions.gopreach.ui.screens.circuit.CircuitCongregationOverviewScreen
import com.emfitsolutions.gopreach.ui.screens.circuit.CircuitCongregationsScreen
import com.emfitsolutions.gopreach.ui.screens.circuit.CircuitDashboardScreen
import com.emfitsolutions.gopreach.ui.screens.circuit.CircuitLeadersScreen
import com.emfitsolutions.gopreach.ui.screens.circuit.CircuitPublishersScreen
import com.emfitsolutions.gopreach.ui.screens.circuit.CircuitReportScreen
import com.emfitsolutions.gopreach.ui.screens.circuit.CircuitScopeStore
import com.emfitsolutions.gopreach.ui.screens.circuit.CircuitManagementScreen
import com.emfitsolutions.gopreach.ui.screens.circuit.CircuitOverseerAccountsScreen
import com.emfitsolutions.gopreach.ui.screens.circuit.CircuitOverseerFormScreen
import com.emfitsolutions.gopreach.ui.screens.circuit.NoAccessScreen
import com.emfitsolutions.gopreach.ui.screens.users.AddEditUserScreen
import com.emfitsolutions.gopreach.ui.screens.users.ManageUsersScreen
import com.emfitsolutions.gopreach.data.model.Permission
import com.emfitsolutions.gopreach.data.model.ScopeType

/**
 * Root navigation graph. Routing between Login / forced-
 * password-change / the Admin or Publisher home is reactive, driven off
 * [SessionViewModel] (backed by [com.emfitsolutions.gopreach.domain.UserSession])
 * rather than one-off nav calls, so a session change from *any* source —
 * sign-in, sign-out, a password change completing, or Firebase restoring a
 * persisted login on app start — always lands on the right screen. There is
 * no role selection: an account holding several roles is ONE session whose
 * permissions are the union of its roles (see [SessionState.consolidatedAdminRoles]);
 * anyone with a Publisher category lands on the Publisher Main Form, with the
 * modules of their other roles in its side panel.
 */
@Composable
fun GoPreachNavGraph(
    navController: NavHostController = rememberNavController(),
    sessionViewModel: SessionViewModel = koinViewModel(),
) {
    val session by sessionViewModel.state.collectAsStateWithLifecycle()
    val currentPersonId = session.person?.id.orEmpty()
    // Unified multi-role account: there is no role to choose. [currentRole] is the most senior Admin-track role (it scopes the
    // congregation / group), and [heldRoles] is every Admin-track role consolidated into this one session (same congregation only), so a
    // permission held through ANY of them is honoured - never by Super-Admin-style widening across congregations.
    val currentRole = session.activeAdminRole
    val heldRoles = session.consolidatedAdminRoles.toSet()
    // The congregation the *active* role is scoped to (spec §3 permission
    // matrix: "Own congregation" everywhere except Super-Admin's "All").
    // Bug fix history ("the publisher cannot see other publisher in shared
    // location... under the same congregation"): this used to be its own
    // independent firstOrNull scan over every RoleAssignment (first missing
    // an ACTIVE filter entirely, then merely disagreeing with whichever role
    // was picked as "current") — now derived from the exact same
    // session.activeRoleAssignment [currentRole] itself comes from, so the
    // two can never disagree about which role is actually driving this
    // session.
    val activeAssignment = session.activeRoleAssignment
    val ownCongregationId = activeAssignment?.takeIf {
        (it.resolvedRoleTypeOrNull() as? RoleType.Admin)?.role in setOf(AdminRole.ADMIN_PER_CONGREGATION, AdminRole.COORDINATOR_ELDER, AdminRole.SERVICE_OVERSEER, AdminRole.SECRETARY, AdminRole.MINISTERIAL_SERVANT)
    }?.congregationId
    // A Regular Elder's own group (spec §3: their CRUD/view scope is "own group", not congregation-wide).
    val ownGroupAssignment = activeAssignment?.takeIf {
        (it.resolvedRoleTypeOrNull() as? RoleType.Admin)?.role == AdminRole.REGULAR_ELDER
    }
    // A Publisher's own group/congregation (spec §6.1: publishers share within, and only see, their own group). Held alongside any
    // Admin-track role: an Elder who is also a Pioneer still shares their own location and has their own Publisher records.
    val ownPublisherAssignment = session.publisherAssignment

    // Capture Coordinate (the Find Location screen and the Publisher's Coordinate tab): who may enroll a found coordinate, and how.
    // Publisher: enrolls to themselves. Admin-track roles (own congregation, or a Regular Elder's own group's congregation): enroll then
    // ASSIGN PUBLISHER. Super-Admin: picks a congregation first.
    val captureEnrollmentAccess = FindLocationEnrollmentAccess(
        isPublisher = ownPublisherAssignment != null,
        isSuperAdmin = AdminRole.SUPER_ADMIN in heldRoles,
        congregationId = ownPublisherAssignment?.congregationId ?: ownCongregationId ?: ownGroupAssignment?.congregationId,
        groupId = ownGroupAssignment?.groupId,
        // Unassigned House Holders are encoded by an FS Group's Overseer, Servant or Assistant (and the congregation-wide managers).
        canEncodeUnassigned = heldRoles anyIn setOf(AdminRole.SUPER_ADMIN, AdminRole.ADMIN_PER_CONGREGATION, AdminRole.COORDINATOR_ELDER, AdminRole.SERVICE_OVERSEER, AdminRole.SECRETARY) ||
            com.emfitsolutions.gopreach.ui.screens.groupmodules.officerSlotOf(currentPersonId, ownPublisherAssignment?.congregationId ?: ownCongregationId ?: ownGroupAssignment?.congregationId, session.groups) != null,
    )

    val targetRoute = when {
        session.isLoading -> null
        !session.isSignedIn -> Destinations.LOGIN
        session.requiresPasswordChange -> Destinations.FORCED_PASSWORD_CHANGE
        session.isActivePublisherRole -> Destinations.PUBLISHER_HOME
        else -> Destinations.ADMIN_HOME // an Admin-track active role, and "no role at all" (shows an empty-state shell)
    }

    // Deleted Records: with automatic permanent deletion switched on, sweep what has outlived its retention when
    // someone signs in and every few hours while the app stays open. Only what this user manages is touched, and
    // nothing before its calculated date; with the setting off this does nothing.
    val trashMaintenance: com.emfitsolutions.gopreach.ui.screens.deletedrecords.DeletedRecordsViewModel = koinViewModel()
    LaunchedEffect(currentPersonId, currentRole, ownCongregationId) {
        if (currentPersonId.isBlank()) return@LaunchedEffect
        val access = com.emfitsolutions.gopreach.ui.screens.deletedrecords.DeletedRecordsAccess(
            personId = currentPersonId,
            isSuperAdmin = AdminRole.SUPER_ADMIN in heldRoles,
            manageableCongregationId = if (heldRoles anyIn setOf(
                    AdminRole.ADMIN_PER_CONGREGATION, AdminRole.COORDINATOR_ELDER, AdminRole.SERVICE_OVERSEER, AdminRole.SECRETARY,
                )
            ) ownCongregationId else null,
        )
        while (true) {
            trashMaintenance.purgeExpired(access)
            kotlinx.coroutines.delay(6L * 60 * 60 * 1000)
        }
    }

    // "Enable Biometric Login?" — offered once, right after a password sign-in.
    com.emfitsolutions.gopreach.ui.screens.login.BiometricEnrollmentOfferHost(
        signedIn = session.isSignedIn && !session.requiresPasswordChange,
    )

    LaunchedEffect(targetRoute) {
        if (targetRoute != null && navController.currentDestination?.route != targetRoute) {
            navController.navigate(targetRoute) {
                popUpTo(0) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    // Spec §9 — a Super-Admin deactivating/suspending someone mid-session must
    // actually end that session, not just block their *next* sign-in attempt.
    LaunchedEffect(session.isAccountBlocked) {
        if (session.isAccountBlocked) sessionViewModel.signOut()
    }

    // "If the receiving Publisher downloads and taps the exported file, it
    // will automatically import to his device" — once a Publisher is signed
    // in, jump straight to My Bible Text Record so
    // [com.emfitsolutions.gopreach.ui.screens.bibletext.BibleTextRecordScreen]
    // (the only place with both the Publisher's id and their existing
    // Events) can pick up and run the import. Re-armed on every sign-in
    // (not just app cold start), so a file tapped while already logged out
    // still imports right after the Publisher logs in.
    LaunchedEffect(currentPersonId) {
        if (currentPersonId.isNotBlank()) {
            IncomingBibleTextImportHolder.uri.collect { uri ->
                if (uri != null) navController.navigate(Destinations.MY_BIBLE_TEXT_RECORD)
            }
        }
    }

    // Spec §14 system messages — each keyed on the signed-in person's own id,
    // so it fires once per sign-in (a value that only exists while
    // [session.person] is non-null) rather than on every later
    // recomposition/role-assignment update.
    val showSessionToast = rememberActionToast()
    // Saved with the instance state, so a rotation or any other rebuild of the screen never repeats the welcome message.
    val welcomedPersonId = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf<String?>(null) }
    LaunchedEffect(session.person?.id) {
        val person = session.person
        if (person != null && welcomedPersonId.value != person.id) {
            welcomedPersonId.value = person.id
            showSessionToast("Login successful. Welcome, ${person.fullName}.")
        }
    }
    LaunchedEffect(session.person?.id, session.isLoading) {
        if (!session.isLoading && session.person != null && session.roleOptions.isEmpty()) {
            showSessionToast("Your account does not have an active role assigned. Please contact the administrator.")
        }
    }

    // Circuit Overseer / custom users (spec §5-§8) carry no built-in scope —
    // everything they may see comes from their UserAccessGrant instead.
    val grant = session.grant
    // Circuit screens: a Circuit Overseer sees their own circuit; the Super-Admin sees the circuit chosen in Circuit Overseer Management.
    val isCircuitViewer = currentRole == AdminRole.CIRCUIT_OVERSEER || AdminRole.SUPER_ADMIN in heldRoles
    val circuitScope = CircuitScopeStore.scopeFor(AdminRole.SUPER_ADMIN in heldRoles, currentPersonId)
    val canManageUsers = AdminRole.SUPER_ADMIN in heldRoles ||
        (grant?.resolvedPermissions?.contains(Permission.MANAGE_USERS) == true)
    // Account Management spec §5 permission matrix — same four (well, five,
    // counting SECRETARY alongside SERVICE_OVERSEER per this app's existing
    // convention) built-in roles the spec's own §10 tree lists; Regular
    // Elder/Ministerial Servant/Publisher/Circuit Overseer never see this
    // tile, matching the spec's explicit account-type table.
    val canManageCreditHourCategories = AdminRole.SUPER_ADMIN in heldRoles || AdminRole.ADMIN_PER_CONGREGATION in heldRoles
    val canManageAccountCredentials =AdminRole.SUPER_ADMIN in heldRoles ||
        AdminRole.ADMIN_PER_CONGREGATION in heldRoles ||
        AdminRole.COORDINATOR_ELDER in heldRoles ||
        AdminRole.SERVICE_OVERSEER in heldRoles ||
        AdminRole.SECRETARY in heldRoles

    // The Admin Main Form's tab strip: a tab goes to its module (or back to Home) without piling screens on the back stack.
    androidx.compose.runtime.SideEffect {
        com.emfitsolutions.gopreach.ui.components.AdminTabsStore.navigate = { tab ->
            navController.navigate(tab.route) {
                popUpTo(Destinations.ADMIN_HOME) { inclusive = false }
                launchSingleTop = true
            }
        }
    }

    // The Circuit Overseer's tab strip: a tab goes to its module without piling screens on the back stack.
    androidx.compose.runtime.SideEffect {
        com.emfitsolutions.gopreach.ui.components.CircuitTabsStore.navigate = { tab ->
            navController.navigate(tab.route) {
                popUpTo(Destinations.ADMIN_HOME) { inclusive = false }
                launchSingleTop = true
            }
        }
    }

    // The Circuit Overseer's Home icon: back to the main form (everything opened from it is closed).
    androidx.compose.runtime.SideEffect {
        com.emfitsolutions.gopreach.ui.components.CircuitTabsStore.goHome = {
            if (!navController.popBackStack(Destinations.ADMIN_HOME, false)) navController.navigate(Destinations.ADMIN_HOME) { launchSingleTop = true }
        }
    }

    androidx.compose.runtime.SideEffect {
        com.emfitsolutions.gopreach.ui.screens.security.SecurityNav.open = { navController.navigate(Destinations.SECURITY) { launchSingleTop = true } }
    }

    // Each person's own homepage: the Publisher main form or the Admin one. Every main form's "Back to Homepage" goes there.
    val homeRoute = if (session.isActivePublisherRole) Destinations.PUBLISHER_HOME else Destinations.ADMIN_HOME
    com.emfitsolutions.gopreach.ui.components.MotherFormHomeHost(navController, homeRoute) {
    NavHost(navController = navController, startDestination = Destinations.LOGIN) {
        composable(Destinations.LOGIN) { entry ->
            // The username "Set up my account" just created comes back here once, and the form is filled in with it.
            val setupUsername by entry.savedStateHandle.getStateFlow<String?>("setupUsername", null).collectAsStateWithLifecycle()
            LoginScreen(
                onForgotPasswordClick = { navController.navigate(Destinations.FORGOT_PASSWORD) },
                onSignedIn = { /* routing handled reactively above */ },
                onSetUpAccountClick = { navController.navigate(Destinations.ACCOUNT_SETUP) },
                setupUsername = setupUsername,
                onSetupUsernameUsed = { entry.savedStateHandle["setupUsername"] = null },
            )
        }
        composable(Destinations.ACCOUNT_SETUP) {
            com.emfitsolutions.gopreach.ui.screens.auth.AccountSetupScreen(
                onBack = { navController.popBackStack() },
                onDone = { username ->
                    navController.previousBackStackEntry?.savedStateHandle?.set("setupUsername", username)
                    navController.popBackStack()
                },
            )
        }
        composable(Destinations.ABOUT) {
            AboutScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.FORGOT_PASSWORD) {
            ForgotPasswordScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.FORCED_PASSWORD_CHANGE) {
            ForcedPasswordChangeScreen(onCompleted = { /* routing handled reactively above */ })
        }
        composable(Destinations.ADMIN_HOME) {
            AdminHomeScreen(
                // No Admin<->Publisher switch: one unified account, see GoPreachNavGraph's doc comment.
                onSwitchToPublisher = null,
                canManageUsers = canManageUsers,
                canManageAccountCredentials = canManageAccountCredentials,
                // Side panel/dashboard-tile navigation always sits directly on
                // top of the Main Form, never chained onto whichever menu
                // screen happened to be open before it — tapping Groups then
                // (without backing out) Publishers used to push both onto the
                // stack, so Back from Publishers went to Groups, then Back
                // again all the way past Home to the exit-confirmation/sign-
                // out path, reading as "closing everything" instead of
                // returning to the Main Form. popUpTo(ADMIN_HOME) here drops
                // any such in-between menu screen first, so Back from any one
                // of them always lands on the Main Form in a single step.
                onNavigate = { route ->
                    navController.navigate(route) {
                        launchSingleTop = true
                        popUpTo(Destinations.ADMIN_HOME) { inclusive = false }
                    }
                },
            )
        }
        composable(Destinations.PUBLISHER_HOME) {
            PublisherHomeScreen(
                // See ADMIN_HOME's own onSwitchToPublisher comment — retired
                // the same way, for the same reason.
                onSwitchToAdmin = null,
                captureEnrollmentAccess = captureEnrollmentAccess,
                onNavigate = { route -> navController.navigate(route) },
                canManageCreditHourCategories = canManageCreditHourCategories,
            )
        }

        composable(Destinations.ENROLL_CONGREGATION) {
            CongregationEnrollmentScreen(
                currentPersonId = currentPersonId,
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() },
            )
        }
        // Circuit Overseer: Congregation Management. The screens are for the Circuit Overseer only; the server enforces it again on every request.
        composable(Destinations.CO_CONGREGATIONS) {
            if (currentRole != AdminRole.CIRCUIT_OVERSEER) {
                NoAccessScreen(onBack = { navController.popBackStack() })
            } else {
                com.emfitsolutions.gopreach.ui.screens.circuit.CoCongregationsScreen(
                    onBack = { navController.popBackStack() },
                    onAdd = { navController.navigate(Destinations.CO_ENROLL_CONGREGATION) },
                )
            }
        }
        composable(Destinations.CO_ENROLL_CONGREGATION) {
            if (currentRole != AdminRole.CIRCUIT_OVERSEER) {
                NoAccessScreen(onBack = { navController.popBackStack() })
            } else {
                CongregationEnrollmentScreen(
                    currentPersonId = currentPersonId,
                    coMode = true,
                    onBack = { navController.popBackStack() },
                    onSaved = { navController.popBackStack() },
                )
            }
        }
        composable(Destinations.ENROLL_ADMIN) {
            AdminEnrollmentScreen(
                currentPersonId = currentPersonId,
                onBack = { navController.popBackStack() },
                onDone = { navController.popBackStack() },
            )
        }
        // "Consolidate Elder, Coordinator Elder, Service Overseer and
        // Secretary Enrollment" — one Add form (Regular Elder/Coordinator
        // Elder/Service Overseer/Secretary, all via checkboxes) replaces the
        // three separate ENROLL_COORDINATOR_ELDER/ENROLL_SERVICE_OVERSEER/
        // ENROLL_REGULAR_ELDER routes those used to be.
        composable(Destinations.ENROLL_ELDER) {
            EldersEnrollmentScreen(
                currentPersonId = currentPersonId,
                onBack = { navController.popBackStack() },
                onDone = { navController.popBackStack() },
            )
        }
        composable(Destinations.ENROLL_MINISTERIAL_SERVANT) {
            MinisterialServantEnrollmentScreen(
                currentPersonId = currentPersonId,
                onBack = { navController.popBackStack() },
                onDone = { navController.popBackStack() },
            )
        }
        composable(Destinations.ENROLL_PUBLISHER) {
            PublisherEnrollmentScreen(
                currentPersonId = currentPersonId,
                visibleCongregationId = if (AdminRole.SUPER_ADMIN in heldRoles) null else ownCongregationId,
                onBack = { navController.popBackStack() },
                onDone = { navController.popBackStack() },
            )
        }
        composable(Destinations.MANAGE_CONGREGATIONS) {
            ManageCongregationsScreen(
                currentPersonId = currentPersonId,
                canPermanentlyDelete = AdminRole.SUPER_ADMIN in heldRoles,
                onBack = { navController.popBackStack() },
                onAddNew = { navController.navigate(Destinations.ENROLL_CONGREGATION) },
            )
        }
        composable(Destinations.MANAGE_ADMINS) {
            ManageAdminsScreen(
                currentPersonId = currentPersonId,
                canPermanentlyDelete = AdminRole.SUPER_ADMIN in heldRoles,
                onBack = { navController.popBackStack() },
                onAddNew = { navController.navigate(Destinations.ENROLL_ADMIN) },
            )
        }
        // "Consolidate Elder, Coordinator Elder, Service Overseer and
        // Secretary Enrollment" — one Manage screen (Regular Elder,
        // Coordinator Elder, Service Overseer, and Secretary all shown
        // together, with a Role filter to narrow) replaces the three
        // separate MANAGE_COORDINATOR_ELDERS/MANAGE_SERVICE_OVERSEERS/
        // MANAGE_REGULAR_ELDERS routes those used to be. Falls back through
        // a Regular Elder's own group's congregation, same as
        // MANAGE_ANNOUNCEMENTS/etc. above, since this module now also covers
        // Regular Elder (whose own RoleAssignment carries a groupId, not a
        // congregationId, directly).
        composable(Destinations.MANAGE_ELDERS) {
            ManageEldersScreen(
                fixedCongregationId = if (AdminRole.SUPER_ADMIN in heldRoles) null else (ownCongregationId ?: ownGroupAssignment?.congregationId),
                currentPersonId = currentPersonId,
                canPermanentlyDelete = AdminRole.SUPER_ADMIN in heldRoles,
                onBack = { navController.popBackStack() },
                onAddNew = { navController.navigate(Destinations.ENROLL_ELDER) },
            )
        }
        composable(Destinations.MANAGE_MINISTERIAL_SERVANTS) {
            // Same access set as Service Overseer's own list — Super-Admin,
            // Admin, and Coordinator Elder — but with no per-congregation cap.
            ManageMinisterialServantsScreen(
                fixedCongregationId = if (AdminRole.SUPER_ADMIN in heldRoles) null else ownCongregationId,
                currentPersonId = currentPersonId,
                canPermanentlyDelete = AdminRole.SUPER_ADMIN in heldRoles,
                onBack = { navController.popBackStack() },
                onAddNew = { navController.navigate(Destinations.ENROLL_MINISTERIAL_SERVANT) },
            )
        }
        composable(Destinations.BACKUP_RESTORE) {
            BackupRestoreScreen(
                currentPersonId = currentPersonId,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.USER_LOGS) {
            UserLogsScreen(
                visibleCongregationId = if (AdminRole.SUPER_ADMIN in heldRoles) null else ownCongregationId,
                canDelete = AdminRole.SUPER_ADMIN in heldRoles,
                onBack = { navController.popBackStack() },
            )
        }
        // Approval Requests (from the notification bell): the server lists only the requests this person may decide, so every signed-in role may open it.
        composable(Destinations.LINK_REQUESTS) {
            com.emfitsolutions.gopreach.ui.screens.security.LinkRequestsScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.ACCOUNT_MANAGEMENT) {
            // An FS Group officer who is not a congregation-wide manager manages the sign-in of the plain publishers of their own group only.
            val accountCongregation = ownCongregationId ?: ownPublisherAssignment?.congregationId ?: ownGroupAssignment?.congregationId
            val accountOfficer = com.emfitsolutions.gopreach.ui.screens.groupmodules.officerSlotOf(currentPersonId, accountCongregation, session.groups)
            AccountManagementScreen(
                actingRole = currentRole,
                actingCongregationId = accountCongregation,
                officerGroupId = accountOfficer?.group?.id,
                currentPersonId = currentPersonId,
                onBack = { navController.popBackStack() },
                onCreateAccount = { navController.navigate(it) },
                onOpenCircuitAccounts = if (AdminRole.SUPER_ADMIN in heldRoles) ({ navController.navigate(Destinations.MANAGE_CIRCUIT_OVERSEERS) }) else null,
                onOpenRestrictedUsers = if (canManageUsers) ({ navController.navigate(Destinations.MANAGE_USERS) }) else null,
            )
        }
        composable(Destinations.CREDIT_HOUR_CATEGORIES) {
            // Super-Admin / Admin only (same pair the Side Panel/Admin tile
            // already gated the link on) — enforced here too so a Publisher
            // can never reach the management CRUD, even by a direct route.
            if (canManageCreditHourCategories) {
                CreditHourCategoriesScreen(onBack = { navController.popBackStack() })
            } else {
                LaunchedEffect(Unit) { navController.popBackStack() }
            }
        }
        composable(Destinations.CONTACT_RECORD) {
            // Super-Admin sees every congregation; Coordinator Elder is
            // scoped via ownCongregationId, Regular Elder via
            // ownGroupAssignment's own congregationId — same fallback chain
            // DASHBOARD_REPORTS/REPORTS already use for this exact pair of
            // roles.
            ContactRecordScreen(
                visibleCongregationId = if (AdminRole.SUPER_ADMIN in heldRoles) null else (ownCongregationId ?: ownGroupAssignment?.congregationId),
                onBack = { navController.popBackStack() },
            )
        }
        // Spec §15 — read-only, scoped interested-people list
        // above for Admin/Coordinator Elder/Service Overseer/Regular Elder.
        // [ownGroupAssignment]'s congregationId falls back the same way every
        // other `visibleCongregationId` call site in this file already does;
        // [groupId] stays null for every scope wider than "own Group" (see
        // [ElderInterestedRecordsScreen]'s own null-means-no-narrowing convention).
        composable(Destinations.SCOPED_INTERESTED_RECORDS) {
            // Circuit Overseer: a congregation is chosen first, every time (see CircuitHouseHolderRecordsScreen).
            if (currentRole == AdminRole.CIRCUIT_OVERSEER) {
                com.emfitsolutions.gopreach.ui.screens.circuit.CircuitHouseHolderRecordsScreen(currentPersonId = circuitScope, onBack = { navController.popBackStack() })
                return@composable
            }
            // Super-Admin: every congregation (null). Circuit Overseer: the congregations assigned on their grant
            // (null when the grant covers all). Everyone else: their own congregation only.
            HouseHolderRecordsScreen(
                congregationIds = when (currentRole) {
                    AdminRole.SUPER_ADMIN -> null
                    AdminRole.CIRCUIT_OVERSEER ->
                        if (grant?.resolvedScopeType == ScopeType.ALL_CONGREGATIONS) null else grant?.scopeCongregationIds?.toSet().orEmpty()
                    else -> setOfNotNull(ownCongregationId ?: ownGroupAssignment?.congregationId)
                },
                groupId = ownGroupAssignment?.groupId,
                onBack = { navController.popBackStack() },
            )
        }
        // "House Holder Visit History" — Super-Admin (every authorized
        // congregation, null) and Publisher (their own congregation) only,
        // per that module's own spec; the drawer/tile entries below are
        // gated the same way, but this is the actual scoping boundary.
        composable(Destinations.HOUSEHOLDER_VISIT_HISTORY) {
            // Bug fix ("Admin and other authorized non-Super Admin users...
            // must only be able to view House Holder Visit History records
            // belonging to their assigned congregation"): this used to pass
            // only `ownPublisherAssignment?.congregationId`, which is null
            // for every Admin-track role and Regular Elder (none of them
            // hold a Publisher assignment) — so Admin/Coordinator Elder/
            // Service Overseer/Secretary/Ministerial Servant/Regular Elder
            // all silently fell through to `null`, the exact same "every
            // congregation" scope Super-Admin gets. Now mirrors the same
            // `ownCongregationId ?: ownGroupAssignment?.congregationId ?:
            // ownPublisherAssignment?.congregationId` resolution every other
            // congregation-scoped screen in this nav graph already uses.
            com.emfitsolutions.gopreach.ui.screens.householdervisithistory.HouseholderVisitHistoryScreen(
                congregationId = if (AdminRole.SUPER_ADMIN in heldRoles) null else (ownCongregationId ?: ownGroupAssignment?.congregationId ?: ownPublisherAssignment?.congregationId),
                currentPersonId = currentPersonId,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.MANAGE_PUBLISHERS) {
            ManagePublishersScreen(
                currentPersonId = currentPersonId,
                visibleCongregationId = if (AdminRole.SUPER_ADMIN in heldRoles) null else ownCongregationId,
                canPermanentlyDelete = AdminRole.SUPER_ADMIN in heldRoles,
                onBack = { navController.popBackStack() },
                onAddNew = { navController.navigate(Destinations.ENROLL_PUBLISHER) },
                canManageCredentials = canManageAccountCredentials,
            )
        }
        composable(Destinations.MANAGE_GROUPS) {
            // Highest scope across ALL the user's roles, not only the one picked at login.
            val groupScope = com.emfitsolutions.gopreach.domain.GroupAccessScope.resolve(session.person, session.roleAssignments)
            ManageGroupsScreen(
                fixedCongregationId = when (groupScope) {
                    is com.emfitsolutions.gopreach.domain.GroupAccessScope.AllCongregations -> null
                    is com.emfitsolutions.gopreach.domain.GroupAccessScope.Congregation -> groupScope.congregationId
                    is com.emfitsolutions.gopreach.domain.GroupAccessScope.OwnGroup -> groupScope.congregationId
                    else -> ownCongregationId
                },
                currentPersonId = currentPersonId,
                scope = groupScope.takeIf { it.canOpen },
                canPermanentlyDelete = AdminRole.SUPER_ADMIN in heldRoles,
                onBack = { navController.popBackStack() },
            )
        }
        // Territory Assignment opens the FS Group assignment screen directly (no hub, no Per Publisher Assignment).
        composable(Destinations.MANAGE_TERRITORY_ASSIGNMENTS) {
            TerritoryAssignmentsScreen(
                fixedCongregationId = ownCongregationId,
                currentPersonId = currentPersonId,
                onBack = { navController.popBackStack() },
                // The wizard itself offers a Congregation picker (Super-Admin
                // only, Add only) as its own first step — nothing from this
                // dashboard needs to pre-select one for Add.
                onAddNew = { navController.navigate("territory_assignment_wizard/new/new/new") },
                // Edit addresses a Group's whole territory within one
                // province (not a single assignment id — see
                // Destinations.TERRITORY_ASSIGNMENT_WIZARD's own comment);
                // the dashboard already knows this row's congregationId.
                onEdit = { congregationId, groupId, provinceId ->
                    navController.navigate("territory_assignment_wizard/$congregationId/$groupId/$provinceId")
                },
            )
        }
        composable(
            route = Destinations.TERRITORY_ASSIGNMENT_WIZARD,
            arguments = listOf(
                navArgument("congregationId") { type = NavType.StringType },
                navArgument("groupId") { type = NavType.StringType },
                navArgument("provinceId") { type = NavType.StringType },
            ),
        ) { backStackEntry ->
            val rawCongregationId = backStackEntry.arguments?.getString("congregationId")
            val rawGroupId = backStackEntry.arguments?.getString("groupId")
            val rawProvinceId = backStackEntry.arguments?.getString("provinceId")
            TerritoryAssignmentWizardScreen(
                congregationIdArg = rawCongregationId?.takeIf { it != "new" },
                groupIdArg = rawGroupId?.takeIf { it != "new" },
                provinceIdArg = rawProvinceId?.takeIf { it != "new" }?.toIntOrNull(),
                fixedCongregationId = ownCongregationId,
                currentPersonId = currentPersonId,
                onDone = { navController.popBackStack() },
            )
        }
        composable(
            route = Destinations.MANAGE_TERRITORIES,
            arguments = listOf(
                navArgument("focusLat") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("focusLng") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("focusName") { type = NavType.StringType; nullable = true; defaultValue = null },
            ),
        ) { backStackEntry ->
            // "Clicking coordinates should open the Territory Map centered
            // on the Publisher's latest location" — Share Location's own
            // "open in Territory Map" action is the only caller that ever
            // supplies these (see Destinations.territoryMapFocusedOn); every
            // plain Territory Map entry point (side panel, dashboard tiles)
            // navigates to MANAGE_TERRITORIES_BASE, which leaves all three
            // null here, and the screen behaves exactly as before.
            val focusLat = backStackEntry.arguments?.getString("focusLat")?.toDoubleOrNull()
            val focusLng = backStackEntry.arguments?.getString("focusLng")?.toDoubleOrNull()
            val focusName = backStackEntry.arguments?.getString("focusName")
            // "Territory Module will be a map of location of every Search,
            // Interested, Return Visit, Bible Study" — no CRUD anymore, see
            // TerritoryMapScreen's own doc comment (always view-only, so a
            // Publisher reaching this route needs no separate readOnly flag
            // — there's nothing to edit or delete in the first place).
            // Falls back through a Regular Elder's own group's congregation,
            // then a Publisher's own congregation (see ownGroupAssignment/
            // ownPublisherAssignment above) — `ownCongregationId` alone is
            // null for both of them, and null here means "every
            // congregation," same fix as MANAGE_ANNOUNCEMENTS/
            // GROUP_CHAT_SETTING already use. Explicit Super-Admin check
            // first (also null in ownCongregationId) so they still see every
            // congregation regardless of any other assignment they might
            // also hold.
            TerritoryMapScreen(
                fixedCongregationId = if (AdminRole.SUPER_ADMIN in heldRoles) {
                    null
                } else {
                    ownCongregationId ?: ownGroupAssignment?.congregationId ?: ownPublisherAssignment?.congregationId
                },
                currentPersonId = currentPersonId,
                focusLat = focusLat,
                focusLng = focusLng,
                focusName = focusName,
                // Circuit Overseer: view-only, and only the congregations on their own grant.
                allowedCongregationIds = if (currentRole == AdminRole.CIRCUIT_OVERSEER && grant?.resolvedScopeType != ScopeType.ALL_CONGREGATIONS) {
                    grant?.scopeCongregationIds?.toSet().orEmpty()
                } else null,
                readOnly = currentRole == AdminRole.CIRCUIT_OVERSEER,
                onBack = { navController.popBackStack() },
            )
        }
        // "Group Chat Setting" module (spec §2-6) — canManage/fixedCongregationId
        // follow the exact same convention as every other Manage screen here
        // (visibleCongregationId == null means Super-Admin's "all
        // congregations"); the real enforcement for who may create/manage a
        // group chat still lives server-side in docs/legacy-firebase/firestore.rules'
        // canManageGroupChatsFor, since a UI value alone is never trusted for
        // that (spec §17).
        val canManageGroupChats = AdminRole.SUPER_ADMIN in heldRoles || AdminRole.ADMIN_PER_CONGREGATION in heldRoles || AdminRole.COORDINATOR_ELDER in heldRoles || AdminRole.SERVICE_OVERSEER in heldRoles || AdminRole.SECRETARY in heldRoles
        val activeRoleLabel = currentRole?.displayLabel() ?: if (ownPublisherAssignment != null) "Publisher" else "Member"
        composable(Destinations.GROUP_CHAT_SETTING) {
            GroupChatListScreen(
                currentPersonId = currentPersonId,
                canManage = canManageGroupChats,
                fixedCongregationId = if (AdminRole.SUPER_ADMIN in heldRoles) null else ownCongregationId,
                onBack = { navController.popBackStack() },
                onOpenGroupChat = { chatId -> navController.navigate(Destinations.groupChatDetail(chatId)) },
            )
        }
        composable(
            Destinations.GROUP_CHAT_DETAIL,
            arguments = listOf(navArgument("groupChatId") { type = NavType.StringType }),
        ) { backStackEntry ->
            val groupChatId = backStackEntry.arguments?.getString("groupChatId").orEmpty()
            GroupChatScreen(
                groupChatId = groupChatId,
                currentPersonId = currentPersonId,
                currentPersonName = session.person?.fullName ?: "—",
                currentPersonRoleLabel = activeRoleLabel,
                canManageSettings = canManageGroupChats,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.DELETED_RECORDS) {
            com.emfitsolutions.gopreach.ui.screens.deletedrecords.DeletedRecordsScreen(
                access = com.emfitsolutions.gopreach.ui.screens.deletedrecords.DeletedRecordsAccess(
                    personId = currentPersonId,
                    isSuperAdmin = AdminRole.SUPER_ADMIN in heldRoles,
                    manageableCongregationId = if (heldRoles anyIn setOf(
                            AdminRole.ADMIN_PER_CONGREGATION, AdminRole.COORDINATOR_ELDER, AdminRole.SERVICE_OVERSEER, AdminRole.SECRETARY,
                        )
                    ) ownCongregationId else null,
                ),
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.FIELD_SERVICE_REPORT) {
            if (currentRole == AdminRole.CIRCUIT_OVERSEER) { NoAccessScreen(onBack = { navController.popBackStack() }); return@composable }
            com.emfitsolutions.gopreach.ui.screens.fieldservicereport.FieldServiceReportScreen(
                // What the ACTIVE role may do with publishers' records here: the whole congregation, one FS Group, or nothing (view only).
                recordScope = com.emfitsolutions.gopreach.domain.recordScopeOf(session),
                activeRoleLabel = session.activeRoleLabel,
                currentRole = currentRole,
                canSendToCircuit = heldRoles anyIn setOf(
                    AdminRole.SUPER_ADMIN, AdminRole.ADMIN_PER_CONGREGATION, AdminRole.COORDINATOR_ELDER, AdminRole.SERVICE_OVERSEER, AdminRole.SECRETARY,
                ),
                fixedCongregationId = if (AdminRole.SUPER_ADMIN in heldRoles) null else (ownCongregationId ?: ownGroupAssignment?.congregationId),
                // Circuit Overseer: the picker lists only the congregations on their own grant (an ALL_CONGREGATIONS
                // grant has no list, so no restriction). Any other role keeps exactly the behavior it always had.
                allowedCongregationIds = if (currentRole == AdminRole.CIRCUIT_OVERSEER && grant?.resolvedScopeType != ScopeType.ALL_CONGREGATIONS) {
                    grant?.scopeCongregationIds?.toSet().orEmpty()
                } else null,
                currentPersonId = currentPersonId,
                // Lock / Unlock a publisher's report: same role set the old Publisher Reports module allowed.
                // Congregation-wide roles, or a group role (limited to its own FS Group). A Regular Elder with no group role manages nothing here.
                canManageLocks = heldRoles anyIn setOf(
                    AdminRole.SUPER_ADMIN, AdminRole.ADMIN_PER_CONGREGATION, AdminRole.COORDINATOR_ELDER,
                    AdminRole.SERVICE_OVERSEER, AdminRole.SECRETARY,
                ) || session.isGroupRole,
                onOpenSnapshots = if (com.emfitsolutions.gopreach.ui.components.AdminCapabilities.of(session).canOpenSnapshots) ({ navController.navigate(Destinations.MONTHLY_SNAPSHOTS) }) else null,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.DASHBOARD_REPORTS) {
            // Spec §6: this is the actual security boundary, not the screen —
            // Super-Admin sees every congregation (null); everyone else gets a
            // fixed set they cannot escape by any parameter this screen exposes.
            val visibleCongregationIds: Set<String>? = when {
                AdminRole.SUPER_ADMIN in heldRoles -> null
                currentRole == AdminRole.CIRCUIT_OVERSEER ->
                    if (grant?.resolvedScopeType == ScopeType.ALL_CONGREGATIONS) null else grant?.scopeCongregationIds?.toSet().orEmpty()
                else -> setOfNotNull(ownCongregationId ?: ownGroupAssignment?.congregationId ?: ownPublisherAssignment?.congregationId)
            }
            DashboardReportsScreen(
                visibleCongregationIds = visibleCongregationIds,
                // "Allow the admin, super admin, coordinator elder, service
                // overseer to export the report to PDF or Excel" — exactly
                // these four roles, not the wider set that can merely view
                // this screen (Regular Elder/Ministerial Servant included).
                canExport = AdminRole.SUPER_ADMIN in heldRoles || AdminRole.ADMIN_PER_CONGREGATION in heldRoles ||
                    AdminRole.COORDINATOR_ELDER in heldRoles || AdminRole.SERVICE_OVERSEER in heldRoles || AdminRole.SECRETARY in heldRoles,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.MANAGE_ANNOUNCEMENTS) {
            // "Announcement Module" — Super-Admin (any congregation), Admin/
            // Coordinator Elder (own congregation only) can create/edit/
            // delete. The notification balloon's "New Announcement [All]"
            // item also deep-links Service Overseer/Regular Elder/
            // Ministerial Servant here now — same screen, but read-only for
            // them, since they were never in the managing set (matches
            // AnnouncementsScreen's Publisher `readOnly = true` usage below).
            val canManageAnnouncementsHere = heldRoles anyIn setOf(
                AdminRole.SUPER_ADMIN, AdminRole.ADMIN_PER_CONGREGATION, AdminRole.COORDINATOR_ELDER,
            )
            AnnouncementsScreen(
                currentPersonId = currentPersonId,
                // Falls back to the Regular Elder's own group's congregation
                // (see `ownGroupAssignment` above) — `ownCongregationId`
                // alone is null for them, and null here means "every
                // congregation," which would leak every other congregation's
                // announcements to a Regular Elder now that this route is
                // reachable read-only from the notification balloon.
                fixedCongregationId = if (AdminRole.SUPER_ADMIN in heldRoles) null else (ownCongregationId ?: ownGroupAssignment?.congregationId),
                readOnly = !canManageAnnouncementsHere,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.PUBLISHER_ANNOUNCEMENTS) {
            // A Publisher's own read-only notification list — scoped to
            // their own congregation, opening it marks the badge seen.
            AnnouncementsScreen(
                currentPersonId = currentPersonId,
                fixedCongregationId = ownPublisherAssignment?.congregationId,
                readOnly = true,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.MEETING_ASSIGNMENTS) {
            // "Meeting Assignments" module — Coordinator Elder/Regular
            // Elder/Service Overseer/Admin (own congregation)/Super-Admin
            // (every congregation, picks one) enroll; every other role
            // reaching this route is read-only.
            val canEditMeetingAssignments = heldRoles anyIn setOf(
                AdminRole.SUPER_ADMIN, AdminRole.ADMIN_PER_CONGREGATION, AdminRole.COORDINATOR_ELDER,
                AdminRole.REGULAR_ELDER, AdminRole.SERVICE_OVERSEER, AdminRole.SECRETARY,
            )
            MeetingAssignmentsScreen(
                currentPersonId = currentPersonId,
                // Falls back through a Regular Elder's own group's
                // congregation (see MANAGE_ANNOUNCEMENTS above for the same
                // fix/reasoning).
                fixedCongregationId = if (AdminRole.SUPER_ADMIN in heldRoles) null else (ownCongregationId ?: ownGroupAssignment?.congregationId),
                readOnly = !canEditMeetingAssignments,
                canSetLanguage = heldRoles anyIn setOf(AdminRole.SUPER_ADMIN, AdminRole.ADMIN_PER_CONGREGATION),
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.MY_ASSIGNMENTS) {
            // "The publisher can see all the assignments under his name" —
            // own congregation only, matched by name across every Midweek/
            // Public Talk/Cart Assignment record on file (see
            // MeetingAssignmentsViewModel.myAssignmentsFor's doc comment).
            MyAssignmentsScreen(
                currentPersonName = session.person?.fullName ?: "—",
                congregationId = ownPublisherAssignment?.congregationId ?: ownCongregationId ?: ownGroupAssignment?.congregationId,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.EDIT_REQUESTS) {
            val editCaps = androidx.compose.runtime.remember(session.person, session.roleAssignments, session.grant, session.groups) { com.emfitsolutions.gopreach.ui.components.AdminCapabilities.of(session) }
            if (!editCaps.canOpenEditRequests) { NoAccessScreen(onBack = { navController.popBackStack() }); return@composable }
            com.emfitsolutions.gopreach.ui.screens.groupmodules.EditRequestsScreen(
                currentPersonId = currentPersonId,
                congregationId = if (AdminRole.SUPER_ADMIN in heldRoles) null else (ownPublisherAssignment?.congregationId ?: ownCongregationId ?: ownGroupAssignment?.congregationId),
                readsAll = editCaps.canReadAllSnapshots,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.MONTHLY_SNAPSHOTS) {
            val snapshotCaps = androidx.compose.runtime.remember(session.person, session.roleAssignments, session.grant, session.groups) { com.emfitsolutions.gopreach.ui.components.AdminCapabilities.of(session) }
            if (!snapshotCaps.canOpenSnapshots) { NoAccessScreen(onBack = { navController.popBackStack() }); return@composable }
            com.emfitsolutions.gopreach.ui.screens.groupmodules.MonthlySnapshotsScreen(
                currentPersonId = currentPersonId,
                currentPersonName = session.person?.fullName ?: "—",
                congregationId = if (AdminRole.SUPER_ADMIN in heldRoles) null else (ownPublisherAssignment?.congregationId ?: ownCongregationId ?: ownGroupAssignment?.congregationId),
                readsAll = snapshotCaps.canReadAllSnapshots,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.PUBLISHER_MEETING_ASSIGNMENTS) {
            // A Publisher's own read-only copy — scoped to their own
            // congregation only (spec: "the publisher will see only meeting
            // assignments under their congregation").
            MeetingAssignmentsScreen(
                currentPersonId = currentPersonId,
                fixedCongregationId = ownPublisherAssignment?.congregationId,
                readOnly = true,
                onBack = { navController.popBackStack() },
            )
        }
        composable(
            route = Destinations.EDIT_MONTHLY_REPORT,
            arguments = listOf(navArgument("targetPersonId") { type = NavType.StringType }),
        ) { backStackEntry ->
            val targetPersonId = backStackEntry.arguments?.getString("targetPersonId").orEmpty()
            MonthlyReportScreen(
                publisherPersonId = targetPersonId,
                allowEditWhenLocked = true,
                onBack = { navController.popBackStack() },
            )
        }
        composable(
            route = Destinations.SEARCHING_ROUTE,
            arguments = listOf(navArgument("personId") { type = NavType.StringType; nullable = true; defaultValue = null }),
        ) { backStackEntry ->
            PipelineScreen(
                publisherPersonId = currentPersonId,
                currentPersonId = currentPersonId,
                congregationId = ownPublisherAssignment?.congregationId.orEmpty(),
                stage = PipelineStage.SEARCHING,
                initialPersonId = backStackEntry.arguments?.getString("personId"),
                // "Allow the publisher to permanently delete their own
                // Return Visit/Bible Study/Searching record" — these three
                // routes only ever show the signed-in session's own records
                // (publisherPersonId = currentPersonId above, no elder-
                // viewing-another-publisher path exists for them), so
                // `ownPublisherAssignment != null` here safely means "this
                // is my own record," same as Super-Admin's existing
                // unrestricted access.
                canPermanentlyDelete = AdminRole.SUPER_ADMIN in heldRoles || ownPublisherAssignment != null,
                onOpenMap = { lat, lng, name -> navController.navigate(Destinations.territoryMapFocusedOn(lat, lng, name)) },
                onBack = { navController.popBackStack() },
            )
        }
        composable(
            route = Destinations.RETURN_VISIT_ROUTE,
            arguments = listOf(navArgument("personId") { type = NavType.StringType; nullable = true; defaultValue = null }),
        ) { backStackEntry ->
            PipelineScreen(
                publisherPersonId = currentPersonId,
                currentPersonId = currentPersonId,
                congregationId = ownPublisherAssignment?.congregationId.orEmpty(),
                stage = PipelineStage.RETURN_VISIT,
                canPermanentlyDelete = AdminRole.SUPER_ADMIN in heldRoles || ownPublisherAssignment != null,
                initialPersonId = backStackEntry.arguments?.getString("personId"),
                onOpenMap = { lat, lng, name -> navController.navigate(Destinations.territoryMapFocusedOn(lat, lng, name)) },
                onBack = { navController.popBackStack() },
            )
        }
        composable(
            route = Destinations.BIBLE_STUDY_ROUTE,
            arguments = listOf(navArgument("personId") { type = NavType.StringType; nullable = true; defaultValue = null }),
        ) { backStackEntry ->
            PipelineScreen(
                publisherPersonId = currentPersonId,
                currentPersonId = currentPersonId,
                congregationId = ownPublisherAssignment?.congregationId.orEmpty(),
                stage = PipelineStage.BIBLE_STUDY,
                canPermanentlyDelete = AdminRole.SUPER_ADMIN in heldRoles || ownPublisherAssignment != null,
                initialPersonId = backStackEntry.arguments?.getString("personId"),
                onOpenMap = { lat, lng, name -> navController.navigate(Destinations.territoryMapFocusedOn(lat, lng, name)) },
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.FORWARD_REQUESTS) {
            // Super-Admin/Admin/Coordinator Elder/Service Overseer keep full
            // Accept/Decline/Assign access, own congregation only for anyone
            // but Super-Admin. Regular Elder/Ministerial Servant also reach
            // this now (the notification balloon's "Incoming approval
            // request for transfer [All]" item), but view-only — same
            // "widen visibility, never widen approval authority" call as
            // Manage Publisher Reports/Announcements above.
            val canActOnForwardRequests = heldRoles anyIn setOf(
                AdminRole.SUPER_ADMIN, AdminRole.ADMIN_PER_CONGREGATION, AdminRole.COORDINATOR_ELDER, AdminRole.SERVICE_OVERSEER, AdminRole.SECRETARY,
            )
            ForwardRequestsScreen(
                congregationIds = if (AdminRole.SUPER_ADMIN in heldRoles) null else setOfNotNull(ownCongregationId ?: ownGroupAssignment?.congregationId),
                currentPersonId = currentPersonId,
                readOnly = !canActOnForwardRequests,
                // "Consolidate 'Forward Request' Modules for Super Admin" —
                // the former separate "Forward Request Module" (all
                // statuses, all-congregations filter, edit/delete) is now
                // this same screen's Super-Admin-only view; see
                // ForwardRequestsScreen's own doc comment.
                isSuperAdmin = AdminRole.SUPER_ADMIN in heldRoles,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.PUBLISHER_FORWARD_REQUESTS) {
            // A Publisher's own "FORWARD TO OTHER PUBLISHER" incoming queue —
            // scoped to themselves, not their congregation (see
            // PublisherForwardRequestsViewModel.incomingRequestsFor).
            PublisherForwardRequestsScreen(
                currentPersonId = currentPersonId,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.COMPARATIVE_REPORT) {
            // Same access set and congregation scoping as PUBLISHER_ASSIGNMENT; Super-Admin picks a congregation first.
            com.emfitsolutions.gopreach.ui.screens.reports.ComparativeReportScreen(
                fixedCongregationId = if (AdminRole.SUPER_ADMIN in heldRoles) null else (ownCongregationId ?: ownGroupAssignment?.congregationId ?: ownPublisherAssignment?.congregationId),
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.PUBLISHER_ASSIGNMENT) {
            // "Publisher Assignment" — same congregation-scoping chain as every other Admin module;
            // Super-Admin (null) picks a congregation on the screen itself. Search Coordinates reuses Find Location.
            PublisherAssignmentScreen(
                fixedCongregationId = if (AdminRole.SUPER_ADMIN in heldRoles) null else (ownCongregationId ?: ownGroupAssignment?.congregationId ?: ownPublisherAssignment?.congregationId),
                currentPersonId = currentPersonId,
                onSearchCoordinates = { navController.navigate(Destinations.FIND_LOCATION) },
                onBack = { navController.popBackStack() },
                // an FS Group officer who is not a congregation-wide manager works on their own group only
                officerGroup = if (heldRoles anyIn setOf(AdminRole.SUPER_ADMIN, AdminRole.ADMIN_PER_CONGREGATION, AdminRole.COORDINATOR_ELDER, AdminRole.SERVICE_OVERSEER, AdminRole.SECRETARY)) null
                else com.emfitsolutions.gopreach.ui.screens.groupmodules.officerSlotOf(currentPersonId, ownPublisherAssignment?.congregationId ?: ownCongregationId ?: ownGroupAssignment?.congregationId, session.groups),
            )
        }
        composable(Destinations.INCOMING_HOUSEHOLDER_ASSIGNMENTS) {
            // A Publisher's own incoming House Holder Assignment queue —
            // scoped to themselves, same convention PUBLISHER_FORWARD_REQUESTS
            // already uses.
            IncomingHouseholderAssignmentsScreen(
                currentPersonId = currentPersonId,
                currentPersonName = session.person?.fullName ?: "—",
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.PREACHING_TIME_RECORD) {
            PreachingTimeRecordScreen(
                publisherPersonId = currentPersonId,
                congregationId = ownPublisherAssignment?.congregationId,
                canPermanentlyDelete = AdminRole.SUPER_ADMIN in heldRoles,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.MY_BIBLE_TEXT_RECORD) {
            BibleTextRecordScreen(
                publisherPersonId = currentPersonId,
                currentPerson = session.person,
                onBack = { navController.popBackStack() },
            )
        }
        // Householder Records Access: a publisher's own records; an FS Group officer's own group (the screen re-checks the
        // group's officer slots itself, so a stale entry point never shows another group's records).
        composable(Destinations.MY_HOUSEHOLDER_RECORDS) {
            com.emfitsolutions.gopreach.ui.screens.householders.HouseholderRecordsScreen(
                currentPersonId = currentPersonId,
                congregationId = ownPublisherAssignment?.congregationId ?: ownCongregationId ?: ownGroupAssignment?.congregationId,
                mode = com.emfitsolutions.gopreach.domain.HouseholderRecordAccess.Mode.OWN,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.GROUP_HOUSEHOLDER_RECORDS) {
            val recordsCaps = androidx.compose.runtime.remember(session.person, session.roleAssignments, session.grant, session.groups) { com.emfitsolutions.gopreach.ui.components.AdminCapabilities.of(session) }
            // An FS Group officer opens on their group; a congregation-wide role (Admin, Coordinator Elder, Service Overseer,
            // Secretary) on the whole congregation. The screen re-checks the access itself and offers the other views allowed.
            if (!recordsCaps.isGroupOfficer && !recordsCaps.canReadAllSnapshots) { NoAccessScreen(onBack = { navController.popBackStack() }); return@composable }
            com.emfitsolutions.gopreach.ui.screens.householders.HouseholderRecordsScreen(
                currentPersonId = currentPersonId,
                congregationId = ownPublisherAssignment?.congregationId ?: ownCongregationId ?: ownGroupAssignment?.congregationId,
                mode = if (recordsCaps.isGroupOfficer) com.emfitsolutions.gopreach.domain.HouseholderRecordAccess.Mode.GROUP
                else com.emfitsolutions.gopreach.domain.HouseholderRecordAccess.Mode.CONGREGATION,
                onBack = { navController.popBackStack() },
            )
        }
        composable(
            route = Destinations.MONTHLY_REPORT_ROUTE,
            arguments = listOf(navArgument("periodMonth") { type = NavType.StringType; nullable = true; defaultValue = null }),
        ) { backStackEntry ->
            MonthlyReportScreen(
                publisherPersonId = currentPersonId,
                initialPeriodMonth = backStackEntry.arguments?.getString("periodMonth")?.toLongOrNull(),
                onBack = { navController.popBackStack() },
                onRecordActivity = { month, activityId -> navController.navigate(Destinations.recordPreachingActivity(month, activityId)) },
            )
        }
        composable(
            route = Destinations.RECORD_PREACHING_ACTIVITY,
            arguments = listOf(
                navArgument("periodMonth") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("activityId") { type = NavType.StringType; nullable = true; defaultValue = null },
            ),
        ) { backStackEntry ->
            com.emfitsolutions.gopreach.ui.screens.preachingactivity.RecordPreachingActivityScreen(
                publisherPersonId = currentPersonId,
                initialMonth = backStackEntry.arguments?.getString("periodMonth")?.toLongOrNull(),
                editActivityId = backStackEntry.arguments?.getString("activityId"),
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.SHARE_LOCATION) {
            // "SHARE LOCATION SETTINGS" spec — Super-Admin sees/configures
            // every congregation; Admin/Service Overseer/Coordinator Elder/
            // Regular Elder their own congregation (widened from "own group"
            // for Regular Elder — the new spec's access list says "Own
            // Congregation" for elders); a Publisher sees every other
            // Publisher sharing within their own congregation too ("All
            // Other Publisher in their congregation can see" — widened from
            // "own group only").
            val visibleCongregationId = when (currentRole) {
                AdminRole.SUPER_ADMIN -> null
                AdminRole.ADMIN_PER_CONGREGATION, AdminRole.COORDINATOR_ELDER, AdminRole.SERVICE_OVERSEER, AdminRole.SECRETARY -> ownCongregationId
                AdminRole.REGULAR_ELDER -> ownGroupAssignment?.congregationId
                else -> ownPublisherAssignment?.congregationId
            }
            val canManageLocationSettings = AdminRole.SUPER_ADMIN in heldRoles || heldRoles anyIn setOf(
                AdminRole.ADMIN_PER_CONGREGATION, AdminRole.COORDINATOR_ELDER, AdminRole.SERVICE_OVERSEER, AdminRole.SECRETARY, AdminRole.REGULAR_ELDER,
            )
            ShareLocationScreen(
                currentPersonId = currentPersonId,
                currentPersonName = session.person?.fullName.orEmpty(),
                visibleCongregationId = visibleCongregationId,
                canShareOwnLocation = ownPublisherAssignment != null,
                canManageLocationSettings = canManageLocationSettings,
                ownCongregationId = if (AdminRole.SUPER_ADMIN in heldRoles) null else (visibleCongregationId ?: ownCongregationId),
                onBack = { navController.popBackStack() },
                onOpenTerritoryMap = { lat, lng, name -> navController.navigate(Destinations.territoryMapFocusedOn(lat, lng, name)) },
            )
        }
        composable(Destinations.FIND_LOCATION) {
            // Publisher: enrolls to themselves. Admin-track roles (own congregation, or a
            // Regular Elder's own group's congregation): enroll then ASSIGN PUBLISHER.
            // Super-Admin: picks a congregation first. Look Around reuses the Territory
            // Map's existing focus-on-a-coordinate view and never creates a record.
            FindLocationScreen(
                currentPersonId = currentPersonId,
                enrollmentAccess = captureEnrollmentAccess,
                onLookAround = { lat, lng -> navController.navigate(Destinations.territoryMapFocusedOn(lat, lng, "Found location")) },
                onOpenRecord = { stage, id -> navController.navigate(com.emfitsolutions.gopreach.ui.screens.pipeline.ministryRecordRoute(stage, id)) },
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.VOICE_NOTES) {
            // Private to the person: their own recordings, transcripts and minutes. Open to every signed-in role.
            com.emfitsolutions.gopreach.ui.screens.voicenotes.VoiceNotesScreen(
                personId = currentPersonId,
                congregationId = ownPublisherAssignment?.congregationId ?: ownCongregationId ?: ownGroupAssignment?.congregationId ?: "",
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.OFFLINE_MAPS) {
            com.emfitsolutions.gopreach.ui.screens.offlinemaps.OfflineMapsScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.WEATHER) {
            // Open to every signed-in role. Territory places are limited to the caller's own congregation (Super Admin: all).
            WeatherScreen(
                personId = currentPersonId,
                territoryScope = TerritoryWeatherScope(
                    congregationId = ownPublisherAssignment?.congregationId ?: ownCongregationId ?: ownGroupAssignment?.congregationId,
                    allCongregations = AdminRole.SUPER_ADMIN in heldRoles,
                ),
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.CALENDAR) {
            val scope = when (currentRole) {
                AdminRole.SUPER_ADMIN -> CalendarScope.AdminTrack(congregationId = null, canEditAll = true)
                AdminRole.ADMIN_PER_CONGREGATION, AdminRole.COORDINATOR_ELDER, AdminRole.SERVICE_OVERSEER, AdminRole.SECRETARY, AdminRole.MINISTERIAL_SERVANT ->
                    CalendarScope.AdminTrack(congregationId = ownCongregationId, canEditAll = true)
                AdminRole.REGULAR_ELDER -> CalendarScope.AdminTrack(
                    congregationId = ownGroupAssignment?.congregationId,
                    canEditAll = false,
                    editableGroupId = ownGroupAssignment?.groupId,
                )
                // A Circuit Overseer/custom user is always read-only here — the
                // Calendar screen only supports one-congregation-at-a-time
                // filtering today, so a multi-congregation grant sees every
                // congregation's events rather than an unsupported partial
                // filter (still no edit access either way).
                AdminRole.CIRCUIT_OVERSEER -> CalendarScope.AdminTrack(
                    congregationId = grant?.scopeCongregationIds?.singleOrNull(),
                    canEditAll = false,
                )
                null -> CalendarScope.Publisher(
                    congregationId = ownPublisherAssignment?.congregationId,
                    groupId = ownPublisherAssignment?.groupId,
                )
            }
            CalendarScreen(
                currentPersonId = currentPersonId,
                scope = scope,
                onBack = { navController.popBackStack() },
            )
        }
        // Settings and Account Settings are ONE screen (Account | Preferences tabs) for every user; both routes open it.
        composable(Destinations.SETTINGS) {
            com.emfitsolutions.gopreach.ui.screens.settings.SettingsHubScreen(
                initialTab = 0,
                onBack = { navController.popBackStack() },
                // A changed password signs the session out (spec §1); routing back to Login happens reactively above.
                onSignedOutForPasswordChange = { },
                isPublisher = ownPublisherAssignment != null,
                onViewPublisherSchedules = if (ownPublisherAssignment != null) { { navController.navigate(Destinations.PUBLISHER_SCHEDULES) } } else null,
                onNavigateToThemeColorSettings = { navController.navigate(Destinations.THEME_COLOR_SETTINGS) },
                onOpenSecurity = { navController.navigate(Destinations.SECURITY) },
                // Settings → Data Management → Deleted Records: the roles that manage deleted records.
                currentPersonId = currentPersonId,
                showDeletedRecordsSettings = heldRoles anyIn setOf(
                    AdminRole.SUPER_ADMIN, AdminRole.ADMIN_PER_CONGREGATION, AdminRole.COORDINATOR_ELDER, AdminRole.SERVICE_OVERSEER, AdminRole.SECRETARY,
                ),
                onOpenDeletedRecords = { navController.navigate(Destinations.DELETED_RECORDS) },
            )
        }
        // "Theme Color Settings — Simplified User Experience" (spec §16) —
        // reachable both from Settings (above) and from the Control Panel
        // drawer section (see GoPreachSidePanelContent); same route either
        // way, no duplicate screen.
        composable(Destinations.THEME_COLOR_SETTINGS) {
            com.emfitsolutions.gopreach.ui.screens.settings.ThemeColorSettingsScreen(
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.SECURITY) {
            com.emfitsolutions.gopreach.ui.screens.security.SecurityScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.ADMIN_DEVICES) {
            // The server decides what is visible; the screen is only offered to the Super Admin and to the Admin of a congregation.
            if (heldRoles anyIn setOf(AdminRole.SUPER_ADMIN, AdminRole.ADMIN_PER_CONGREGATION)) {
                com.emfitsolutions.gopreach.ui.screens.security.AdminDevicesScreen(onBack = { navController.popBackStack() })
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.ADMIN_SECURITY_LOG) {
            if (AdminRole.SUPER_ADMIN in heldRoles) {
                com.emfitsolutions.gopreach.ui.screens.security.SecurityLogScreen(onBack = { navController.popBackStack() })
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.SESSION_TIMEOUT_SETTING) {
            if (AdminRole.SUPER_ADMIN in heldRoles) {
                com.emfitsolutions.gopreach.ui.screens.settings.SessionTimeoutSettingScreen(
                    currentPersonId = currentPersonId,
                    onBack = { navController.popBackStack() },
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.CONTROL_PANEL) {
            ControlPanelScreen(
                currentPersonId = currentPersonId,
                canManageLogo = AdminRole.SUPER_ADMIN in heldRoles,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destinations.ACCOUNT_SETTINGS) {
            // Kept as a route for existing links; it is the same combined screen.
            com.emfitsolutions.gopreach.ui.screens.settings.SettingsHubScreen(
                initialTab = 0,
                onBack = { navController.popBackStack() },
                onSignedOutForPasswordChange = { },
                isPublisher = ownPublisherAssignment != null,
                onViewPublisherSchedules = if (ownPublisherAssignment != null) { { navController.navigate(Destinations.PUBLISHER_SCHEDULES) } } else null,
                onNavigateToThemeColorSettings = { navController.navigate(Destinations.THEME_COLOR_SETTINGS) },
                onOpenSecurity = { navController.navigate(Destinations.SECURITY) },
                currentPersonId = currentPersonId,
                showDeletedRecordsSettings = heldRoles anyIn setOf(
                    AdminRole.SUPER_ADMIN, AdminRole.ADMIN_PER_CONGREGATION, AdminRole.COORDINATOR_ELDER, AdminRole.SERVICE_OVERSEER, AdminRole.SECRETARY,
                ),
                onOpenDeletedRecords = { navController.navigate(Destinations.DELETED_RECORDS) },
            )
        }
        composable(Destinations.PUBLISHER_SCHEDULES) {
            // Same congregation-scoping source PREACHING_TIME_RECORD already
            // uses for a Publisher-scoped screen — this route is Publisher-
            // only (reached from Account Settings' own Publisher-gated link).
            val scheduleContext = androidx.compose.ui.platform.LocalContext.current
            PublisherSchedulesScreen(
                congregationId = ownPublisherAssignment?.congregationId ?: ownCongregationId ?: ownGroupAssignment?.congregationId,   // read-only list of the own congregation, for an elder or admin too
                currentPersonId = currentPersonId,
                onBack = { navController.popBackStack() },
                onPrint = { rows -> TableReportExporter.print(scheduleContext, scheduleReport(rows, session.person?.fullName)) },
                onExcel = { rows -> TableReportExporter.shareExcel(scheduleContext, scheduleReport(rows, session.person?.fullName)) },
            )
        }
        // ---- Circuit Overseer module ----
        // Super-Admin only: every one of these also re-checks the role here, so a stale back-stack entry or a
        // hand-typed route can't open a management screen for any other role (the server rules are the real gate).
        composable(Destinations.MANAGE_CIRCUIT_CODES) {
            if (AdminRole.SUPER_ADMIN in heldRoles) {
                CircuitCodesScreen(currentPersonId = currentPersonId, onBack = { navController.popBackStack() })
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.MANAGE_CIRCUIT_OVERSEERS) {
            if (AdminRole.SUPER_ADMIN in heldRoles) {
                CircuitOverseerAccountsScreen(
                    currentPersonId = currentPersonId,
                    onBack = { navController.popBackStack() },
                    onAdd = { navController.navigate(Destinations.ADD_CIRCUIT_OVERSEER) },
                    onView = { navController.navigate(Destinations.viewCircuitOverseer(it)) },
                    onEdit = { navController.navigate(Destinations.editCircuitOverseer(it)) },
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.ADD_CIRCUIT_OVERSEER) {
            if (AdminRole.SUPER_ADMIN in heldRoles) {
                CircuitOverseerFormScreen(personId = null, readOnly = false, currentPersonId = currentPersonId, onBack = { navController.popBackStack() })
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(
            route = Destinations.EDIT_CIRCUIT_OVERSEER,
            arguments = listOf(navArgument("personId") { type = NavType.StringType }),
        ) { entry ->
            if (AdminRole.SUPER_ADMIN in heldRoles) {
                CircuitOverseerFormScreen(
                    personId = entry.arguments?.getString("personId"), readOnly = false,
                    currentPersonId = currentPersonId, onBack = { navController.popBackStack() },
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(
            route = Destinations.VIEW_CIRCUIT_OVERSEER,
            arguments = listOf(navArgument("personId") { type = NavType.StringType }),
        ) { entry ->
            if (AdminRole.SUPER_ADMIN in heldRoles) {
                CircuitOverseerFormScreen(
                    personId = entry.arguments?.getString("personId"), readOnly = true,
                    currentPersonId = currentPersonId, onBack = { navController.popBackStack() },
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.CIRCUIT_ASSIGNMENT) {
            if (AdminRole.SUPER_ADMIN in heldRoles) {
                CircuitAssignmentMigrationScreen(currentPersonId = currentPersonId, onBack = { navController.popBackStack() })
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.CIRCUIT_DASHBOARD) {
            if (isCircuitViewer) {
                CircuitDashboardScreen(
                    currentPersonId = circuitScope,
                    onBack = { navController.popBackStack() },
                    onOpenReport = { navController.navigate(Destinations.CIRCUIT_REPORTS_INBOX) },
                    onOpenPublishers = { navController.navigate(Destinations.circuitPublishers()) },
                    onOpenCongregations = { navController.navigate(Destinations.CIRCUIT_CONGREGATIONS) },
                    onOpenTerritory = { navController.navigate(Destinations.MANAGE_TERRITORIES_BASE) },
                    onOpenCircuitReport = { navController.navigate(Destinations.CIRCUIT_REPORT) },
                    onOpenAttendance = { navController.navigate(Destinations.MEETING_ATTENDANCE) },
                    onOpenComparative = { navController.navigate(Destinations.CONGREGATION_COMPARATIVE) },
                    onOpenReceived = { navController.navigate(Destinations.RECEIVED_REPORTS) },
                    onOpenSnapshot = { navController.navigate(Destinations.RECEIVED_SNAPSHOTS) },
                    onOpenAnnouncements = { navController.navigate(Destinations.CO_ANNOUNCEMENTS) },
                    onOpenManualRecord = { navController.navigate(Destinations.CO_MANUAL_RECORD) },
                    onNavigateRoute = { navController.navigate(it) },
                    onOpenFileManager = { navController.navigate(Destinations.CO_FILE_MANAGER) },
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.CIRCUIT_REPORTS_INBOX) {
            if (isCircuitViewer) {
                com.emfitsolutions.gopreach.ui.screens.circuit.CircuitReportsInboxScreen(
                    currentPersonId = circuitScope,
                    onBack = { navController.popBackStack() },
                    onOpenSnapshot = { reportId ->
                        com.emfitsolutions.gopreach.ui.screens.circuit.ReceivedReportsLaunch.pendingReportId = reportId
                        navController.navigate(Destinations.RECEIVED_SNAPSHOTS)
                    },
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.RECEIVED_REPORTS) {
            if (isCircuitViewer) {
                com.emfitsolutions.gopreach.ui.screens.circuit.ReceivedReportsHubScreen(
                    currentPersonId = circuitScope,
                    onBack = { navController.popBackStack() },
                    onOpenFieldService = { navController.navigate(Destinations.CIRCUIT_REPORTS_INBOX) },
                    onOpenCircuitAttendance = { navController.navigate(Destinations.RECEIVED_ATTENDANCE) },
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.RECEIVED_ATTENDANCE) {
            if (isCircuitViewer) {
                com.emfitsolutions.gopreach.ui.screens.circuit.ReceivedAttendanceScreen(
                    currentPersonId = circuitScope,
                    onBack = { navController.popBackStack() },
                    onOpenCircuitSummary = { navController.navigate(Destinations.CIRCUIT_REPORT) },
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.ADMIN_COMPARATIVE) {
            // The Circuit-Overseer-style Comparative Report for the congregation's own admins: their congregation only (the Super-Admin chooses).
            if (heldRoles anyIn setOf(AdminRole.SUPER_ADMIN, AdminRole.ADMIN_PER_CONGREGATION, AdminRole.COORDINATOR_ELDER, AdminRole.SERVICE_OVERSEER, AdminRole.SECRETARY)) {
                com.emfitsolutions.gopreach.ui.screens.circuit.AcceptedComparativeScreen(
                    currentPersonId = currentPersonId,
                    onBack = { navController.popBackStack() },
                    onOpenSnapshot = { id ->
                        com.emfitsolutions.gopreach.ui.screens.circuit.SentReportsLaunch.kind = "fs"; com.emfitsolutions.gopreach.ui.screens.circuit.SentReportsLaunch.reportId = id
                        navController.navigate(Destinations.SENT_REPORTS)
                    },
                    onOpenAttendanceSnapshot = { id ->
                        com.emfitsolutions.gopreach.ui.screens.circuit.SentReportsLaunch.kind = "att"; com.emfitsolutions.gopreach.ui.screens.circuit.SentReportsLaunch.reportId = id
                        navController.navigate(Destinations.SENT_REPORTS)
                    },
                    onOpenSubmittedReports = {},
                    adminMode = true,
                    adminCongregationId = if (AdminRole.SUPER_ADMIN in heldRoles) null else (ownCongregationId ?: ownGroupAssignment?.congregationId),
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.SENT_REPORTS) {
            // The congregation's own senders (and the Super-Admin) review the snapshots they sent; the server limits what each can read.
            if (heldRoles anyIn setOf(AdminRole.SUPER_ADMIN, AdminRole.ADMIN_PER_CONGREGATION, AdminRole.COORDINATOR_ELDER, AdminRole.SERVICE_OVERSEER, AdminRole.SECRETARY)) {
                com.emfitsolutions.gopreach.ui.screens.circuit.SentReportsScreen(
                    currentPersonId = currentPersonId,
                    fixedCongregationId = if (AdminRole.SUPER_ADMIN in heldRoles) null else ownCongregationId,
                    onBack = { navController.popBackStack() },
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.CO_ANNOUNCEMENTS) {
            // Circuit Overseer (and the Super-Admin) only; what may be written, to whom, and who may read it is enforced by the server too.
            if (isCircuitViewer) {
                com.emfitsolutions.gopreach.ui.screens.announcements.CoAnnouncementsScreen(
                    circuitScope = circuitScope,
                    actorPersonId = currentPersonId,
                    onBack = { navController.popBackStack() },
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.CO_MANUAL_RECORD) {
            // Circuit Overseer (and the Super-Admin) only; the server checks it again and only ever returns this person's own imports.
            if (isCircuitViewer) {
                com.emfitsolutions.gopreach.ui.screens.circuit.PreviousManualRecordScreen(currentPersonId = circuitScope, onBack = { navController.popBackStack() })
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.CO_FILE_MANAGER) {
            if (isCircuitViewer) {
                com.emfitsolutions.gopreach.ui.screens.circuit.FileManagerScreen(onBack = { navController.popBackStack() })
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.ADMIN_CO_FILES) {
            // Super Admin only (read-only view of any Circuit Overseer's files); the server refuses everyone else too.
            if (AdminRole.SUPER_ADMIN in heldRoles) {
                com.emfitsolutions.gopreach.ui.screens.circuit.AdminCoFilesScreen(onBack = { navController.popBackStack() })
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.RECEIVED_SNAPSHOTS) {
            if (isCircuitViewer) {
                com.emfitsolutions.gopreach.ui.screens.circuit.ReceivedReportsScreen(
                    currentPersonId = circuitScope,
                    onBack = { navController.popBackStack() },
                    // A month sent before frozen copies existed opens the congregation's own report, as before.
                    onOpenLiveReport = { congregationId, _ ->
                        com.emfitsolutions.gopreach.ui.screens.circuit.CircuitScopeStore.selectCongregation(congregationId)
                        navController.navigate(Destinations.CIRCUIT_FS_REPORTS)
                    },
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(
            route = Destinations.CIRCUIT_PUBLISHERS,
            arguments = listOf(
                navArgument("category") { type = NavType.StringType; defaultValue = "" },
                navArgument("congregationId") { type = NavType.StringType; defaultValue = "" },
            ),
        ) { entry ->
            if (isCircuitViewer) {
                CircuitPublishersScreen(
                    currentPersonId = circuitScope,
                    initialCategory = entry.arguments?.getString("category"),
                    initialCongregationId = entry.arguments?.getString("congregationId"),
                    onBack = { navController.popBackStack() },
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(
            route = Destinations.CIRCUIT_LEADERS,
            arguments = listOf(
                navArgument("congregationId") { type = NavType.StringType; defaultValue = "" },
                navArgument("kind") { type = NavType.StringType; defaultValue = "" },
            ),
        ) { entry ->
            if (isCircuitViewer) {
                CircuitLeadersScreen(
                    currentPersonId = circuitScope,
                    initialCongregationId = entry.arguments?.getString("congregationId"),
                    kind = entry.arguments?.getString("kind")?.takeIf { it.isNotBlank() },
                    onBack = { navController.popBackStack() },
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.CIRCUIT_ATTENDANCE_COMPARISON) {
            if (isCircuitViewer) {
                com.emfitsolutions.gopreach.ui.screens.circuit.CircuitAttendanceComparisonScreen(
                    currentPersonId = circuitScope,
                    onBack = { navController.popBackStack() },
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.CIRCUIT_REPORT) {
            if (isCircuitViewer) {
                CircuitReportScreen(
                    currentPersonId = circuitScope,
                    onBack = { navController.popBackStack() },
                    onOpenCongregation = { navController.navigate(Destinations.circuitCongregation(it)) },
                    onOpenComparison = { navController.navigate(Destinations.CIRCUIT_ATTENDANCE_COMPARISON) },
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.CIRCUIT_FS_REPORTS) {
            if (isCircuitViewer) {
                // The Circuit Overseer reads the congregation's ACTUAL Field Service Report, only for submitted months, and
                // receives / returns them. The Super-Admin opens the same report read-only through the normal screen.
                com.emfitsolutions.gopreach.ui.screens.fieldservicereport.FieldServiceReportScreen(
                    fixedCongregationId = null,
                    allowedCongregationIds = if (currentRole == AdminRole.CIRCUIT_OVERSEER && grant?.resolvedScopeType != ScopeType.ALL_CONGREGATIONS) {
                        grant?.scopeCongregationIds?.toSet().orEmpty()
                    } else null,
                    currentPersonId = currentPersonId,
                    coMode = currentRole == AdminRole.CIRCUIT_OVERSEER,
                    onBack = { navController.popBackStack() },
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        // Meeting Attendance: the congregation-wide roles and the Super-Admin manage it; the Circuit Overseer reads their circuit's.
        composable(Destinations.MEETING_ATTENDANCE) {
            val manages = heldRoles anyIn setOf(AdminRole.SUPER_ADMIN, AdminRole.ADMIN_PER_CONGREGATION, AdminRole.COORDINATOR_ELDER, AdminRole.SERVICE_OVERSEER, AdminRole.SECRETARY)
            val overseer = currentRole == AdminRole.CIRCUIT_OVERSEER
            if (manages || overseer) {
                com.emfitsolutions.gopreach.ui.screens.attendance.MeetingAttendanceScreen(
                    fixedCongregationId = if (AdminRole.SUPER_ADMIN in heldRoles || overseer) null else ownCongregationId,
                    circuitScope = if (overseer) circuitScope else null,
                    currentPersonId = currentPersonId,
                    roleName = currentRole?.name.orEmpty(),
                    canEdit = manages,
                    onBack = { navController.popBackStack() },
                    onOpenComparative = if (overseer) ({ navController.navigate(Destinations.CONGREGATION_COMPARATIVE) }) else null,
                    onOpenCircuitComparison = if (overseer) ({ navController.navigate(Destinations.CIRCUIT_ATTENDANCE_COMPARISON) }) else null,
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        // Report Submission: the reports the active role has to prepare / follow, for a saved month range.
        composable(Destinations.REPORT_SUBMISSION) {
            // Admin-side roles use Field Service Report instead; only the Circuit Overseer still has this screen.
            val overseer = currentRole == AdminRole.CIRCUIT_OVERSEER
            if (overseer) {
                com.emfitsolutions.gopreach.ui.screens.attendance.ReportSubmissionScreen(
                    fixedCongregationId = null,
                    circuitScope = if (overseer) circuitScope else null,
                    userId = currentPersonId,
                    roleName = currentRole?.name.orEmpty(),
                    canPrepare = false,
                    onBack = { navController.popBackStack() },
                    onOpen = { item ->
                        navController.navigate(
                            when (item.kind) {
                                com.emfitsolutions.gopreach.domain.SubmissionKind.FIELD_SERVICE -> if (overseer) Destinations.CIRCUIT_FS_REPORTS else Destinations.manageReportsForMonth(item.periodStart)
                                com.emfitsolutions.gopreach.domain.SubmissionKind.ATTENDANCE -> Destinations.MEETING_ATTENDANCE
                                com.emfitsolutions.gopreach.domain.SubmissionKind.COMPARATIVE -> Destinations.CONGREGATION_COMPARATIVE
                            },
                        )
                    },
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        // The Circuit Overseer's Comparative Report: a generator over any number of chosen periods, built from accepted snapshots only.
        composable(Destinations.CONGREGATION_COMPARATIVE) {
            if (currentRole == AdminRole.CIRCUIT_OVERSEER) {
                com.emfitsolutions.gopreach.ui.screens.circuit.AcceptedComparativeScreen(
                    currentPersonId = circuitScope,
                    onBack = { navController.popBackStack() },
                    onOpenSnapshot = { reportId ->
                        com.emfitsolutions.gopreach.ui.screens.circuit.ReceivedReportsLaunch.pendingReportId = reportId
                        navController.navigate(Destinations.RECEIVED_REPORTS)
                    },
                    onOpenAttendanceSnapshot = { id ->
                        com.emfitsolutions.gopreach.ui.screens.circuit.ReceivedAttendanceLaunch.pendingReportId = id
                        navController.navigate(Destinations.RECEIVED_ATTENDANCE)
                    },
                    onOpenSubmittedReports = { navController.navigate(Destinations.CONGREGATION_COMPARATIVE_SUBMITTED) },
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.CONGREGATION_COMPARATIVE_SUBMITTED) {
            // Admin-side roles no longer have this report; only the Circuit Overseer does.
            val overseer = currentRole == AdminRole.CIRCUIT_OVERSEER
            if (overseer) {
                com.emfitsolutions.gopreach.ui.screens.attendance.ComparativeReportsScreen(
                    fixedCongregationId = null,
                    circuitScope = if (overseer) circuitScope else null,
                    currentPersonId = currentPersonId,
                    roleName = currentRole?.name.orEmpty(),
                    canEdit = false,
                    onBack = { navController.popBackStack() },
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.CIRCUIT_CONGREGATIONS) {
            if (isCircuitViewer) {
                CircuitCongregationsScreen(
                    currentPersonId = circuitScope,
                    onBack = { navController.popBackStack() },
                    onOpenCongregation = { navController.navigate(Destinations.circuitCongregation(it)) },
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(
            route = Destinations.CIRCUIT_CONGREGATION,
            arguments = listOf(navArgument("congregationId") { type = NavType.StringType }),
        ) { entry ->
            val congregationId = entry.arguments?.getString("congregationId").orEmpty()
            if (isCircuitViewer) {
                com.emfitsolutions.gopreach.ui.screens.circuit.CongregationOverviewDashboard(
                    currentPersonId = circuitScope,
                    congregationId = congregationId,
                    onBack = { navController.popBackStack() },
                    onOpenPublishers = { navController.navigate(Destinations.circuitPublishers(null, congregationId)) },
                    onOpenLeaders = { navController.navigate(Destinations.circuitLeaders(congregationId)) },
                    onOpenFieldService = { com.emfitsolutions.gopreach.ui.screens.circuit.CircuitScopeStore.selectCongregation(congregationId); navController.navigate(Destinations.CIRCUIT_REPORTS_INBOX) },
                    onOpenAttendance = { com.emfitsolutions.gopreach.ui.screens.circuit.CircuitScopeStore.selectCongregation(congregationId); navController.navigate(Destinations.MEETING_ATTENDANCE) },
                    onOpenComparative = { com.emfitsolutions.gopreach.ui.screens.circuit.CircuitScopeStore.selectCongregation(congregationId); navController.navigate(Destinations.CONGREGATION_COMPARATIVE) },
                    onOpenTerritory = {
                        com.emfitsolutions.gopreach.ui.components.CongregationContextStore.set("territory_map", congregationId)
                        navController.navigate(Destinations.MANAGE_TERRITORIES_BASE)
                    },
                    onOpenReports = { com.emfitsolutions.gopreach.ui.screens.circuit.CircuitScopeStore.selectCongregation(congregationId); navController.navigate(Destinations.REPORT_SUBMISSION) },
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.CIRCUIT_MANAGEMENT) {
            if (AdminRole.SUPER_ADMIN in heldRoles) {
                CircuitManagementScreen(
                    onBack = { navController.popBackStack() },
                    onOpenCongregations = { navController.navigate(Destinations.CIRCUIT_CONGREGATIONS) },
                    onOpenPublishers = { category, congregationId -> navController.navigate(Destinations.circuitPublishers(category, congregationId)) },
                    onOpenLeaders = { navController.navigate(Destinations.circuitLeaders()) },
                    onOpenTerritory = { congregationId ->
                        com.emfitsolutions.gopreach.ui.components.CongregationContextStore.set("territory_map", congregationId)
                        navController.navigate(Destinations.MANAGE_TERRITORIES_BASE)
                    },
                    onOpenReports = { navController.navigate(Destinations.CIRCUIT_FS_REPORTS) },
                    onOpenCircuitReport = { navController.navigate(Destinations.CIRCUIT_REPORT) },
                    onOpenAccounts = { navController.navigate(Destinations.MANAGE_CIRCUIT_OVERSEERS) },
                    onOpenAccount = { navController.navigate(Destinations.viewCircuitOverseer(it)) },
                )
            } else NoAccessScreen(onBack = { navController.popBackStack() })
        }
        composable(Destinations.MANAGE_USERS) {
            ManageUsersScreen(
                currentPersonId = currentPersonId,
                canPermanentlyDelete = AdminRole.SUPER_ADMIN in heldRoles,
                onBack = { navController.popBackStack() },
                onAddNew = { navController.navigate(Destinations.ADD_USER) },
                onEdit = { personId -> navController.navigate(Destinations.editUser(personId)) },
            )
        }
        composable(Destinations.ADD_USER) {
            AddEditUserScreen(
                targetPersonId = null,
                currentPersonId = currentPersonId,
                onBack = { navController.popBackStack() },
                onDone = { navController.popBackStack() },
            )
        }
        composable(
            route = Destinations.EDIT_USER,
            arguments = listOf(navArgument("targetPersonId") { type = NavType.StringType }),
        ) { backStackEntry ->
            AddEditUserScreen(
                targetPersonId = backStackEntry.arguments?.getString("targetPersonId"),
                currentPersonId = currentPersonId,
                onBack = { navController.popBackStack() },
                onDone = { navController.popBackStack() },
            )
        }
    }
    }
}

/** The Publisher Schedules table as a printable / exportable report. [rows] is the screen's table, first row = headings. */
private fun scheduleReport(rows: List<List<String>>, generatedBy: String?): TableReportData {
    val now = java.text.SimpleDateFormat("MMMM d, yyyy h:mm a", java.util.Locale.getDefault()).format(java.util.Date())
    val publishers = rows.size - 1
    val perDay = rows.first().indices.filter { it in 1..7 }.map { c -> rows.first()[c] to rows.drop(1).count { it[c].isNotEmpty() } }
    return TableReportData(
        title = "Publisher Schedules",
        details = listOf("Report" to "Preaching availability by day"),
        recordsFound = publishers.toString(),
        table = rows,
        summary = listOf(listOf("Metric", "Value"), listOf("Publishers listed", publishers.toString())) + perDay.map { (d, n) -> listOf("Available $d", n.toString()) },
        generatedBy = generatedBy ?: "-",
        generatedAt = now,
        landscape = false,
    )
}

/** True when the person holds ANY of [wanted] among the Admin-track roles consolidated into the session (unified multi-role account). */
private infix fun Set<AdminRole>.anyIn(wanted: Set<AdminRole>): Boolean = any { it in wanted }

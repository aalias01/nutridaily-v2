package com.alvinalias.nutridaily.ui.screen

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import com.alvinalias.nutridaily.BuildConfig
import com.alvinalias.nutridaily.data.supabase.AuthState
import com.alvinalias.nutridaily.ui.theme.NutriColors
import com.alvinalias.nutridaily.ui.viewmodel.SettingsViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onSyncNow: () -> Unit = {},
    onHealthConnectOptedIn: () -> Unit = {},
    onTargetsUpdated: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }

    var householdNameInput by remember { mutableStateOf("Our Family") }
    var inviteEmailInput by remember { mutableStateOf("") }
    var inviteTokenInput by remember { mutableStateOf("") }
    var renamingMemberId by remember { mutableStateOf<String?>(null) }
    var renameAliasInput by remember { mutableStateOf("") }
    var showPhaseTargetDialog by remember { mutableStateOf(false) }
    var showTargetHistory by remember { mutableStateOf(false) }

    val hcPermissionLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) { grantedPermissions ->
        if (grantedPermissions.contains("android.permission.health.WRITE_NUTRITION")) {
            viewModel.setHealthConnectOptIn(true)
            onHealthConnectOptedIn()
        } else {
            viewModel.setHealthConnectOptIn(false)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.checkHealthConnect(context)
        viewModel.refreshPhaseTargets()
    }

    LaunchedEffect(uiState.syncNoticeId) {
        val msg = uiState.syncMessage
        if (uiState.syncNoticeId > 0L && !msg.isNullOrBlank()) {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = msg,
                duration = SnackbarDuration.Short
            )
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("Settings & Family Sync", fontWeight = FontWeight.Bold) },
                windowInsets = WindowInsets(0, 0, 0, 0)
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Appearance (Light / Dark / System Theme)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Appearance",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf("system" to "System", "light" to "Light", "dark" to "Dark").forEach { (mode, label) ->
                            FilterChip(
                                selected = uiState.themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) },
                                label = { Text(label, style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                    }
                }
            }

            // 2. Phase Targets & History (like NutriDaily v1)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Tune, contentDescription = "Phase Targets")
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Phase Targets & History", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(onClick = { showPhaseTargetDialog = true }) {
                            Text("Edit")
                        }
                    }

                    val active = uiState.activeTodayTarget
                    Text(
                        text = if (active != null) {
                            "Active today (${active.effectiveFromDay}): ${active.kcal.roundToInt()} kcal · P ${active.proteinG.roundToInt()}g · C ${active.carbsG.roundToInt()}g · F ${active.fatG.roundToInt()}g · Fiber ${active.fiberG.roundToInt()}g"
                        } else {
                            "Using defaults: 2000 kcal · P 150g · C 200g · F 65g · Fiber 30g"
                        },
                        style = MaterialTheme.typography.bodySmall
                    )

                    uiState.upcomingTarget?.let { next ->
                        Text(
                            text = "Scheduled from ${next.effectiveFromDay}: ${next.kcal.roundToInt()} kcal · P ${next.proteinG.roundToInt()}g · C ${next.carbsG.roundToInt()}g · F ${next.fatG.roundToInt()}g",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    if (uiState.phaseTargetHistory.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showTargetHistory = !showTargetHistory }
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Saved target versions (${uiState.phaseTargetHistory.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Icon(
                                imageVector = if (showTargetHistory) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (showTargetHistory) "Collapse History" else "Expand History",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (showTargetHistory) {
                            uiState.phaseTargetHistory.forEachIndexed { idx, rev ->
                                val isActive = rev.id == active?.id
                                val isScheduled = rev.id == uiState.upcomingTarget?.id
                                val badge = when {
                                    isActive -> "Active"
                                    isScheduled -> "Scheduled"
                                    else -> "Past"
                                }
                                Text(
                                    text = "#${uiState.phaseTargetHistory.size - idx} · From ${rev.effectiveFromDay} ($badge): ${rev.kcal.roundToInt()} kcal · P${rev.proteinG.roundToInt()} C${rev.carbsG.roundToInt()} F${rev.fatG.roundToInt()} · Na ${rev.sodiumMg.roundToInt()} / K ${rev.potassiumMg.roundToInt()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isActive || isScheduled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // 3. Health Connect Integration Section
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Google Health / Health Connect Integration", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (uiState.isHealthConnectAvailable) "Health Connect SDK is AVAILABLE on this device." else "Health Connect SDK is NOT available or requires installation.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (uiState.isHealthConnectAvailable) NutriColors.okColor() else MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Opt-in to Sync Meals to Health Connect", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Switch(
                            checked = uiState.isHealthConnectOptedIn,
                            onCheckedChange = { checked ->
                                if (checked && uiState.isHealthConnectAvailable) {
                                    hcPermissionLauncher.launch(setOf("android.permission.health.WRITE_NUTRITION"))
                                } else {
                                    viewModel.setHealthConnectOptIn(false)
                                }
                            }
                        )
                    }
                }
            }

            // 3. Supabase Email OTP Auth & Sync
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Lock, contentDescription = "Auth Status")
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Account & Cloud Sync", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }

                    when (val state = uiState.authState) {
                        is AuthState.SignedIn -> {
                            Text("Signed in as: ${state.email}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            val syncInfo = uiState.syncMessage ?: uiState.lastSyncText ?: "Last synced: Just now"
                            Text(syncInfo, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onSyncNow,
                                    enabled = !uiState.isSyncing
                                ) {
                                    if (uiState.isSyncing) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Syncing...")
                                    } else {
                                        Icon(Icons.Default.CloudSync, contentDescription = "Sync Now")
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Sync Now")
                                    }
                                }
                                OutlinedButton(onClick = { viewModel.signOut() }) {
                                    Text("Sign Out")
                                }
                            }
                        }
                        is AuthState.SignedOut -> {
                            OutlinedTextField(
                                value = uiState.emailInput,
                                onValueChange = { viewModel.setEmailInput(it) },
                                label = { Text("Email address") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            Button(onClick = { viewModel.sendEmailOtp() }) {
                                Text("Send 6-Digit Email OTP")
                            }
                        }
                        is AuthState.LocalOffline -> {
                            Text("Running in Local Offline Mode. Configure SUPABASE_URL & SUPABASE_ANON_KEY to enable cloud sync.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        is AuthState.OtpSent -> {
                            Text("OTP sent to ${uiState.emailInput}. Check your inbox.", style = MaterialTheme.typography.bodyMedium)
                            OutlinedTextField(
                                value = uiState.otpInput,
                                onValueChange = { viewModel.setOtpInput(it) },
                                label = { Text("Enter 6-digit OTP") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            Button(onClick = { viewModel.verifyEmailOtp() }) {
                                Text("Verify & Sign In")
                            }
                        }
                        is AuthState.Error -> {
                            Text("Auth Error: ${state.message}", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            // 4. Household / Family Recipe Sharing Section
            if (uiState.authState is AuthState.SignedIn) {
                val signedInUserId = (uiState.authState as AuthState.SignedIn).userId
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Group, contentDescription = "Family Household")
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Family Recipe Sharing", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }

                        uiState.householdStatusMessage?.let { msg ->
                            Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }

                        if (uiState.activeHouseholdId == null) {
                            OutlinedTextField(
                                value = householdNameInput,
                                onValueChange = { householdNameInput = it },
                                label = { Text("New Household Name") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            Button(
                                onClick = { viewModel.createHousehold(householdNameInput) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Create Family Household")
                            }

                            OutlinedTextField(
                                value = inviteTokenInput,
                                onValueChange = { inviteTokenInput = it },
                                label = { Text("Or Paste Invite Token") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            OutlinedButton(
                                onClick = { viewModel.acceptInvite(inviteTokenInput) },
                                enabled = inviteTokenInput.isNotBlank(),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Accept Family Invite")
                            }
                        } else {
                            Text("Household ID: ${uiState.activeHouseholdId}", style = MaterialTheme.typography.bodySmall)
                            val myMember = uiState.householdMembers.find { it.userId == signedInUserId }
                            val isOwner = myMember?.role == "owner"

                            uiState.householdMembers.forEach { member ->
                                val isSelf = member.userId == signedInUserId
                                val savedAlias = uiState.memberAliases[member.userId]
                                val displayName = when {
                                    savedAlias != null -> if (isSelf) "$savedAlias (You · ${member.role})" else "$savedAlias (${member.role})"
                                    isSelf -> "You (${(uiState.authState as AuthState.SignedIn).email} · ${member.role})"
                                    else -> "Partner (${member.userId.take(8)}… · ${member.role})"
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = displayName,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (isOwner || isSelf) {
                                            IconButton(
                                                onClick = {
                                                    renamingMemberId = member.userId
                                                    renameAliasInput = savedAlias ?: ""
                                                }
                                            ) {
                                                Icon(Icons.Default.Edit, contentDescription = "Rename Member Label")
                                            }
                                        }
                                        if (isOwner && !isSelf) {
                                            TextButton(onClick = { viewModel.removeOrLeaveHousehold(member.userId) }) {
                                                Text("Remove")
                                            }
                                        }
                                    }
                                }
                            }

                            if (isOwner) {
                                OutlinedTextField(
                                    value = inviteEmailInput,
                                    onValueChange = { inviteEmailInput = it },
                                    label = { Text("Partner Email to Invite") },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true
                                )
                                Button(
                                    onClick = { viewModel.inviteMember(inviteEmailInput) },
                                    enabled = inviteEmailInput.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Generate Single-Use Invite")
                                }
                                uiState.lastInviteToken?.let { tok ->
                                    var tokenCopied by remember(tok) { mutableStateOf(false) }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        SelectionContainer(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "Invite Token: $tok",
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        OutlinedButton(
                                            onClick = {
                                                clipboardManager.setText(AnnotatedString(tok))
                                                tokenCopied = true
                                            }
                                        ) {
                                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy Invite Token")
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(if (tokenCopied) "Copied!" else "Copy")
                                        }
                                    }
                                }
                            } else {
                                OutlinedButton(onClick = { viewModel.removeOrLeaveHousehold() }) {
                                    Text("Leave Household")
                                }
                            }
                        }
                    }
                }
            }

            Text(
                text = "NutriDaily v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}) · ${BuildConfig.BUILD_TYPE}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
            )
        }

        if (showPhaseTargetDialog) {
            PhaseTargetDialog(
                currentTarget = uiState.activeTodayTarget,
                upcomingTarget = uiState.upcomingTarget,
                hasLoggedToday = uiState.hasAddEventsToday,
                onDismiss = { showPhaseTargetDialog = false },
                onSave = { kcal, p, c, f, fb, na, k, applyToday ->
                    viewModel.savePhaseTarget(kcal, p, c, f, fb, na, k, applyToday = applyToday) {
                        onTargetsUpdated()
                    }
                    showPhaseTargetDialog = false
                }
            )
        }

        renamingMemberId?.let { memberUid ->
            AlertDialog(
                onDismissRequest = { renamingMemberId = null },
                title = { Text("Label Household Member") },
                text = {
                    OutlinedTextField(
                        value = renameAliasInput,
                        onValueChange = { renameAliasInput = it },
                        label = { Text("Display Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.setMemberAlias(memberUid, renameAliasInput)
                            renamingMemberId = null
                        }
                    ) { Text("Save") }
                },
                dismissButton = {
                    TextButton(onClick = { renamingMemberId = null }) { Text("Cancel") }
                }
            )
        }
    }
}

package com.example.ota

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminReleaseControlScreen(
    isAdmin: Boolean,
    latestRelease: AppReleaseInfo?,
    adminConfig: ReleaseAdminConfig?,
    registeredInstallationsCount: Int,
    releaseHistory: List<AppReleaseInfo>,
    isDispatchingWorkflow: Boolean,
    adminFeedback: String?,
    onSaveGitHubRepo: (owner: String, repo: String) -> Unit,
    onTriggerServerWorkflow: (versionName: String, releaseNotes: String, mandatory: Boolean) -> Unit,
    onRollbackRelease: (AppReleaseInfo) -> Unit,
    onClearFeedback: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    var githubOwner by remember(adminConfig?.githubOwner) {
        mutableStateOf(adminConfig?.githubOwner ?: "")
    }
    var githubRepo by remember(adminConfig?.githubRepo) {
        mutableStateOf(adminConfig?.githubRepo ?: "")
    }
    var triggerVersionName by remember(latestRelease?.versionName) {
        val parts = (latestRelease?.versionName ?: BuildConfig.VERSION_NAME).split(".")
        val nextPatch = if (parts.size == 3) {
            val patch = (parts[2].toIntOrNull() ?: 0) + 1
            "${parts[0]}.${parts[1]}.$patch"
        } else {
            "1.0.1"
        }
        mutableStateOf(nextPatch)
    }
    var triggerNotes by remember { mutableStateOf("") }
    var triggerMandatory by remember { mutableStateOf(false) }

    LaunchedEffect(adminFeedback) {
        if (!adminFeedback.isNullOrBlank()) {
            Toast.makeText(context, adminFeedback, Toast.LENGTH_LONG).show()
            onClearFeedback()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("admin_release_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.AdminPanelSettings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Admin Release Control", fontWeight = FontWeight.Bold)
                    }
                }
            )
        }
    ) { padding ->
        if (!isAdmin) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.VerifiedUser,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(56.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Unauthorised Account",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Only authorised release administrators can view deployment telemetry or manage OTA releases.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Scaffold
        }

        val workflowUrl = remember(latestRelease?.workflowUrl, adminConfig) {
            latestRelease?.workflowUrl?.ifBlank { null }
                ?: adminConfig?.buildWorkflowUrl().orEmpty()
        }

        val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
        val formattedDate = remember(latestRelease?.publishedAt) {
            latestRelease?.publishedAt?.toDate()?.let { dateFormatter.format(it) } ?: "Not published yet"
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Release Status Summary Card
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Published OTA Telemetry", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }

                    AdminMetricRow(
                        label = "Installed on This Device",
                        value = "v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})"
                    )
                    AdminMetricRow(
                        label = "Current Published Version",
                        value = if (latestRelease != null && latestRelease.versionCode > 0) {
                            "v${latestRelease.versionName} (code ${latestRelease.versionCode})"
                        } else {
                            "None published"
                        }
                    )
                    AdminMetricRow(
                        label = "Latest Uploaded APK",
                        value = when {
                            latestRelease?.downloadUrl?.isNotBlank() == true ->
                                "GitHub Release (${latestRelease.storagePath.ifBlank { "APK" }})"
                            else -> latestRelease?.storagePath?.ifBlank { "—" } ?: "—"
                        }
                    )
                    AdminMetricRow(
                        label = "Last Release Date",
                        value = formattedDate
                    )
                    AdminMetricRow(
                        label = "Registered Installations",
                        value = "$registeredInstallationsCount devices"
                    )
                    AdminMetricRow(
                        label = "Release Publishing Status",
                        value = latestRelease?.releaseStatus?.replaceFirstChar { it.uppercase() } ?: "Not initialized"
                    )
                    AdminMetricRow(
                        label = "Last Build Result",
                        value = latestRelease?.lastBuildResult?.ifBlank { "No CI run recorded" } ?: "No CI run recorded"
                    )
                }
            }

            // Primary Workflow Launch Button
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.RocketLaunch, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("GitHub Actions Release Pipeline", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }

                    Text(
                        text = "Sync your changes to GitHub, then open the \"Build & Publish Android Update\" workflow to sign, upload, and notify registered phones.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Button(
                        onClick = {
                            if (workflowUrl.isNotBlank()) {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(workflowUrl)).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                try {
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                    Toast.makeText(
                                        context,
                                        "No browser app available to open $workflowUrl",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            } else {
                                Toast.makeText(
                                    context,
                                    "Enter your GitHub Owner & Repo name below and tap Save first.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("open_release_workflow_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("OPEN RELEASE WORKFLOW", fontWeight = FontWeight.Bold)
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    Text(
                        text = "GitHub Repository Coordinates",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = githubOwner,
                            onValueChange = { githubOwner = it },
                            label = { Text("GitHub Owner") },
                            placeholder = { Text("username") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = githubRepo,
                            onValueChange = { githubRepo = it },
                            label = { Text("Repo Name") },
                            placeholder = { Text("pulsechat") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedButton(
                        onClick = { onSaveGitHubRepo(githubOwner, githubRepo) },
                        enabled = githubOwner.isNotBlank() && githubRepo.isNotBlank(),
                        modifier = Modifier
                            .align(Alignment.End)
                            .testTag("save_github_repo_button")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save Repo Config")
                    }
                }
            }

            // Authenticated Cloud Function Remote Trigger (optional one-click trigger)
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Devices, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Remote Dispatch (Cloud Function)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = "Optional Blaze Cloud Function trigger (not needed on free Spark plan — use OPEN RELEASE WORKFLOW above to run builds directly in GitHub Actions).",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = triggerVersionName,
                        onValueChange = { triggerVersionName = it },
                        label = { Text("Next Version Name (e.g. 1.2.0)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = triggerNotes,
                        onValueChange = { triggerNotes = it },
                        label = { Text("Release Notes") },
                        placeholder = { Text("What improved in this release...") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !triggerMandatory,
                            onClick = { triggerMandatory = false },
                            label = { Text("Optional Update") }
                        )
                        FilterChip(
                            selected = triggerMandatory,
                            onClick = { triggerMandatory = true },
                            label = { Text("Mandatory Update") }
                        )
                    }

                    Button(
                        onClick = {
                            onTriggerServerWorkflow(
                                triggerVersionName,
                                triggerNotes.ifBlank { "Maintenance update v$triggerVersionName" },
                                triggerMandatory
                            )
                        },
                        enabled = !isDispatchingWorkflow &&
                            triggerVersionName.isNotBlank() &&
                            workflowUrl.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("trigger_server_release_button")
                    ) {
                        if (isDispatchingWorkflow) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Dispatching...")
                        } else {
                            Text("Dispatch Release Build via Server", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Previous Releases & Rollback
            if (releaseHistory.isNotEmpty()) {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Release History & Rollback", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }

                        releaseHistory.forEach { item ->
                            val isActive = latestRelease?.versionCode == item.versionCode
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "v${item.versionName} (code ${item.versionCode})",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = item.storagePath,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (isActive) {
                                        Text(
                                            text = "Active",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    } else {
                                        TextButton(onClick = { onRollbackRelease(item) }) {
                                            Text("Activate")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminMetricRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold
        )
    }
}

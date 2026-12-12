package ro.festmesh.app.ui.group

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeEncoder
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import ro.festmesh.app.R
import ro.festmesh.app.crypto.GroupKey
import ro.festmesh.app.data.DataSource
import ro.festmesh.app.data.PrefsGroupStore
import ro.festmesh.app.ui.FestMeshDesign

private const val MaxGroupNameLength = 60

@Composable
internal fun GroupScreen(
    onOpenFriends: () -> Unit,
    onOpenDemo: () -> Unit,
    onOpenPermissions: () -> Unit,
) {
    val context = LocalContext.current
    val groupStore = remember(context) { DataSource.groupStore(context) }
    var group by remember(context) {
        mutableStateOf(PrefsGroupStore(context).load())
    }
    var groupNameInput by rememberSaveable { mutableStateOf("") }
    var showInvitation by rememberSaveable { mutableStateOf(false) }
    var invalidInvitation by rememberSaveable { mutableStateOf(false) }
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        val scanned = result.contents ?: return@rememberLauncherForActivityResult
        val joined = GroupKey.parseQr(scanned)
        if (joined != null) {
            groupStore.save(joined)
            group = joined
            showInvitation = true
            onOpenFriends()
        } else {
            invalidInvitation = true
        }
    }
    val scanPrompt = stringResource(R.string.group_scan_prompt)
    val groupName = group?.name
    val visibleInvitation = remember(group, showInvitation) {
        group?.takeIf { showInvitation }?.toQr()
    }
    BackHandler(enabled = visibleInvitation != null) { showInvitation = false }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(FestMeshDesign.space24),
            verticalArrangement = Arrangement.spacedBy(FestMeshDesign.space16),
        ) {
            Text(
                text = stringResource(R.string.app_name),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                text = stringResource(
                    if (visibleInvitation == null) R.string.group_title else R.string.group_invite_title,
                ),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.displaySmall,
            )
            Text(
                text = stringResource(
                    if (visibleInvitation == null) R.string.group_start_description
                    else R.string.group_invite_description,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge,
            )
            if (visibleInvitation == null) {
                if (group != null) {
                    if (groupName != null) {
                        Text(
                            text = stringResource(R.string.group_current_name, groupName),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    OutlinedButton(
                        onClick = { showInvitation = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.group_show_invitation)) }
                    Button(onClick = onOpenFriends, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.group_open_friends))
                    }
                }
                OutlinedTextField(
                    value = groupNameInput,
                    onValueChange = { if (it.length <= MaxGroupNameLength) groupNameInput = it },
                    label = { Text(stringResource(R.string.group_name_optional)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        invalidInvitation = false
                        val name = groupNameInput.trim().takeIf { it.isNotEmpty() }
                        val created = GroupKey.generate(name)
                        groupStore.save(created)
                        group = created
                        showInvitation = true
                    },
                ) { Text(stringResource(R.string.group_create)) }
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        invalidInvitation = false
                        scanner.launch(
                            ScanOptions()
                                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                .setPrompt(scanPrompt)
                                .setBeepEnabled(false),
                        )
                    },
                ) { Text(stringResource(R.string.group_join)) }
                if (invalidInvitation) {
                    Text(
                        text = stringResource(R.string.group_invalid_invite),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                TextButton(onClick = onOpenDemo) { Text(stringResource(R.string.group_skip)) }
                TextButton(onClick = onOpenPermissions) {
                    Text(stringResource(R.string.startup_permissions_title))
                }
            } else {
                if (groupName != null) {
                    Text(
                        text = groupName,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
                InvitationQr(
                    invitation = visibleInvitation,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                Button(onClick = onOpenFriends, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.group_open_friends))
                }
                TextButton(onClick = { showInvitation = false }) {
                    Text(stringResource(R.string.group_back))
                }
            }
        }
    }
}

@Composable
private fun InvitationQr(invitation: String, modifier: Modifier = Modifier) {
    val bitmap = remember(invitation) {
        BarcodeEncoder().encodeBitmap(invitation, BarcodeFormat.QR_CODE, 600, 600).asImageBitmap()
    }
    Image(
        bitmap = bitmap,
        contentDescription = stringResource(R.string.group_invite_qr),
        modifier = modifier.sizeIn(maxWidth = 256.dp, maxHeight = 256.dp),
    )
}

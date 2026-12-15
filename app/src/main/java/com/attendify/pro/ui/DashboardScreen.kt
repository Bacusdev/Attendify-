package com.attendify.pro.ui

import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.attendify.pro.AppContainer
import com.attendify.pro.core.AttStatus
import com.attendify.pro.core.Permissions
import com.attendify.pro.core.Session
import com.attendify.pro.core.UserProfile

@Composable
fun DashboardScreen(c: AppContainer, profile: UserProfile) {
    val vm: DashboardViewModel = viewModel(factory = VmFactory { DashboardViewModel(c) })
    val st by vm.state.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val devices by vm.devices.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    var confirmClose by remember { mutableStateOf(false) }
    var correcting by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    LaunchedEffect(Unit) { vm.refresh() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${vm.date} · ${if (st.closed) "session CLOSED" else "session open"}", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Session.ALL.forEach { s ->
                if (s == session) Button(onClick = {}) { Text(s) } else OutlinedButton(onClick = { vm.session.value = s }) { Text(s) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Stat("Enrolled", "${st.enrolled}", Modifier.weight(1f)); Stat("Present", "${st.present}", Modifier.weight(1f)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Stat("Late", "${st.late}", Modifier.weight(1f)); Stat("Excused", "${st.excused}", Modifier.weight(1f)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("Absent", st.absent?.toString() ?: "— (after close)", Modifier.weight(1f))
            Stat("Attendance", "%.1f%%".format(st.percent), Modifier.weight(1f))
        }
        msg?.let { Text(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.refresh() }) { Text("Refresh") }
            OutlinedButton(onClick = { vm.requeueRejected() }) { Text("Retry rejected") }
        }
        if (Permissions.canCloseSession(profile.role) || Permissions.canCorrectAttendance(profile.role)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (Permissions.canCloseSession(profile.role)) Button(onClick = { confirmClose = true }, enabled = !st.closed) { Text("Close session") }
                if (Permissions.canCorrectAttendance(profile.role)) Button(onClick = { correcting = true }) { Text("Correct") }
            }
        }
        HorizontalDivider()
        Text("Devices: ${devices.count { it.isOnline(now) }} online · ${devices.count { !it.isOnline(now) }} offline", style = MaterialTheme.typography.titleMedium)
        devices.forEach { d ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(10.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${d.name} ${if (d.section.isBlank()) "" else "· ${d.section}"}")
                        val lastSync = if (d.lastSyncMillis == 0L) "never" else "${(now - d.lastSyncMillis) / 60000} min ago"
                        Text("${if (d.revoked) "REVOKED" else if (d.isOnline(now)) "Online" else "Offline"} · pending ${d.pending} · last sync $lastSync",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    if (Permissions.canRevokeDevice(profile.role) && !d.revoked) TextButton(onClick = { vm.revoke(d.id) }) { Text("Revoke") }
                }
            }
        }
    }

    if (confirmClose) AlertDialog(
        onDismissRequest = { confirmClose = false },
        title = { Text("Close ${session.lowercase()} session?") },
        text = { Text("Students without a record will be counted as absent. Late device uploads will still be accepted.") },
        confirmButton = { TextButton(onClick = { confirmClose = false; vm.closeSession() }) { Text("Close") } },
        dismissButton = { TextButton(onClick = { confirmClose = false }) { Text("Cancel") } }
    )
    if (correcting) CorrectionDialog(onDismiss = { correcting = false }) { lrn, status, reason -> correcting = false; vm.correct(lrn, status, reason) }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    val n = value.toIntOrNull()
    val counted by animateIntAsState(n ?: 0, tween(700), label = "statCount")
    val shown = if (n != null) counted.toString() else value
    Card(modifier) { Column(Modifier.padding(12.dp)) { Text(label, style = MaterialTheme.typography.labelMedium); Text(shown, style = MaterialTheme.typography.headlineSmall) } }
}

@Composable
private fun CorrectionDialog(onDismiss: () -> Unit, onSave: (String, String, String) -> Unit) {
    var lrn by remember { mutableStateOf("") }
    var status by remember { mutableStateOf(AttStatus.EXCUSED) }
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Correct attendance (audited)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(lrn, { lrn = it.filter(Char::isDigit).take(12) }, label = { Text("LRN") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(AttStatus.PRESENT, AttStatus.LATE, AttStatus.EXCUSED, AttStatus.ABSENT).forEach { s ->
                        if (s == status) Button(onClick = {}, contentPadding = PaddingValues(6.dp)) { Text(s.take(4)) }
                        else OutlinedButton(onClick = { status = s }, contentPadding = PaddingValues(6.dp)) { Text(s.take(4)) }
                    }
                }
                OutlinedTextField(reason, { reason = it }, label = { Text("Reason (required)") })
            }
        },
        confirmButton = { TextButton(onClick = { onSave(lrn, status, reason) }, enabled = lrn.length == 12 && reason.trim().length >= 5) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

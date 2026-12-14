package com.attendify.pro.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.attendify.pro.AppContainer
import com.attendify.pro.core.DeviceAccess
import com.attendify.pro.core.DeviceDenial
import com.attendify.pro.core.UserProfile
import java.time.Instant
import java.time.format.DateTimeFormatter

@Composable
fun AppRoot(c: AppContainer) {
    val vm: AppViewModel = viewModel(factory = VmFactory { AppViewModel(c) })
    val profile by vm.profile.collectAsStateWithLifecycle()
    val registered by vm.registered.collectAsStateWithLifecycle()
    val revoked by vm.revoked.collectAsStateWithLifecycle()
    AttendifyTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            val p = profile
            when (DeviceAccess.check(p, registered, revoked)) {
                DeviceDenial.NOT_SIGNED_IN -> LoginScreen(vm)
                DeviceDenial.NOT_REGISTERED -> DeviceSetupScreen(vm, p!!)
                DeviceDenial.REVOKED -> Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
                    Text("This device has been revoked", style = MaterialTheme.typography.headlineSmall)
                    Text("Scanning is disabled. Saved events remain on the device. Contact your administrator.")
                    TextButton(onClick = vm::logout) { Text("Sign out") }
                }
                null -> MainTabs(c, vm, p!!)
            }
        }
    }
}

@Composable
fun LoginScreen(vm: AppViewModel) {
    var email by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    val err by vm.error.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        Text("Attendify Pro", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Text("Sign in with your school account (internet required the first time).")
        OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(pw, { pw = it }, label = { Text("Password") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(onClick = { vm.login(email, pw) }, enabled = !busy && email.isNotBlank() && pw.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            Text(if (busy) "Signing in..." else "Sign in")
        }
    }
}

@Composable
fun DeviceSetupScreen(vm: AppViewModel, profile: UserProfile) {
    var name by remember { mutableStateOf("") }
    var section by remember { mutableStateOf(profile.sections.firstOrNull().orEmpty()) }
    val err by vm.error.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        Text("Register this device", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        Text("School: ${profile.schoolId}")
        OutlinedTextField(name, { name = it }, label = { Text("Device name (e.g. Room 7-Rizal tablet)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(section, { section = it }, label = { Text("Assigned section (blank = any)") }, modifier = Modifier.fillMaxWidth())
        err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(onClick = { vm.registerDevice(name, section) }, enabled = !busy && name.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Register device") }
        TextButton(onClick = vm::logout) { Text("Sign out") }
    }
}

@Composable
private fun StatusStrip(vm: AppViewModel, c: AppContainer) {
    val online by vm.online.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()
    val last by vm.lastSync.collectAsStateWithLifecycle()
    val lastText = if (last == 0L) "never" else DateTimeFormatter.ofPattern("MMM d HH:mm").format(Instant.ofEpochMilli(last).atZone(c.zone))
    Surface(color = MaterialTheme.colorScheme.primaryContainer, tonalElevation = 3.dp) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (online) "● Online" else "● OFFLINE – scans are saved locally", style = MaterialTheme.typography.labelLarge,
                    color = if (online) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error)
                Text("Pending sync: $pending · Last sync: $lastText", style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = vm::syncNow) { Text("Sync") }
            TextButton(onClick = vm::logout) { Text("Sign out") }
        }
    }
}

@Composable
fun MainTabs(c: AppContainer, vm: AppViewModel, profile: UserProfile) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Scaffold(
        topBar = { StatusStrip(vm, c) },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                listOf("Scan", "Dashboard", "Students").forEachIndexed { i, t ->
                    NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = {}, label = { Text(t) })
                }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad)) {
            when (tab) {
                0 -> ScanScreen(c)
                1 -> DashboardScreen(c, profile)
                else -> StudentsScreen(c, profile)
            }
        }
    }
}
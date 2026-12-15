package com.attendify.pro.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.attendify.pro.AppContainer
import com.attendify.pro.core.DeviceAccess
import com.attendify.pro.core.DeviceDenial
import com.attendify.pro.core.Roles
import com.attendify.pro.core.UserProfile
import java.time.Instant
import java.time.format.DateTimeFormatter

private val Green = Color(0xFF22C55E)

@Composable
fun AppRoot(c: AppContainer) {
    val vm: AppViewModel = viewModel(factory = VmFactory { AppViewModel(c) })
    val profile by vm.profile.collectAsStateWithLifecycle()
    val registered by vm.registered.collectAsStateWithLifecycle()
    val revoked by vm.revoked.collectAsStateWithLifecycle()
    var showIntro by rememberSaveable { mutableStateOf(true) }
    AttendifyTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize()) {
                val p = profile
                when (DeviceAccess.check(p, registered, revoked)) {
                    DeviceDenial.NOT_SIGNED_IN -> LoginScreen(vm)
                    DeviceDenial.NOT_REGISTERED -> DeviceSetupScreen(vm, p!!)
                    DeviceDenial.REVOKED -> RevokedScreen(vm)
                    null -> MainTabs(c, vm, p!!)
                }
                if (showIntro) IntroSplash { showIntro = false }
            }
        }
    }
}

/** Outlined rounded card used everywhere (matches the architecture diagram style). */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    border: Color = MaterialTheme.colorScheme.outline,
    container: Color = MaterialTheme.colorScheme.surfaceContainer,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    val stroke = BorderStroke(1.dp, border)
    val colors = CardDefaults.cardColors(containerColor = container)
    val inner: @Composable ColumnScope.() -> Unit = {
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
    if (onClick != null) {
        val source = remember { MutableInteractionSource() }
        val pressed by source.collectIsPressedAsState()
        val press by animateFloatAsState(if (pressed) 0.96f else 1f, tween(120), label = "press")
        Card(
            onClick = onClick, modifier = modifier.graphicsLayer { scaleX = press; scaleY = press },
            shape = shape, border = stroke, colors = colors, interactionSource = source, content = inner
        )
    } else {
        Card(modifier = modifier, shape = shape, border = stroke, colors = colors, content = inner)
    }
}

@Composable
private fun Brand(subtitle: String) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(shape = RoundedCornerShape(20.dp), color = cs.primaryContainer, modifier = Modifier.size(72.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.School, contentDescription = null, tint = cs.primary, modifier = Modifier.size(40.dp))
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("ATTENDIFY PRO", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
fun LoginScreen(vm: AppViewModel) {
    var email by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    val err by vm.error.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val field = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically)
    ) {
        Brand("School attendance and management platform")
        Panel(Modifier.fillMaxWidth()) {
            Text("Sign in", style = MaterialTheme.typography.titleLarge, modifier = Modifier.align(Alignment.Start))
            Text("Use your school account. Internet is needed the first time.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Start))
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true, shape = field,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(pw, { pw = it }, label = { Text("Password") }, singleLine = true, shape = field,
                visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { show = !show }) {
                        Icon(if (show) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (show) "Hide password" else "Show password")
                    }
                }, modifier = Modifier.fillMaxWidth())
            err?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(16.dp))
            Button(onClick = { vm.login(email, pw) }, enabled = !busy && email.isNotBlank() && pw.isNotBlank(),
                shape = field, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(if (busy) "Signing in..." else "Sign in", fontWeight = FontWeight.SemiBold)
            }
        }
        Text("Secure sign-in · Works offline after setup", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
fun DeviceSetupScreen(vm: AppViewModel, profile: UserProfile) {
    var name by remember { mutableStateOf("") }
    var section by remember { mutableStateOf(profile.sections.firstOrNull().orEmpty()) }
    val err by vm.error.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val field = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically)
    ) {
        Brand("Register this device for ${profile.schoolId}")
        Panel(Modifier.fillMaxWidth()) {
            OutlinedTextField(name, { name = it }, label = { Text("Device name (e.g. Room 7 tablet)") }, shape = field, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(section, { section = it }, label = { Text("Assigned section (blank = any)") }, shape = field, modifier = Modifier.fillMaxWidth())
            err?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(16.dp))
            Button(onClick = { vm.registerDevice(name, section) }, enabled = !busy && name.isNotBlank(),
                shape = field, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Register device", fontWeight = FontWeight.SemiBold) }
            TextButton(onClick = vm::logout) { Text("Sign out") }
        }
    }
}

@Composable
private fun RevokedScreen(vm: AppViewModel) {
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        Panel(Modifier.fillMaxWidth(), border = MaterialTheme.colorScheme.error) {
            Text("This device has been revoked", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text("Scanning is disabled. Saved events stay on the device. Contact your administrator.", textAlign = TextAlign.Center)
            TextButton(onClick = vm::logout) { Text("Sign out") }
        }
    }
}

@Composable
private fun StatusStrip(vm: AppViewModel) {
    val online by vm.online.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainer) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (online) "● Online" else "● Offline – saving locally", style = MaterialTheme.typography.labelLarge,
                color = if (online) cs.secondary else cs.error, modifier = Modifier.weight(1f))
            if (pending > 0) Text("$pending pending", style = MaterialTheme.typography.labelMedium, color = cs.tertiary)
            TextButton(onClick = vm::syncNow) { Text("Sync") }
            TextButton(onClick = vm::logout) { Text("Sign out") }
        }
    }
}

@Composable
private fun Arrow() {
    Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun RoleCard(modifier: Modifier, icon: ImageVector, title: String, mine: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Panel(modifier.alpha(if (mine) 1f else 0.75f), border = if (mine) cs.primary else cs.outline, onClick = onClick) {
        Icon(icon, contentDescription = null, tint = if (mine) cs.primary else cs.onSurface, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(8.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(if (mine) "Your dashboard" else "Personal dashboard", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
    }
}

@Composable
private fun HomeScreen(c: AppContainer, vm: AppViewModel, profile: UserProfile, onOpenTab: (Int) -> Unit) {
    val online by vm.online.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()
    val last by vm.lastSync.collectAsStateWithLifecycle()
    val cs = MaterialTheme.colorScheme
    val lastText = if (last == 0L) "never" else DateTimeFormatter.ofPattern("MMM d HH:mm").format(Instant.ofEpochMilli(last).atZone(c.zone))
    var info by remember { mutableStateOf<HomeInfo?>(null) }
    val signedInAs = profile.role.lowercase().replaceFirstChar { it.uppercase() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Panel(
            Modifier.fillMaxWidth().riseIn(0), border = cs.primary.copy(alpha = 0.4f), container = Color(0xFF0B1426),
            onClick = {
                info = HomeInfo("Attendify Pro", "School attendance for Philippine schools.\nQR and LRN scanning, works offline and syncs when online.\n\nSigned in as ${profile.email} ($signedInAs).")
            }
        ) {
            Icon(Icons.Outlined.School, contentDescription = null, tint = cs.primary, modifier = Modifier.size(32.dp).floating())
            Spacer(Modifier.height(6.dp))
            Text("ATTENDIFY PRO", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text("School attendance and management platform", style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        Arrow()
        Row(Modifier.fillMaxWidth().riseIn(1), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RoleCard(Modifier.weight(1f), Icons.Outlined.VerifiedUser, "Administrator", profile.role == Roles.ADMIN) {
                if (profile.role == Roles.ADMIN) onOpenTab(TAB_DASHBOARD)
                else info = HomeInfo("Administrator", "Administrator tools are only for administrator accounts. You are signed in as $signedInAs.")
            }
            RoleCard(Modifier.weight(1f), Icons.Outlined.Slideshow, "Teacher", profile.role == Roles.TEACHER) {
                if (profile.role == Roles.TEACHER) onOpenTab(TAB_DASHBOARD) else onOpenTab(TAB_SCAN)
            }
        }
        Row(Modifier.fillMaxWidth().riseIn(2), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RoleCard(Modifier.weight(1f), Icons.Outlined.School, "Student", false) {
                info = HomeInfo("Student", "Student sign-in is not available in this version. Staff can open a student's QR ID from the Students tab.",
                    "Open Students") { onOpenTab(TAB_STUDENTS) }
            }
            RoleCard(Modifier.weight(1f), Icons.Outlined.People, "Parent", false) {
                info = HomeInfo("Parent", "Parent sign-in is not available in this version yet.")
            }
        }
        Arrow()
        Panel(Modifier.fillMaxWidth().riseIn(3), border = Color(0xFF14532D), container = Color(0xFF04140E), onClick = { onOpenTab(TAB_SCAN) }) {
            Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, tint = Green, modifier = Modifier.size(32.dp).pulsing())
            Spacer(Modifier.height(6.dp))
            Text("Attendance Engine", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("QR scanning · LRN · Offline sync", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Text("Pending sync: $pending · Last sync: $lastText", style = MaterialTheme.typography.bodySmall, color = Green)
        }
        Arrow()
        Panel(Modifier.fillMaxWidth().riseIn(4), onClick = {
            info = HomeInfo(
                "Firebase Backend",
                "${if (online) "Online" else "Offline - saving locally"}\nPending sync: $pending\nLast sync: $lastText\nSchool: ${profile.schoolId}",
                "Sync now"
            ) { vm.syncNow() }
        }) {
            Icon(Icons.Outlined.Storage, contentDescription = null, modifier = Modifier.size(32.dp))
            Spacer(Modifier.height(6.dp))
            Text("Firebase Backend", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Authentication · Firestore · Security Rules", style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (online) Icons.Outlined.Cloud else Icons.Outlined.CloudOff, contentDescription = null,
                    tint = if (online) Green else cs.error, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (online) "Online" else "Offline – saving locally", style = MaterialTheme.typography.labelLarge)
            }
            Text("${profile.email} · ${profile.schoolId}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
    }

    info?.let { d ->
        AlertDialog(
            onDismissRequest = { info = null },
            title = { Text(d.title) },
            text = { Text(d.text) },
            confirmButton = {
                if (d.actionLabel != null && d.action != null) TextButton(onClick = { d.action.invoke(); info = null }) { Text(d.actionLabel) }
                else TextButton(onClick = { info = null }) { Text("OK") }
            },
            dismissButton = if (d.actionLabel != null) ({ TextButton(onClick = { info = null }) { Text("Close") } }) else null
        )
    }
}

private data class HomeInfo(val title: String, val text: String, val actionLabel: String? = null, val action: (() -> Unit)? = null)

private const val TAB_SCAN = 1
private const val TAB_DASHBOARD = 2
private const val TAB_STUDENTS = 3

private data class NavTab(val label: String, val icon: ImageVector)

@Composable
fun MainTabs(c: AppContainer, vm: AppViewModel, profile: UserProfile) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf(
        NavTab("Home", Icons.Outlined.Home), NavTab("Scan", Icons.Outlined.QrCodeScanner),
        NavTab("Dashboard", Icons.Outlined.Dashboard), NavTab("Students", Icons.Outlined.People)
    )
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { StatusStrip(vm) },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                tabs.forEachIndexed { i, t ->
                    NavigationBarItem(selected = tab == i, onClick = { tab = i },
                        icon = { Icon(t.icon, contentDescription = t.label) }, label = { Text(t.label) })
                }
            }
        }
    ) { pad ->
        AnimatedContent(
            targetState = tab, modifier = Modifier.padding(pad),
            transitionSpec = {
                (fadeIn(tween(260)) + slideInVertically(tween(260)) { it / 24 }) togetherWith fadeOut(tween(140))
            },
            label = "tabs"
        ) { t ->
            when (t) {
                0 -> HomeScreen(c, vm, profile) { tab = it }
                1 -> ScanScreen(c)
                2 -> DashboardScreen(c, profile)
                else -> StudentsScreen(c, profile)
            }
        }
    }
}
package com.attendify.pro.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.animateContentSize
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.attendify.pro.AppContainer
import com.attendify.pro.data.local.StudentEntity
import com.attendify.pro.data.local.displayName
import com.attendify.pro.domain.RejectReason
import com.attendify.pro.domain.ScanResult

@Composable
fun ScanScreen(c: AppContainer) {
    val vm: ScanViewModel = viewModel(factory = VmFactory { ScanViewModel(c) })
    val result by vm.result.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var hasCam by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasCam = it }
    LaunchedEffect(Unit) { if (!hasCam) launcher.launch(Manifest.permission.CAMERA) }
    var torch by remember { mutableStateOf(false) }
    var hasFlash by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf("") }
    val shape = RoundedCornerShape(20.dp)

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Scan QR or school ID", style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(vm.currentSession(), Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().clip(shape).border(2.dp, MaterialTheme.colorScheme.primary, shape)) {
            if (hasCam) {
                QrScannerView(Modifier.fillMaxSize(), torch, { hasFlash = it }, vm::onQr)
                Surface(Modifier.align(Alignment.BottomCenter).padding(8.dp), shape = RoundedCornerShape(12.dp), color = Color.Black.copy(alpha = 0.55f)) {
                    Text("Hold the QR code, or the printed LRN on the ID, inside the frame", color = Color.White,
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                }
            } else {
                Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Camera permission is required to scan. You can still use manual LRN entry below.")
                    Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) { Text("Grant camera access") }
                }
            }
        }
        if (hasCam && hasFlash) OutlinedButton(onClick = { torch = !torch }) { Text(if (torch) "Flashlight off" else "Flashlight on") }
        ResultCard(result)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(manual, { manual = it.filter(Char::isDigit).take(12) }, label = { Text("Manual LRN (12 digits)") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
            Button(onClick = { vm.manual(manual); manual = "" }, enabled = manual.length == 12) { Text("Record") }
        }
    }
}

private fun reasonText(r: RejectReason) = when (r) {
    RejectReason.INVALID_QR -> "Code not recognised (no Attendify QR or 12-digit LRN found)"
    RejectReason.INVALID_LRN -> "LRN must be exactly 12 digits"
    RejectReason.UNKNOWN_STUDENT -> "Unknown student – not in this device's records"
    RejectReason.QR_REVOKED -> "This QR code was revoked"
    RejectReason.NOT_ENROLLED -> "Student is not actively enrolled"
    RejectReason.WRONG_SECTION -> "Student is not in this device's section"
}

private data class Look(val title: String, val bg: Color, val fg: Color, val student: StudentEntity?)

@Composable
fun ResultCard(r: ScanResult?) {
    if (r == null) {
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Text("Ready – show a QR code or school ID", Modifier.padding(14.dp), style = MaterialTheme.typography.titleMedium)
        }
        return
    }
    val look = when (r) {
        is ScanResult.Recorded -> Look("✔ ${r.status} · ${r.session}", Color(0xFFD7F5DD), Color(0xFF0B4F1F), r.student)
        is ScanResult.AlreadyRecorded -> Look("Already recorded: ${r.existingStatus} · ${r.session}", Color(0xFFFFE9BF), Color(0xFF5C3B00), r.student)
        is ScanResult.Rejected -> Look("✖ ${reasonText(r.reason)}", Color(0xFFFFDAD6), Color(0xFF7A0000), r.student)
    }
    Card(Modifier.fillMaxWidth().animateContentSize(), colors = CardDefaults.cardColors(containerColor = look.bg, contentColor = look.fg)) {
        Column(Modifier.padding(14.dp)) {
            Text(look.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            look.student?.let { StudentInfo(it) }
        }
    }
}

@Composable
fun StudentInfo(s: StudentEntity) {
    Text(s.displayName(), style = MaterialTheme.typography.titleLarge)
    Text("LRN ${s.lrn}")
    Text("Grade ${s.gradeLevel} · ${s.section} · SY ${s.schoolYear}")
    Text("Enrollment: ${s.enrollmentStatus}")
}
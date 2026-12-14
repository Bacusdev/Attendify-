package com.attendify.pro.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Session: ${vm.currentSession()}", style = MaterialTheme.typography.labelLarge)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (hasCam) QrScannerView(Modifier.fillMaxSize(), torch, { hasFlash = it }, vm::onQr)
            else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Camera permission is required to scan QR codes. You can still use manual LRN entry below.")
                Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) { Text("Grant camera access") }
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
    RejectReason.INVALID_QR -> "Invalid QR code"
    RejectReason.INVALID_LRN -> "LRN must be exactly 12 digits"
    RejectReason.UNKNOWN_STUDENT -> "Unknown student – not in this device's records"
    RejectReason.QR_REVOKED -> "This QR code was revoked"
    RejectReason.NOT_ENROLLED -> "Student is not actively enrolled"
    RejectReason.WRONG_SECTION -> "Student is not in this device's section"
}

@Composable
fun ResultCard(r: ScanResult?) {
    if (r == null) { Text("Ready to scan"); return }
    val (title, color, student) = when (r) {
        is ScanResult.Recorded -> Triple("✔ Recorded: ${r.status} (${r.session})", Color(0xFF2E7D32), r.student)
        is ScanResult.AlreadyRecorded -> Triple("Already recorded: ${r.existingStatus} (${r.session})", Color(0xFFEF6C00), r.student)
        is ScanResult.Rejected -> Triple("✖ Rejected: ${reasonText(r.reason)}", Color(0xFFC62828), r.student)
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(title, color = color, style = MaterialTheme.typography.titleMedium)
            if (student != null) StudentInfo(student)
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

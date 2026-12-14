package com.attendify.pro.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.attendify.pro.AppContainer
import com.attendify.pro.core.Permissions
import com.attendify.pro.core.QrPayload
import com.attendify.pro.core.UserProfile
import com.attendify.pro.data.local.StudentEntity
import com.attendify.pro.data.local.displayName
import com.attendify.pro.domain.StudentInput

@Composable
fun StudentsScreen(c: AppContainer, profile: UserProfile) {
    val vm: StudentsViewModel = viewModel(factory = VmFactory { StudentsViewModel(c) })
    val list by vm.students.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var editing by remember { mutableStateOf<StudentEntity?>(null) }
    var adding by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<StudentEntity?>(null) }
    var showQr by remember { mutableStateOf<StudentEntity?>(null) }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { vm.importCsv(ctx.contentResolver.openInputStream(it)?.bufferedReader()?.use { r -> r.readText() }.orEmpty()) }
    }
    val canManage = Permissions.canManageStudents(profile.role)

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(query, { vm.query.value = it }, label = { Text("Search by LRN or name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        if (canManage) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { adding = true }) { Text("Add student") }
            OutlinedButton(onClick = { csv.launch("*/*") }) { Text("Import CSV") }
        }
        msg?.let { Text(it) }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(list, key = { it.lrn }) { s ->
                Card(Modifier.fillMaxWidth().clickable { selected = s }) {
                    Column(Modifier.padding(10.dp)) {
                        Text(s.displayName(), style = MaterialTheme.typography.titleSmall)
                        Text("${s.lrn} · Grade ${s.gradeLevel} ${s.section} · ${s.enrollmentStatus}${if (s.qrRevoked) " · QR REVOKED" else ""}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    selected?.let { s ->
        AlertDialog(
            onDismissRequest = { selected = null }, title = { Text(s.displayName()) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    StudentInfo(s)
                    TextButton(onClick = { showQr = s; selected = null }) { Text("Show / print QR ID") }
                    if (canManage) {
                        TextButton(onClick = { editing = s; selected = null }) { Text("Edit") }
                        TextButton(onClick = { vm.regenerate(s.lrn); selected = null }) { Text("Regenerate QR (invalidates old)") }
                        TextButton(onClick = { vm.revokeQr(s.lrn); selected = null }) { Text("Revoke QR") }
                    }
                    if (Permissions.canDeactivateStudent(profile.role)) TextButton(onClick = { vm.deactivate(s.lrn); selected = null }) { Text("Deactivate enrollment") }
                }
            },
            confirmButton = { TextButton(onClick = { selected = null }) { Text("Close") } }
        )
    }
    showQr?.let { s ->
        val bmp = remember(s.qrToken) { QrImage.renderCard(QrPayload.encode(s.qrToken), s.displayName(), "Grade ${s.gradeLevel} · ${s.section}") }
        AlertDialog(
            onDismissRequest = { showQr = null }, title = { Text("QR ID") },
            text = { Image(bmp.asImageBitmap(), contentDescription = "Student QR ID", modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(onClick = { QrImage.print(ctx, bmp, "QR ID ${s.section}"); showQr = null }) { Text("Print") } },
            dismissButton = { TextButton(onClick = { showQr = null }) { Text("Close") } }
        )
    }
    if (adding) StudentForm(null, { adding = false }) { vm.save(it, true); adding = false }
    editing?.let { s -> StudentForm(s, { editing = null }) { vm.save(it, false); editing = null } }
}

@Composable
private fun StudentForm(initial: StudentEntity?, onDismiss: () -> Unit, onSave: (StudentInput) -> Unit) {
    var lrn by remember { mutableStateOf(initial?.lrn.orEmpty()) }
    var first by remember { mutableStateOf(initial?.firstName.orEmpty()) }
    var middle by remember { mutableStateOf(initial?.middleName.orEmpty()) }
    var last by remember { mutableStateOf(initial?.lastName.orEmpty()) }
    var grade by remember { mutableStateOf(initial?.gradeLevel.orEmpty()) }
    var section by remember { mutableStateOf(initial?.section.orEmpty()) }
    var sy by remember { mutableStateOf(initial?.schoolYear ?: "2026-2027") }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(if (initial == null) "Register student" else "Edit student") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(lrn, { lrn = it.filter(Char::isDigit).take(12) }, label = { Text("LRN (12 digits)") }, singleLine = true,
                    enabled = initial == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(first, { first = it }, label = { Text("First name") }, singleLine = true)
                OutlinedTextField(middle, { middle = it }, label = { Text("Middle name (optional)") }, singleLine = true)
                OutlinedTextField(last, { last = it }, label = { Text("Last name") }, singleLine = true)
                OutlinedTextField(grade, { grade = it }, label = { Text("Grade level") }, singleLine = true)
                OutlinedTextField(section, { section = it }, label = { Text("Section") }, singleLine = true)
                OutlinedTextField(sy, { sy = it }, label = { Text("School year") }, singleLine = true)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(StudentInput(lrn, first, middle.ifBlank { null }, last, grade, section, sy)) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

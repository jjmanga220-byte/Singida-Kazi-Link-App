package com.kazilink.singida

import android.util.Patterns
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class AccountModel : ViewModel() {
    companion object {
        fun validRegistration(name: String, password: String) =
            name.trim().length in 1..80 && password.length >= 8
    }
    private val auth = FirebaseAuth.getInstance()
    var uid by mutableStateOf(auth.currentUser?.uid)
    var busy by mutableStateOf(false)
    var error by mutableStateOf("")

    var resetNotice by mutableStateOf("")
        private set

    fun resetPassword(email: String) {
        if (busy) return
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            error = "Enter your email address first."
            return
        }
        error = ""
        busy = true
        viewModelScope.launch {
            val notice = "If an account exists for this address, check your inbox and spam folder for a password reset link."
            try {
                auth.sendPasswordResetEmail(email).await()
                resetNotice = notice
            } catch (_: com.google.firebase.auth.FirebaseAuthInvalidUserException) {
                resetNotice = notice
            } catch (_: Exception) {
                error = "Could not request a reset link. Check your connection and try again later."
            } finally { busy = false }
        }
    }

    fun dismissReset() { resetNotice = "" }

    var verified by mutableStateOf(auth.currentUser?.isEmailVerified == true)
        private set
    var verificationNotice by mutableStateOf("")
        private set
    var checking by mutableStateOf(false)
        private set

    fun dismissVerification() { verificationNotice = "" }

    fun verifyEmail(send: Boolean) {
        val user = auth.currentUser ?: return
        if (checking || verified) return
        checking = true
        val session = uid
        viewModelScope.launch {
            try {
                if (!send) user.reload().await()
                if (uid != session) return@launch
                verified = user.isEmailVerified
                if (verified) {
                    user.getIdToken(true).await()
                    verificationNotice = "Your email is verified."
                } else if (send) {
                    user.sendEmailVerification().await()
                    if (uid == session) verificationNotice =
                        "Open the link in your inbox or spam folder, then tap Check status in Profile."
                } else {
                    verificationNotice = "Your email is still unverified. Open the latest verification link first."
                }
            } catch (_: Exception) {
                if (uid == session) verificationNotice =
                    "Could not complete email verification. Try again later from Profile."
            } finally { checking = false }
        }
    }

    fun submit(email: String, password: String, name: String, register: Boolean, role: String, confirmation: String) {
        if (register && password != confirmation) {
            error = "Passwords do not match."
            return
        }
        if (!register && password.isBlank()) { error = "Enter your password."; return }
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches() ||
            register && !validRegistration(name, password)) {
            error = "Check your email, name and password (at least 8 characters)."
            return
        }
        busy = true
        error = ""
        viewModelScope.launch {
            try {
                val result = if (register) auth.createUserWithEmailAndPassword(email, password)
                    else auth.signInWithEmailAndPassword(email, password)
                val id = requireNotNull(result.await().user).uid
                val profile = FirebaseFirestore.getInstance().collection("users").document(id)
                if (register || !profile.get().await().exists()) {
                    val data = mutableMapOf<String, Any>("name" to name.ifBlank { email.substringBefore('@') },
                        "email" to email, "photoUrl" to "", "online" to false)
                    if (register) data["accountType"] = role
                    profile.set(data).await()
                }
                verified = auth.currentUser?.isEmailVerified == true
                uid = id
                if (register) verifyEmail(send = true)
            } catch (_: Exception) {
                auth.signOut()
                error = "Could not sign in or save your profile. Check your connection and credentials."
            } finally { busy = false }
        }
    }

    fun logout() {
        auth.signOut()
        uid = null
        verified = false
        verificationNotice = ""
    }
}

@Composable
fun Session(model: AccountModel = viewModel()) {
    val id = model.uid
    if (id != null) {
        if (model.verificationNotice.isNotEmpty()) AlertDialog(
            onDismissRequest = model::dismissVerification,
            title = { Text("Email verification") },
            text = { Text(model.verificationNotice) },
            confirmButton = { TextButton(onClick = model::dismissVerification) { Text("OK") } }
        )
        Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) { Home(id, model::logout) }
        return
    }
    var register by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var role by rememberSaveable { mutableStateOf("Worker") }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    fun toggle() {
        register = !register
        password = ""
        confirmation = ""
        model.error = ""
    }
    androidx.activity.compose.BackHandler(register && !model.busy) { toggle() }
    val action = if (register) "Register" else "Login"
    val green = Color(0xFF007447)
    val scheme = lightColorScheme(primary = green, secondaryContainer = Color(0xFFD6F5E5),
        onSecondaryContainer = Color(0xFF005335), surface = Color.White)
    MaterialTheme(colorScheme = scheme) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFFF4F7F5))) {
            val top = (maxHeight * if (register) .09f else .18f).coerceIn(48.dp, 180.dp)
            val cut = GenericShape { size, _ ->
                lineTo(size.width, 0f)
                lineTo(size.width, size.height * .78f)
                lineTo(0f, size.height)
                close()
            }
            Box(Modifier.fillMaxWidth().height(top + 295.dp).clip(cut)) {
                Image(painterResource(R.drawable.fern), null, Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Color(0x99003222)))
            }
            Column(Modifier.align(Alignment.TopCenter).widthIn(max = 490.dp).fillMaxWidth()
                .safeDrawingPadding().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)) {
                Spacer(Modifier.height(top))
                Text(if (register) "Register" else "Welcome", color = Color.White,
                    fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(if (register) "Create your new account" else "Log in to Kazi Link Singida",
                    color = Color.White)
                Spacer(Modifier.height(26.dp))
                Surface(shape = RoundedCornerShape(16.dp), shadowElevation = 10.dp, color = Color.White) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (register) Entry("Full name", name) { name = it.take(80) }
                        Entry("Email address", email, KeyboardType.Email) { email = it }
                        key(register) {
                            Entry("Password", password, KeyboardType.Password) { password = it }
                            if (register) Entry("Confirm password", confirmation, KeyboardType.Password) { confirmation = it }
                        }
                        if (register) {
                            Text("Account type", style = MaterialTheme.typography.labelLarge)
                            Roles(role) { role = it }
                        }
                        if (!register) TextButton(
                            onClick = { model.resetPassword(email.trim()) },
                            enabled = !model.busy, modifier = Modifier.align(Alignment.End)
                        ) { Text("Forgot password?") }
                        if (model.resetNotice.isNotEmpty()) AlertDialog(
                            onDismissRequest = model::dismissReset,
                            title = { Text("Password reset") },
                            text = { Text(model.resetNotice) },
                            confirmButton = { TextButton(onClick = model::dismissReset) { Text("OK") } }
                        )
                        if (model.error.isNotEmpty()) Text(model.error, color = scheme.error)
                        val gradient = Brush.horizontalGradient(listOf(Color(0xFF10945E), Color(0xFF006336)))
                        Button(onClick = {
                            model.submit(email.trim(), password, name.trim(), register, role, confirmation)
                        }, enabled = !model.busy, modifier = Modifier.padding(vertical = 10.dp)
                            .fillMaxWidth().height(52.dp).background(gradient, RoundedCornerShape(50)),
                            colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent)) {
                            if (model.busy) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White)
                            else Text(action, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        }
                    }
                }
                TextButton(onClick = ::toggle, enabled = !model.busy,
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 18.dp)) {
                    Text(if (register) "Back to login" else "Create account", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun Roles(selected: String, select: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf("Worker", "Employer").forEach { role ->
            FilterChip(selected == role, { select(role) }, { Text(role) })
        }
    }
}

@Composable
private fun Entry(label: String, value: String, type: KeyboardType = KeyboardType.Text, change: (String) -> Unit) {
    var visible by remember { mutableStateOf(false) }
    val secret = type == KeyboardType.Password
    TextField(value, change, Modifier.fillMaxWidth(), singleLine = true, label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = type),
        visualTransformation = if (secret && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = if (!secret) null else {
            { TextButton(onClick = { visible = !visible }) { Text(if (visible) "Hide" else "Show") } }
        },
        colors = TextFieldDefaults.colors(focusedContainerColor = Color.White,
            unfocusedContainerColor = Color.White, unfocusedIndicatorColor = Color(0xFFDBE5DF)))
}

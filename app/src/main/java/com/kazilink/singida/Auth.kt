package com.kazilink.singida

import android.util.Patterns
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

    fun submit(email: String, password: String, name: String, register: Boolean) {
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
                    profile.set(mapOf("name" to name.ifBlank { email.substringBefore('@') },
                        "email" to email, "photoUrl" to "", "online" to false)).await()
                }
                uid = id
            } catch (_: Exception) {
                auth.signOut()
                error = "Could not sign in or save your profile. Check your connection and credentials."
            } finally { busy = false }
        }
    }

    fun logout() {
        auth.signOut()
        uid = null
    }
}

@Composable
fun Session(model: AccountModel = viewModel()) {
    val id = model.uid
    if (id != null) {
        Home(id, model::logout)
        return
    }
    var register by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        if (register) OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
        OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true)
        OutlinedTextField(password, { password = it }, label = { Text("Password") },
            singleLine = true, visualTransformation = PasswordVisualTransformation())
        Text(model.error, color = MaterialTheme.colorScheme.error)
        Button(enabled = !model.busy, onClick = {
            model.submit(email.trim(), password, name.trim(), register)
        }) { Text(if (register) "Register" else "Log in") }
        TextButton(enabled = !model.busy, onClick = { register = !register }) {
            Text(if (register) "Already registered? Log in" else "Create an account")
        }
        if (model.busy) CircularProgressIndicator()
    }
}

package com.kazilink.singida

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.firebase.FirebaseApp
import com.kazilink.singida.ui.theme.KaziLinkSingidaTheme

class MainActivity : ComponentActivity() {
    var target by mutableStateOf<Pair<String?, String?>?>(null)
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        target = intent.getStringExtra("chatId") to intent.getStringExtra("receiverId")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        target = intent.getStringExtra("chatId") to intent.getStringExtra("receiverId")
        val configured = FirebaseApp.getApps(this).isNotEmpty()
        setContent {
            KaziLinkSingidaTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().imePadding().padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Kazi Link Singida", style = MaterialTheme.typography.headlineSmall)
                        if (configured) Session()
                        else Text("Add app/google-services.json and rebuild to connect.")
                    }
                }
            }
        }
    }
}

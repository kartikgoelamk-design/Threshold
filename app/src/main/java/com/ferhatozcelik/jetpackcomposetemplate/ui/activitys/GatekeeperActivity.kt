package com.ferhatozcelik.jetpackcomposetemplate.ui.activitys

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class GatekeeperActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val blockedPkg = intent.getStringExtra("blocked_pkg") ?: ""
        val appName = intent.getStringExtra("blocked_app_name") ?: "this app"

        setContent {
            val scope = rememberCoroutineScope()
            var input by remember { mutableStateOf("") }
            var loading by remember { mutableStateOf(false) }
            val messages = remember {
                mutableStateListOf("Gatekeeper" to "$appName is locked. What do you actually need to do?")
            }

            BackHandler { goHome() }

            Surface(
                modifier = Modifier.fillMaxSize(),
                color = Color(0xFF0D0F12)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .imePadding()
                        .padding(20.dp)
                ) {
                    Text(
                        text = "THRESHOLD",
                        color = Color(0xFF64B5F6),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp
                    )
                    Text(
                        text = "Paused: $appName",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
                    )

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(messages) { (sender, text) ->
                            val isUser = sender == "User"
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
                            ) {
                                Text(
                                    text = text,
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    modifier = Modifier
                                        .background(
                                            color = if (isUser) Color(0xFF1E3A5F) else Color(0xFF1C2026),
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .padding(14.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it },
                            placeholder = { Text("State your reason...", color = Color.Gray) },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            )
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(
                            enabled = !loading && input.isNotBlank(),
                            onClick = {
                                val userMsg = input.trim()
                                input = ""
                                messages.add("User" to userMsg)
                                loading = true

                                scope.launch {
                                    val verdict = GatekeeperEngine.evaluateRequest(
                                        this@GatekeeperActivity,
                                        appName,
                                        messages.toList()
                                    )
                                    loading = false
                                    messages.add("Gatekeeper" to verdict.reply)

                                    if (verdict.approved) {
                                        GatekeeperEngine.grantPass(this@GatekeeperActivity, blockedPkg, verdict.minutes)
                                        delay(900)
                                        finish()
                                    }
                                }
                            }
                        ) {
                            Text(if (loading) "..." else "Ask")
                        }
                    }

                    TextButton(
                        onClick = { goHome() },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text("Never mind, go back to work", color = Color.Gray)
                    }
                }
            }
        }
    }

    private fun goHome() {
        val home = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(home)
        finish()
    }
}

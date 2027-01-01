package com.ferhatozcelik.jetpackcomposetemplate

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val installedApps = try {
            packageManager.getInstalledApplications(0)
                .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 && it.packageName != packageName }
                .map { it.packageName to packageManager.getApplicationLabel(it).toString() }
                .sortedBy { it.second.lowercase() }
        } catch (_: Exception) {
            listOf(
                "com.google.android.youtube" to "YouTube",
                "com.instagram.android" to "Instagram",
                "com.reddit.frontpage" to "Reddit",
                "com.zhiliaoapp.musically" to "TikTok"
            )
        }

        setContent {
            var apiKey by remember { mutableStateOf(GatekeeperEngine.getApiKey(this)) }
            var goal by remember { mutableStateOf(GatekeeperEngine.getGoal(this)) }
            var strictness by remember { mutableStateOf(GatekeeperEngine.getStrictness(this)) }
            var blockedSet by remember { mutableStateOf(GatekeeperEngine.getBlockedPackages(this)) }

            Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF0D0F12)) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(16.dp)
                ) {
                    Text("Threshold", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(12.dp))

                    Button(
                        onClick = {
                            try {
                                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            } catch (_: Exception) {
                                startActivity(Intent(Settings.ACTION_SETTINGS))
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("1. Enable Threshold Accessibility Service")
                    }

                    Spacer(Modifier.height(12.dp))

                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = {
                            apiKey = it
                            GatekeeperEngine.setApiKey(this@MainActivity, it)
                        },
                        label = { Text("Gemini API Key (from aistudio.google.com)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )

                    Spacer(Modifier.height(8.dp))

                    OutlinedTextField(
                        value = goal,
                        onValueChange = {
                            goal = it
                            GatekeeperEngine.setGoal(this@MainActivity, it)
                        },
                        label = { Text("Your Focus Goal") },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )

                    Spacer(Modifier.height(8.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Balanced", "Strict", "Ruthless").forEach { level ->
                            FilterChip(
                                selected = strictness == level,
                                onClick = {
                                    strictness = level
                                    GatekeeperEngine.setStrictness(this@MainActivity, level)
                                },
                                label = { Text(level) }
                            )
                        }
                    }

                    Text(
                        "Apps Behind Threshold",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 14.dp, bottom = 6.dp)
                    )

                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(installedApps) { (pkg, name) ->
                            val isBlocked = blockedSet.contains(pkg)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        GatekeeperEngine.togglePackage(this@MainActivity, pkg)
                                        blockedSet = GatekeeperEngine.getBlockedPackages(this@MainActivity)
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(name, color = Color.White, fontSize = 15.sp)
                                    Text(pkg, color = Color.Gray, fontSize = 11.sp)
                                }
                                Switch(
                                    checked = isBlocked,
                                    onCheckedChange = {
                                        GatekeeperEngine.togglePackage(this@MainActivity, pkg)
                                        blockedSet = GatekeeperEngine.getBlockedPackages(this@MainActivity)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

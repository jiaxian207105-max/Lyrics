package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun ProviderTokenDialog(
    initialAppleToken: String,
    initialMusixmatchToken: String,
    onDismiss: () -> Unit,
    onVerifyAppleToken: (String, (Boolean, String) -> Unit) -> Unit,
    onSave: (appleToken: String, musixmatchToken: String) -> Unit
) {
    var appleToken by remember(initialAppleToken) { mutableStateOf(initialAppleToken) }
    var musixmatchToken by remember(initialMusixmatchToken) { mutableStateOf(initialMusixmatchToken) }
    var showAppleToken by remember { mutableStateOf(false) }
    var showMxmToken by remember { mutableStateOf(false) }
    var isVerifying by remember { mutableStateOf(false) }
    var verifyResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Filled.Key,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("Apple Music & Musixmatch 憑證") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Apple Music Media User Token（必填以取得逐字 TTML）",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )

                OutlinedTextField(
                    value = appleToken,
                    onValueChange = {
                        appleToken = it
                        verifyResult = null
                    },
                    label = { Text("media-user-token") },
                    placeholder = { Text("從 music.apple.com 瀏覽器 Cookie 複製") },
                    singleLine = true,
                    visualTransformation = if (showAppleToken) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(
                            onClick = { showAppleToken = !showAppleToken },
                            modifier = Modifier.testTag("toggle_apple_token_visibility")
                        ) {
                            Icon(
                                imageVector = if (showAppleToken) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (showAppleToken) "隱藏 Token" else "顯示 Token"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("apple_music_token_input")
                )

                Text(
                    text = "取得方式：在電腦瀏覽器登入 music.apple.com → 開啟開發者工具 (F12) → Application → Cookies → 複製 media-user-token 的值貼上。Access Token 會自動取得。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FilledTonalButton(
                        onClick = {
                            if (isVerifying) return@FilledTonalButton
                            isVerifying = true
                            verifyResult = null
                            onVerifyAppleToken(appleToken) { ok, msg ->
                                isVerifying = false
                                verifyResult = ok to msg
                            }
                        },
                        enabled = appleToken.isNotBlank() && !isVerifying,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("verify_apple_token_button")
                    ) {
                        if (isVerifying) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("驗證中…")
                        } else {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("測試連線")
                        }
                    }

                    if (appleToken.isNotBlank()) {
                        TextButton(
                            onClick = {
                                appleToken = ""
                                verifyResult = null
                            },
                            modifier = Modifier.testTag("clear_apple_token_button")
                        ) {
                            Text("清除")
                        }
                    }
                }

                verifyResult?.let { (ok, message) ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (ok) {
                            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (ok) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (ok) {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.onErrorContainer
                            },
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "Musixmatch User Token（選填，留空將自動取得）",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary
                )

                OutlinedTextField(
                    value = musixmatchToken,
                    onValueChange = { musixmatchToken = it },
                    label = { Text("Musixmatch User Token（選填）") },
                    placeholder = { Text("留空即可自動匿名取得") },
                    singleLine = true,
                    visualTransformation = if (showMxmToken) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(
                            onClick = { showMxmToken = !showMxmToken },
                            modifier = Modifier.testTag("toggle_mxm_token_visibility")
                        ) {
                            Icon(
                                imageVector = if (showMxmToken) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (showMxmToken) "隱藏 Token" else "顯示 Token"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("musixmatch_token_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(appleToken.trim(), musixmatchToken.trim())
                    onDismiss()
                },
                modifier = Modifier.testTag("save_provider_tokens_button")
            ) {
                Text("儲存設定")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

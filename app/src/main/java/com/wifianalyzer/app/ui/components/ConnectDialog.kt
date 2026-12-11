package com.wifianalyzer.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.wifianalyzer.app.R
import com.wifianalyzer.app.data.WifiNetwork

/**
 * Prompts the user for the passphrase of a network *they* control. The entered
 * value is passed straight to the official connection API — it is never stored,
 * logged, or tested against any other network.
 */
@Composable
fun ConnectDialog(
    network: WifiNetwork,
    onDismiss: () -> Unit,
    onConnect: (String) -> Unit,
    confirmLabel: String = "Connect",
    titlePrefix: String = "Connect to"
) {
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    val open = network.security.isOpen

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$titlePrefix ${network.displaySsid}") },
        text = {
            Column {
                Text(
                    text = if (open) {
                        "This is an open network — no password is required."
                    } else {
                        "Enter the password for this network. Only connect to networks " +
                            "you own or are authorized to use."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                if (!open) {
                    Spacer(Modifier.height(16.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        visualTransformation = if (visible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { visible = !visible }) {
                                Icon(
                                    painter = if (visible) painterResource(R.drawable.ic_visibility_off) else painterResource(R.drawable.ic_visibility),
                                    contentDescription = if (visible) "Hide password" else "Show password"
                                )
                            }
                        }
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Security: ${network.security.label} · ${network.band.label}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConnect(password) },
                enabled = open || password.isNotEmpty()
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

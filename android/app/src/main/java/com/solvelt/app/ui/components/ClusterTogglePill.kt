package com.solvelt.app.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.ui.theme.SolVeltTheme
import com.solvelt.app.ui.theme.semantic

/**
 * Compact 34dp cluster selector pill (`Devnet ▾` / `Mainnet ▾`) with status dot and
 * a crisp 2-item menu, saving ~50dp of top chrome over a full-width segmented bar.
 */
@Composable
fun ClusterMenuPill(
    selected: ClusterConfig,
    onSelect: (ClusterConfig) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val isDevnet = selected == ClusterConfig.DEVNET
    val dotColor = if (isDevnet) MaterialTheme.semantic.sandbox else MaterialTheme.semantic.success
    val containerColor = if (isDevnet) {
        MaterialTheme.semantic.sandboxContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = if (isDevnet) {
        MaterialTheme.semantic.onSandboxContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val borderColor = if (isDevnet) {
        MaterialTheme.semantic.sandbox.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    Box(modifier = modifier) {
        Surface(
            onClick = { expanded = true },
            shape = RoundedCornerShape(50),
            color = containerColor,
            contentColor = contentColor,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier
                .heightIn(min = 34.dp)
                .semantics { contentDescription = "Cluster: ${selected.label}. Tap to switch" },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Text(
                    text = if (isDevnet) "Devnet" else "Mainnet",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "▾",
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.7f),
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            ClusterConfig.entries.forEach { option ->
                val optionIsDevnet = option == ClusterConfig.DEVNET
                val optionSelected = option == selected
                DropdownMenuItem(
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (optionSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (optionSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (optionIsDevnet) "Free test checkout" else "Live USDC & Jupiter V2",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    leadingIcon = {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (optionIsDevnet) MaterialTheme.semantic.sandbox else MaterialTheme.semantic.success),
                        )
                    },
                    trailingIcon = if (optionSelected) {
                        {
                            Text(
                                text = "✓",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    } else null,
                    onClick = {
                        expanded = false
                        if (!optionSelected) onSelect(option)
                    },
                )
            }
        }
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ClusterMenuPillPreview() {
    SolVeltTheme {
        Surface {
            Row(
                modifier = Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ClusterMenuPill(selected = ClusterConfig.DEVNET, onSelect = {})
                ClusterMenuPill(selected = ClusterConfig.MAINNET, onSelect = {})
            }
        }
    }
}

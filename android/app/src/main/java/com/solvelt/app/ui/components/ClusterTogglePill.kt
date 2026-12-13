package com.solvelt.app.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.ui.theme.SolVeltTheme
import com.solvelt.app.ui.theme.semantic

/**
 * Connected Material 3 Expressive button group toggling between clusters, with morphing shapes
 * and distinct semantic coloring (amber "sandbox" for Devnet, brand violet for Mainnet).
 */
@Composable
fun ClusterTogglePill(
    selected: ClusterConfig,
    onSelect: (ClusterConfig) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = ClusterConfig.entries
    val colors = MaterialTheme.colorScheme
    val semantic = MaterialTheme.semantic

    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, option ->
            val isSelected = option == selected
            val shapes = when (index) {
                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            val toggleColors = ToggleButtonDefaults.colors(
                containerColor = colors.surfaceContainerHigh,
                contentColor = colors.onSurfaceVariant,
                checkedContainerColor = if (option == ClusterConfig.DEVNET) semantic.sandboxContainer else colors.primaryContainer,
                checkedContentColor = if (option == ClusterConfig.DEVNET) semantic.onSandboxContainer else colors.onPrimaryContainer,
            )

            ToggleButton(
                checked = isSelected,
                onCheckedChange = { checked -> if (checked) onSelect(option) },
                modifier = Modifier
                    .weight(1f)
                    .semantics { role = Role.RadioButton },
                shapes = shapes,
                colors = toggleColors,
            ) {
                Text(
                    text = option.label,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ClusterTogglePillPreview() {
    SolVeltTheme {
        Surface {
            ClusterTogglePill(
                selected = ClusterConfig.DEVNET,
                onSelect = {},
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

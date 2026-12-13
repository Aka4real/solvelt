package com.solvelt.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.ui.theme.SolVeltMotion
import com.solvelt.app.ui.theme.semantic

/**
 * Pill-shaped segmented toggle between clusters. The selected indicator slides on a spring and
 * changes color per cluster (amber "sandbox" for Devnet, brand violet for Mainnet).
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

    BoxWithConstraints(
        modifier = modifier
            .height(48.dp)
            .clip(CircleShape)
            .background(colors.surfaceContainerHigh)
            .padding(4.dp)
            .selectableGroup(),
    ) {
        val segmentWidth = maxWidth / options.size
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * options.indexOf(selected),
            animationSpec = SolVeltMotion.spatial(),
            label = "clusterIndicatorOffset",
        )
        val indicatorColor by animateColorAsState(
            targetValue = if (selected == ClusterConfig.DEVNET) semantic.sandboxContainer else colors.primaryContainer,
            animationSpec = SolVeltMotion.effects(),
            label = "clusterIndicatorColor",
        )

        Box(
            Modifier
                .offset { IntOffset(indicatorOffset.roundToPx(), 0) }
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(indicatorColor),
        )

        Row(Modifier.fillMaxSize()) {
            options.forEach { option ->
                val isSelected = option == selected
                val textColor by animateColorAsState(
                    targetValue = when {
                        !isSelected -> colors.onSurfaceVariant
                        option == ClusterConfig.DEVNET -> semantic.onSandboxContainer
                        else -> colors.onPrimaryContainer
                    },
                    animationSpec = SolVeltMotion.effects(),
                    label = "clusterLabelColor",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .selectable(
                            selected = isSelected,
                            role = Role.RadioButton,
                            onClick = { onSelect(option) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = option.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = textColor,
                    )
                }
            }
        }
    }
}

package com.solvelt.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.solvelt.app.ui.theme.SolVeltMotion

private val OuterRadius = 24.dp
private val InnerRadius = 6.dp

/**
 * Material 3 split button: a primary action segment and a trailing chevron segment that opens a
 * menu of related actions. The segments are separated by a 2dp gap with tight inner corners; when
 * the menu opens the chevron segment rounds out and the chevron flips, both on springs.
 *
 * [menuContent] receives a `dismiss` callback to close the menu after an item is chosen.
 */
@Composable
fun SplitActionButton(
    label: String,
    onClick: () -> Unit,
    menuContent: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    menuContentDescription: String = "More actions",
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
) {
    var expanded by remember { mutableStateOf(false) }

    val trailingStartCorner by animateDpAsState(
        targetValue = if (expanded) OuterRadius else InnerRadius,
        animationSpec = SolVeltMotion.spatial(),
        label = "splitTrailingCorner",
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = SolVeltMotion.spatial(),
        label = "splitChevron",
    )
    val container by animateColorAsState(
        targetValue = if (enabled) containerColor else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
        animationSpec = SolVeltMotion.effects(),
        label = "splitContainer",
    )
    val content by animateColorAsState(
        targetValue = if (enabled) contentColor else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
        animationSpec = SolVeltMotion.effects(),
        label = "splitContent",
    )

    Row(
        modifier = modifier.height(48.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(
                topStart = OuterRadius,
                bottomStart = OuterRadius,
                topEnd = InnerRadius,
                bottomEnd = InnerRadius,
            ),
            color = container,
            contentColor = content,
            modifier = Modifier.fillMaxHeight(),
        ) {
            Box(Modifier.padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
                Text(label, style = MaterialTheme.typography.labelLarge)
            }
        }

        Box {
            Surface(
                onClick = { expanded = !expanded },
                enabled = enabled,
                shape = RoundedCornerShape(
                    topStart = trailingStartCorner,
                    bottomStart = trailingStartCorner,
                    topEnd = OuterRadius,
                    bottomEnd = OuterRadius,
                ),
                color = container,
                contentColor = content,
                modifier = Modifier
                    .width(48.dp)
                    .fillMaxHeight()
                    .semantics { contentDescription = menuContentDescription },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    ChevronDown(color = content, modifier = Modifier.rotate(chevronRotation))
                }
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                menuContent { expanded = false }
            }
        }
    }
}

/** Drawn chevron so the app doesn't need the material-icons dependency. */
@Composable
private fun ChevronDown(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.2f, h * 0.38f)
            lineTo(w * 0.5f, h * 0.66f)
            lineTo(w * 0.8f, h * 0.38f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = w * 0.1f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

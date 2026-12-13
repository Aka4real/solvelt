package com.solvelt.app.ui.components

import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.solvelt.app.ui.theme.SolVeltTheme

/**
 * Official Material 3 Expressive split button wrapping [SplitButtonLayout]: a primary action
 * segment paired with a trailing chevron menu segment that morphs corner shape and rotates on
 * the active [MaterialTheme.motionScheme].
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
) {
    var expanded by remember { mutableStateOf(false) }

    LaunchedEffect(enabled) {
        if (!enabled) expanded = false
    }

    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "splitChevron",
    )
    val buttonColors = ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
    )

    SplitButtonLayout(
        modifier = modifier,
        leadingButton = {
            SplitButtonDefaults.LeadingButton(
                onClick = onClick,
                enabled = enabled,
                colors = buttonColors,
                shapes = SplitButtonDefaults.leadingButtonShapesFor(SplitButtonDefaults.SmallContainerHeight),
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge)
            }
        },
        trailingButton = {
            Box {
                SplitButtonDefaults.TrailingButton(
                    checked = expanded,
                    onCheckedChange = { expanded = it },
                    enabled = enabled,
                    colors = buttonColors,
                    shapes = SplitButtonDefaults.trailingButtonShapesFor(SplitButtonDefaults.SmallContainerHeight),
                    modifier = Modifier.semantics { contentDescription = menuContentDescription },
                ) {
                    ChevronDown(modifier = Modifier.rotate(chevronRotation))
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    menuContent { expanded = false }
                }
            }
        },
    )
}

/** Drawn chevron so the app doesn't need the material-icons dependency. */
@Composable
private fun ChevronDown(modifier: Modifier = Modifier) {
    val tint = LocalContentColor.current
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
            color = tint,
            style = Stroke(width = w * 0.1f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun SplitActionButtonPreview() {
    SolVeltTheme {
        Surface {
            SplitActionButton(
                label = "Connected · Ho5v…bjfU",
                onClick = {},
                modifier = Modifier.padding(16.dp),
                menuContent = { dismiss ->
                    DropdownMenuItem(text = { Text("Copy address") }, onClick = dismiss)
                    DropdownMenuItem(text = { Text("Disconnect") }, onClick = dismiss)
                },
            )
        }
    }
}

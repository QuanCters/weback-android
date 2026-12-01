package com.weback.robot.map.fixture

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.weback.robot.R

/** Draw into the same bounds as the fixture raster, whose origin is the top-left pixel. */
@Composable
internal fun SyntheticPoseMarker(
    scope: SyntheticMapScope,
    sample: SyntheticPoseSample?,
    nowMs: Long,
    modifier: Modifier = Modifier
) {
    val pose = sample?.project(scope, nowMs) ?: return
    val description = stringResource(R.string.fixture_pose_description,
        pose.pixel.x, pose.pixel.y, pose.headingDegrees, pose.uncertaintyPixels)
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier.testTag("fixture_pose_marker").semantics { contentDescription = description }) {
        val cell = minOf(size.width / scope.width, size.height / scope.height)
        val left = (size.width - scope.width * cell) / 2
        val top = (size.height - scope.height * cell) / 2
        val center = Offset(left + (pose.pixel.x + 0.5).toFloat() * cell, top + (pose.pixel.y + 0.5).toFloat() * cell)
        val direction = Offset(pose.direction.x.toFloat(), pose.direction.y.toFloat())
        clipRect(left, top, left + scope.width * cell, top + scope.height * cell) {
            drawCircle(color, radius = cell * 0.18f, center = center)
            drawLine(color, center, center + direction * (cell * 0.8f), strokeWidth = cell * 0.12f)
        }
    }
}

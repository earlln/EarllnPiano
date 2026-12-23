package com.earlln.piano.ui.notation

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** A metronome: its body, open in the middle, and the pendulum swung to the right. */
val MetronomeIcon: ImageVector by lazy {
    ImageVector.Builder("Metronome", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
            // The body, and the window cut out of it.
            moveTo(5.5f, 21f); lineTo(9f, 3f); lineTo(15f, 3f); lineTo(18.5f, 21f); close()
            moveTo(8.2f, 19f); lineTo(10.6f, 5f); lineTo(13.4f, 5f); lineTo(15.8f, 19f); close()
        }
        path(fill = SolidColor(Color.Black)) {
            // The pendulum, from its pivot low in the body, and its weight.
            moveTo(10.88f, 17.02f); lineTo(14.68f, 5.82f); lineTo(15.72f, 6.18f); lineTo(11.92f, 17.38f); close()
            moveTo(15.02f, 10.25f); lineTo(12.75f, 9.48f); lineTo(11.98f, 11.75f); lineTo(14.25f, 12.52f); close()
            // The foot it stands on.
            moveTo(5f, 19.5f); lineTo(19f, 19.5f); lineTo(19f, 21f); lineTo(5f, 21f); close()
        }
    }.build()
}

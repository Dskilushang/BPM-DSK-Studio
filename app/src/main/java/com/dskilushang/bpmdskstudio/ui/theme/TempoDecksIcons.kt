package com.dskilushang.bpmdskstudio.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight, dependency-free vector icon set tailored to BPM-DSK Studio Pro
 * (24x24 viewport, clean geometric strokes & fills consistent with Tempo Decks).
 */
object TempoDecksIcons {

    val Play: ImageVector by lazy {
        vector("Play") {
            path(fill = SolidColor(Color.White)) {
                moveTo(7f, 5f)
                lineTo(19f, 12f)
                lineTo(7f, 19f)
                close()
            }
        }
    }

    val Pause: ImageVector by lazy {
        vector("Pause") {
            path(fill = SolidColor(Color.White)) {
                moveTo(6f, 5f); lineTo(10f, 5f); lineTo(10f, 19f); lineTo(6f, 19f); close()
                moveTo(14f, 5f); lineTo(18f, 5f); lineTo(18f, 19f); lineTo(14f, 19f); close()
            }
        }
    }

    val Stop: ImageVector by lazy {
        vector("Stop") {
            path(fill = SolidColor(Color.White)) {
                moveTo(6f, 6f); lineTo(18f, 6f); lineTo(18f, 18f); lineTo(6f, 18f); close()
            }
        }
    }

    val FolderOpen: ImageVector by lazy {
        vector("FolderOpen") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 7f)
                lineTo(3f, 18f)
                lineTo(21f, 18f)
                lineTo(21f, 9f)
                lineTo(12f, 9f)
                lineTo(10f, 6.5f)
                lineTo(3f, 6.5f)
                close()
            }
        }
    }

    val SampleGrid: ImageVector by lazy {
        vector("SampleGrid") {
            path(fill = SolidColor(Color.White)) {
                val coords = listOf(4f, 10f, 16f)
                for (y in coords) {
                    for (x in coords) {
                        moveTo(x, y); lineTo(x + 4f, y); lineTo(x + 4f, y + 4f); lineTo(x, y + 4f); close()
                    }
                }
            }
        }
    }

    val Playlist: ImageVector by lazy {
        vector("Playlist") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(4f, 7f); lineTo(16f, 7f)
                moveTo(4f, 12f); lineTo(16f, 12f)
                moveTo(4f, 17f); lineTo(12f, 17f)
            }
            path(fill = SolidColor(Color.White)) {
                moveTo(16f, 14f); lineTo(21f, 17f); lineTo(16f, 20f); close()
            }
        }
    }

    val Library: ImageVector by lazy {
        vector("Library") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 4f); lineTo(5f, 20f)
                moveTo(10f, 4f); lineTo(10f, 20f)
                moveTo(15f, 5f); lineTo(19f, 20f)
            }
        }
    }

    val Equalizer: ImageVector by lazy {
        vector("Equalizer") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(6f, 4f); lineTo(6f, 20f)
                moveTo(12f, 4f); lineTo(12f, 20f)
                moveTo(18f, 4f); lineTo(18f, 20f)
                moveTo(4f, 9f); lineTo(8f, 9f)
                moveTo(10f, 15f); lineTo(14f, 15f)
                moveTo(16f, 11f); lineTo(20f, 11f)
            }
        }
    }

    val LayoutSplit: ImageVector by lazy {
        vector("LayoutSplit") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 5f); lineTo(21f, 5f); lineTo(21f, 19f); lineTo(3f, 19f); close()
                moveTo(12f, 5f); lineTo(12f, 19f)
            }
        }
    }

    val Refresh: ImageVector by lazy {
        vector("Refresh") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(19f, 12f)
                arcTo(7f, 7f, 0f, true, true, 16.95f, 7.05f)
                moveTo(19f, 4f); lineTo(19f, 8.5f); lineTo(14.5f, 8.5f)
            }
        }
    }

    val Close: ImageVector by lazy {
        vector("Close") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(6f, 6f); lineTo(18f, 18f)
                moveTo(18f, 6f); lineTo(6f, 18f)
            }
        }
    }

    val ChevronDown: ImageVector by lazy {
        vector("ChevronDown") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f)
            }
        }
    }

    val Add: ImageVector by lazy {
        vector("Add") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(12f, 5f); lineTo(12f, 19f)
                moveTo(5f, 12f); lineTo(19f, 12f)
            }
        }
    }

    val SwapHoriz: ImageVector by lazy {
        vector("SwapHoriz") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 9f); lineTo(19f, 9f); lineTo(15.5f, 5.5f)
                moveTo(19f, 15f); lineTo(5f, 15f); lineTo(8.5f, 18.5f)
            }
        }
    }

    val MoreVert: ImageVector by lazy {
        vector("MoreVert") {
            path(fill = SolidColor(Color.White), pathFillType = PathFillType.NonZero) {
                val ys = listOf(6f, 12f, 18f)
                for (y in ys) {
                    moveTo(13.5f, y)
                    arcTo(1.5f, 1.5f, 0f, true, true, 10.5f, y)
                    arcTo(1.5f, 1.5f, 0f, true, true, 13.5f, y)
                }
            }
        }
    }

    val Warning: ImageVector by lazy {
        vector("Warning") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 4f); lineTo(21f, 19f); lineTo(3f, 19f); close()
                moveTo(12f, 10f); lineTo(12f, 14f)
                moveTo(12f, 16.5f); lineTo(12f, 17f)
            }
        }
    }

    val Search: ImageVector by lazy {
        vector("Search") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(16.5f, 10.5f)
                arcTo(6f, 6f, 0f, true, true, 4.5f, 10.5f)
                arcTo(6f, 6f, 0f, true, true, 16.5f, 10.5f)
                moveTo(15f, 15f); lineTo(20f, 20f)
            }
        }
    }

    val Edit: ImageVector by lazy {
        vector("Edit") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 20f); lineTo(8.2f, 19f); lineTo(19f, 8.2f); lineTo(15.8f, 5f); lineTo(5f, 15.8f); close()
            }
        }
    }

    val Trash: ImageVector by lazy {
        vector("Trash") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 7f); lineTo(19f, 7f)
                moveTo(9f, 7f); lineTo(9f, 4.5f); lineTo(15f, 4.5f); lineTo(15f, 7f)
                moveTo(7f, 7f); lineTo(8f, 19.5f); lineTo(16f, 19.5f); lineTo(17f, 7f)
                moveTo(10.5f, 11f); lineTo(10.5f, 16f)
                moveTo(13.5f, 11f); lineTo(13.5f, 16f)
            }
        }
    }

    val Terminal: ImageVector by lazy {
        vector("Terminal") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 6f); lineTo(20f, 6f); lineTo(20f, 18f); lineTo(4f, 18f); close()
                moveTo(7.5f, 10f); lineTo(10.5f, 12f); lineTo(7.5f, 14f)
                moveTo(12.5f, 14f); lineTo(16.5f, 14f)
            }
        }
    }

    val ArrowUp: ImageVector by lazy {
        vector("ArrowUp") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 18f); lineTo(12f, 6f)
                moveTo(7f, 11f); lineTo(12f, 6f); lineTo(17f, 11f)
            }
        }
    }

    val ArrowDown: ImageVector by lazy {
        vector("ArrowDown") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 6f); lineTo(12f, 18f)
                moveTo(7f, 13f); lineTo(12f, 18f); lineTo(17f, 13f)
            }
        }
    }

    val Import: ImageVector by lazy {
        vector("Import") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 4f); lineTo(12f, 14f)
                moveTo(8f, 10f); lineTo(12f, 14f); lineTo(16f, 10f)
                moveTo(5f, 18f); lineTo(19f, 18f)
            }
        }
    }

    val Export: ImageVector by lazy {
        vector("Export") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 14f); lineTo(12f, 4f)
                moveTo(8f, 8f); lineTo(12f, 4f); lineTo(16f, 8f)
                moveTo(5f, 18f); lineTo(19f, 18f)
            }
        }
    }

    val Link: ImageVector by lazy {
        vector("Link") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9f, 15f); lineTo(15f, 9f)
                moveTo(11f, 6f); lineTo(13.5f, 3.5f)
                moveTo(18f, 11f); lineTo(20.5f, 8.5f)
                moveTo(6f, 13f); lineTo(3.5f, 15.5f)
                moveTo(13f, 18f); lineTo(10.5f, 20.5f)
            }
        }
    }

    val SkipPrevious: ImageVector by lazy {
        vector("SkipPrevious") {
            path(fill = SolidColor(Color.White)) {
                moveTo(5f, 6f); lineTo(7.5f, 6f); lineTo(7.5f, 18f); lineTo(5f, 18f); close()
                moveTo(18.5f, 6f); lineTo(9f, 12f); lineTo(18.5f, 18f); close()
            }
        }
    }

    val SkipNext: ImageVector by lazy {
        vector("SkipNext") {
            path(fill = SolidColor(Color.White)) {
                moveTo(5.5f, 6f); lineTo(15f, 12f); lineTo(5.5f, 18f); close()
                moveTo(16.5f, 6f); lineTo(19f, 6f); lineTo(19f, 18f); lineTo(16.5f, 18f); close()
            }
        }
    }

    val FastRewind: ImageVector by lazy {
        vector("FastRewind") {
            path(fill = SolidColor(Color.White)) {
                moveTo(11.5f, 6.5f); lineTo(3.5f, 12f); lineTo(11.5f, 17.5f); close()
                moveTo(20.5f, 6.5f); lineTo(12.5f, 12f); lineTo(20.5f, 17.5f); close()
            }
        }
    }

    val FastForward: ImageVector by lazy {
        vector("FastForward") {
            path(fill = SolidColor(Color.White)) {
                moveTo(3.5f, 6.5f); lineTo(11.5f, 12f); lineTo(3.5f, 17.5f); close()
                moveTo(12.5f, 6.5f); lineTo(20.5f, 12f); lineTo(12.5f, 17.5f); close()
            }
        }
    }

    val PlayPause: ImageVector by lazy {
        vector("PlayPause") {
            path(fill = SolidColor(Color.White)) {
                moveTo(3.5f, 6f); lineTo(12f, 12f); lineTo(3.5f, 18f); close()
                moveTo(14f, 6f); lineTo(16.5f, 6f); lineTo(16.5f, 18f); lineTo(14f, 18f); close()
                moveTo(18.5f, 6f); lineTo(21f, 6f); lineTo(21f, 18f); lineTo(18.5f, 18f); close()
            }
        }
    }

    val Eject: ImageVector by lazy {
        vector("Eject") {
            path(fill = SolidColor(Color.White)) {
                moveTo(12f, 5f); lineTo(19f, 14f); lineTo(5f, 14f); close()
                moveTo(5f, 16.5f); lineTo(19f, 16.5f); lineTo(19f, 19f); lineTo(5f, 19f); close()
            }
        }
    }

    val ArrowLeft: ImageVector by lazy {
        vector("ArrowLeft") {
            path(fill = SolidColor(Color.White)) {
                moveTo(16f, 5.5f); lineTo(7f, 12f); lineTo(16f, 18.5f); close()
            }
        }
    }

    val ArrowRight: ImageVector by lazy {
        vector("ArrowRight") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 12f); lineTo(18.5f, 12f)
                moveTo(13.5f, 7f); lineTo(18.5f, 12f); lineTo(13.5f, 17f)
            }
        }
    }

    val Repeat: ImageVector by lazy {
        vector("Repeat") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(17f, 5f); lineTo(20f, 8f); lineTo(17f, 11f)
                moveTo(4f, 11f); lineTo(4f, 9f); lineTo(6f, 8f); lineTo(19.5f, 8f)
                moveTo(7f, 19f); lineTo(4f, 16f); lineTo(7f, 13f)
                moveTo(20f, 13f); lineTo(20f, 15f); lineTo(18f, 16f); lineTo(4.5f, 16f)
            }
        }
    }

    val Shuffle: ImageVector by lazy {
        vector("Shuffle") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 7f); lineTo(9f, 7f); lineTo(15f, 17f); lineTo(20f, 17f)
                moveTo(17.5f, 14.5f); lineTo(20f, 17f); lineTo(17.5f, 19.5f)
                moveTo(4f, 17f); lineTo(9f, 17f); lineTo(11f, 13.8f)
                moveTo(13f, 10.2f); lineTo(15f, 7f); lineTo(20f, 7f)
                moveTo(17.5f, 4.5f); lineTo(20f, 7f); lineTo(17.5f, 9.5f)
            }
        }
    }

    private fun vector(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply(block).build()
}

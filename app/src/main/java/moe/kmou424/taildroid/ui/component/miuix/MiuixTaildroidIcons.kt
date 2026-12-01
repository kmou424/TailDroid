package moe.kmou424.taildroid.ui.component.miuix

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

internal object MiuixTaildroidIcons {
    val Home by icon("Home", "M4 10.5 12 4l8 6.5V19a1.5 1.5 0 0 1-1.5 1.5H14.5v-5.5h-5v5.5H5.5A1.5 1.5 0 0 1 4 19v-8.5Z")
    val MeshNodes by icon(
        "MeshNodes",
        circle(12f, 12f, 2.6f) + circle(12f, 5f, 2f) + circle(5.5f, 17.5f, 2f) + circle(18.5f, 17.5f, 2f) +
            "M12 7v2.4M9.8 13.5 7.2 16M14.2 13.5l2.6 2.5",
    )
    val Power by icon("Power", "M12 3v8M6.8 6.4a7.5 7.5 0 1 0 10.4 0")
    val IpStack by icon(
        "IpStack",
        roundedRect(3.5f, 4.5f, 17f, 6f, 2f) + roundedRect(3.5f, 13.5f, 17f, 6f, 2f),
        fill = circle(7.5f, 7.5f, 0.8f) + circle(7.5f, 16.5f, 0.8f),
    )
    val Globe by icon("Globe", circle(12f, 12f, 9f) + "M3.6 9h16.8M3.6 15h16.8M12 3a13 13 0 0 1 0 18M12 3a13 13 0 0 0 0 18")
    val Bolt by icon("Bolt", "M13 3 4.5 13.5H12L11 21l8.5-10.5H12L13 3Z")
    val Chip by icon(
        "Chip",
        roundedRect(6f, 6f, 12f, 12f, 2.5f) + "M9 2.5v3.5M15 2.5v3.5M9 18v3.5M15 18v3.5M2.5 9H6M2.5 15H6M18 9h3.5M18 15h3.5",
    )
    val Shield by icon("Shield", "M12 3 5 6v5.5c0 4.5 3 8.2 7 9.5 4-1.3 7-5 7-9.5V6l-7-3Z")
    val Route by icon("Route", circle(6f, 18f, 2.5f) + circle(18f, 6f, 2.5f) + "M8.5 18H13a3 3 0 0 0 3-3V8.5")
    val Terminal by icon("Terminal", roundedRect(3.5f, 4.5f, 17f, 15f, 2.5f) + "M7.5 10l2.5 2-2.5 2M12.5 14h4")
    val Palette by icon("Palette", circle(12f, 12f, 8.5f) + "M12 3.5v17M12 7.5l4.5 4.5M12 12l4 4")
    val CheckCircle by icon("CheckCircle", circle(12f, 12f, 9f) + "M8.5 12.3l2.4 2.4 4.8-5.1")
    val CloudOff by icon(
        "CloudOff",
        "M3 3l18 18M5.1 8.9A5.5 5.5 0 0 0 7.5 19h7.6M8.7 5.2A6.5 6.5 0 0 1 17.4 10H18a4.5 4.5 0 0 1 3.6 7.2",
    )
    val UploadArrow by icon("UploadArrow", "M12 16V4m0 0-4.5 4.5M12 4l4.5 4.5M4 20h16")
    val DownloadArrow by icon("DownloadArrow", "M12 4v12m0 0-4.5-4.5M12 16l4.5-4.5M4 20h16")
    val Laptop by icon("Laptop", roundedRect(4f, 5f, 16f, 11f, 2f) + "M2 19h20")
    val Television by icon("Television", roundedRect(3f, 4f, 18f, 13f, 2f) + "M8 21h8M12 17v4")
    val ServerRack by icon("ServerRack", roundedRect(4f, 4f, 16f, 6f, 1.8f) + roundedRect(4f, 14f, 16f, 6f, 1.8f))
    val AccountCircle by icon("AccountCircle", circle(12f, 12f, 9f) + circle(12f, 9f, 2.7f) + "M5.7 18.4a7 7 0 0 1 12.6 0")
    val Traffic by icon("Traffic", "M7 17V5m0 0-3 3m3-3 3 3M17 7v12m0 0-3-3m3 3 3-3")
    val Standby by icon("Standby", "M19.5 14.5A7.5 7.5 0 0 1 9.5 4.5a7.5 7.5 0 1 0 10 10Z")
    val More by icon("More", "", fill = circle(12f, 5.5f, 1.4f) + circle(12f, 12f, 1.4f) + circle(12f, 18.5f, 1.4f))
    val Add by icon("Add", "M12 5v14M5 12h14")
    val Close by icon("Close", "M6 6l12 12M18 6 6 18")
    val Refresh by icon("Refresh", "M20 12a8 8 0 1 1-2.3-5.6L20 8.5M20 4v4.5h-4.5")
    val Copy by icon("Copy", roundedRect(9f, 9f, 11f, 11f, 2f) + "M5 15H4a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1h10a1 1 0 0 1 1 1v1")
    val Share by icon(
        "Share",
        circle(18f, 5f, 2.5f) + circle(6f, 12f, 2.5f) + circle(18f, 19f, 2.5f) + "M8.3 13.3l7.4 4.4M15.7 6.3l-7.4 4.4",
    )
    val SignOut by icon("SignOut", "M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4M16 17l5-5-5-5M21 12H9")
    val File by icon("File", "M14 3.5H7a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8.5L14 3.5ZM14 3.5v5h5")
    val Lock by icon("Lock", roundedRect(5f, 11f, 14f, 10f, 2f) + "M8 11V7a4 4 0 0 1 8 0v4")
    val Info by icon("Info", circle(12f, 12f, 9f) + "M12 11v5", fill = circle(12f, 8f, 0.8f))
    val Warning by icon("Warning", "M12 3.5 22 20H2L12 3.5ZM12 9v4", fill = circle(12f, 16f, 0.8f))
    val Disabled by icon("Disabled", circle(12f, 12f, 9f) + "M5.6 5.6l12.8 12.8")

    private fun icon(
        name: String,
        outline: String,
        fill: String? = null,
    ) = lazy {
        val ink = SolidColor(Color.Black)
        ImageVector
            .Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(
                addPathNodes(outline),
                stroke = ink,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ).apply { if (fill != null) addPath(addPathNodes(fill), fill = ink) }
            .build()
    }

    private fun circle(
        x: Float,
        y: Float,
        radius: Float,
    ) = "M${x - radius} $y a$radius $radius 0 1 0 ${2 * radius} 0 a$radius $radius 0 1 0 ${-2 * radius} 0Z"

    private fun roundedRect(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        radius: Float,
    ): String {
        val horizontal = width - 2 * radius
        val vertical = height - 2 * radius
        val arc = "a$radius $radius 0 0 1"
        return "M${x + radius} $y h$horizontal $arc $radius $radius v$vertical $arc ${-radius} $radius" +
            " h${-horizontal} $arc ${-radius} ${-radius} v${-vertical} $arc $radius ${-radius}Z"
    }
}

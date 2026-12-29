package app.mokumoku.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Pen-drawn icons, 24dp grid, 1.4 stroke. */
object MokuIcons {
    private fun icon(name: String, stroke: String = "", fill: String = ""): ImageVector =
        ImageVector.Builder("Moku.$name", 24.dp, 24.dp, 24f, 24f).apply {
            if (fill.isNotEmpty()) addPath(addPathNodes(fill), fill = SolidColor(Color.Black))
            if (stroke.isNotEmpty()) {
                addPath(
                    pathData = addPathNodes(stroke),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 1.4f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    private const val STAR =
        "M12 3.6l2.5 5.3 5.8.7-4.3 4 1.1 5.7L12 16.5l-5.1 2.8L8 13.6l-4.3-4 5.8-.7z"

    val Home by lazy { icon("Home", "M4 11.2L12 4.5l8 6.7V18a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2z M9.5 20v-5.5h5V20") }
    val Library by lazy {
        icon("Library", "M5 4.5h3.5v15H5z M8.5 4.5H12v15H8.5z M13.4 5.6l3.3-.9 3.8 14.1-3.3.9z")
    }
    val Diary by lazy {
        icon("Diary", "M7 4h10.5A1.5 1.5 0 0 1 19 5.5v13a1.5 1.5 0 0 1-1.5 1.5H7a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z M9 4v16 M12 8.5h4 M12 12h3")
    }
    val Profile by lazy { icon("Profile", "M12 4.5a3.7 3.7 0 1 0 0 7.4 3.7 3.7 0 0 0 0-7.4z M4.8 20c.6-3.6 3.5-5.4 7.2-5.4s6.600 1.8 7.200 5.4") }
    val Clock by lazy { icon("Clock", "M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16z M12 7.500V12l3 2") }
    val Search by lazy { icon("Search", "M10.800 4.500a6.300 6.300 0 1 0 0 12.600 6.300 6.300 0 0 0 0-12.600z M15.400 15.400L20 20") }
    val Bookmark by lazy { icon("Bookmark", "M7 4.500h10a1 1 0 0 1 1 1V20l-6-4.200L6 20V5.500a1 1 0 0 1 1-1z") }
    val BookmarkFilled by lazy {
        icon(
            "BookmarkFilled",
            "M7 4.500h10a1 1 0 0 1 1 1V20l-6-4.200L6 20V5.500a1 1 0 0 1 1-1z",
            "M7 4.500h10a1 1 0 0 1 1 1V20l-6-4.200L6 20V5.500a1 1 0 0 1 1-1z",
        )
    }
    val Plus by lazy { icon("Plus", "M12 5v14 M5 12h14") }
    val Minus by lazy { icon("Minus", "M5 12h14") }
    val Close by lazy { icon("Close", "M6 6l12 12 M18 6L6 18") }
    val Back by lazy { icon("Back", "M19.500 12h-15 M10.500 5.500L4 12l6.500 6.500") }
    val Chevron by lazy { icon("Chevron", "M9.500 6l6 6-6 6") }
    val ChevronDown by lazy { icon("ChevronDown", "M6 9.500l6 6 6-6") }
    val Up by lazy { icon("Up", "M12 19V5 M6 11l6-6 6 6") }
    val Down by lazy { icon("Down", "M12 5v14 M6 13l6 6 6-6") }
    val Star by lazy { icon("Star", STAR) }
    val StarFilled by lazy { icon("StarFilled", STAR, STAR) }
    val Reread by lazy { icon("Reread", "M5 12a7 7 0 0 1 12.200-4.700L19 9 M19 4.800V9h-4.200 M19 12a7 7 0 0 1-12.200 4.700L5 15 M5 19.200V15h4.200") }
    val Download by lazy { icon("Download", "M12 4.500v10.500 M7.500 10.800L12 15.300l4.500-4.500 M5 19.500h14") }
    /** Kept in the phone: a tick alone reads as "read". */
    val Downloaded by lazy {
        icon(
            "Downloaded",
            "M8.500 3.500h7A1.500 1.500 0 0 1 17 5v14a1.500 1.500 0 0 1-1.500 1.500h-7A1.500 1.500 0 0 1 7 19V5a1.500 1.500 0 0 1 1.500-1.500z " +
                "M9.700 12.200l1.700 1.700 3-3.400",
        )
    }
    val Check by lazy { icon("Check", "M5 12.500l4.700 4.700L19 7.500") }
    val Lock by lazy { icon("Lock", "M7 11h10a1.500 1.500 0 0 1 1.500 1.500v6A1.500 1.500 0 0 1 17 20H7a1.500 1.500 0 0 1-1.500-1.500v-6A1.500 1.500 0 0 1 7 11z M8.500 11V8a3.500 3.500 0 0 1 7 0v3") }
    val Comment by lazy { icon("Comment", "M6 5h12a2 2 0 0 1 2 2v7.500a2 2 0 0 1-2 2h-6L7.500 20v-3.500H6a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z") }
    val Crop by lazy { icon("Crop", "M7.500 3.500v11a2 2 0 0 0 2 2h11 M3.500 7.500h11a2 2 0 0 1 2 2v11") }
    val Pages by lazy { icon("Pages", "M12 6.500v12.500 M12 6.500C10 5 7 4.700 3.500 5v12.500c3.500-.3 6.500 0 8.500 1.500 M12 6.500c2-1.500 5-1.800 8.500-1.500v12.500c-3.500-.3-6.500 0-8.500 1.500") }
    val PagesLeft by lazy { icon("PagesLeft", "M13 4.500h6.500v15H13z M9.500 12h-6 M6.300 9.200L3.500 12l2.800 2.800") }
    val PagesRight by lazy { icon("PagesRight", "M4.500 4.500H11v15H4.500z M14.500 12h6 M17.700 9.200l2.800 2.800-2.800 2.800") }
    val PagesDown by lazy { icon("PagesDown", "M5.500 3.500h13v9h-13z M12 15.500v5 M9.200 17.700L12 20.500l2.800-2.800") }
    val Strip by lazy { icon("Strip", "M5.500 2.500v5.500h13v-5.500 M5.500 21.500v-10h13v10 M9 15.500l3 3 3-3") }
    val Swap by lazy { icon("Swap", "M4.500 8.500h14 M15 5l3.500 3.500L15 12 M19.500 15.500h-14 M9 12l-3.500 3.500L9 19") }
    val Settings by lazy { icon("Settings", "M4 7.500h9 M17 7.500h3 M15 5.500a2 2 0 1 0 0 4 2 2 0 0 0 0-4z M4 16.500h3 M11 16.500h9 M9 14.500a2 2 0 1 0 0 4 2 2 0 0 0 0-4z") }
    val More by lazy { icon("More", fill = "M12 4.900a1.300 1.300 0 0 1 0 2.600a1.300 1.300 0 0 1 0-2.600z M12 10.700a1.300 1.300 0 0 1 0 2.600a1.300 1.300 0 0 1 0-2.600z M12 16.500a1.300 1.300 0 0 1 0 2.600a1.300 1.300 0 0 1 0-2.600z") }
    val Share by lazy { icon("Share", "M12 14.500V4 M8 7.500L12 3.800l4 3.700 M6 11H5.500V20h13v-9H18") }
    val Trash by lazy { icon("Trash", "M5 7h14 M9.500 7V4.500h5V7 M6.800 7l.8 13h8.800l.8-13") }
    val Edit by lazy { icon("Edit", "M4.500 19.500l1-4L16 5l3 3L8.500 18.500z M13.800 7.200l3 3") }
    val ListIcon by lazy { icon("List", "M9 6.500h11 M9 12h11 M9 17.500h11 M4.500 6.500h.1 M4.500 12h.1 M4.500 17.500h.1") }
    val People by lazy { icon("People", "M9 5.500a3 3 0 1 0 0 6 3 3 0 0 0 0-6z M3.500 19c.4-3 2.600-4.500 5.500-4.500s5.100 1.500 5.500 4.500 M15.500 5.800a3 3 0 0 1 0 5.400 M17 14.900c2 .6 3.200 2 3.500 4.100") }
    val Heart by lazy { icon("Heart", "M12 19.200C7 15.800 4 12.900 4 9.400A4.300 4.300 0 0 1 12 7a4.300 4.300 0 0 1 8 2.400c0 3.500-3 6.400-8 9.800z") }
    val HeartFilled by lazy { icon("HeartFilled", "M12 19.200C7 15.800 4 12.900 4 9.400A4.300 4.300 0 0 1 12 7a4.300 4.300 0 0 1 8 2.400c0 3.500-3 6.400-8 9.800z", "M12 19.200C7 15.800 4 12.900 4 9.400A4.300 4.300 0 0 1 12 7a4.300 4.300 0 0 1 8 2.400c0 3.500-3 6.400-8 9.800z") }
    val Bell by lazy { icon("Bell", "M6.500 16V10.500a5.500 5.500 0 0 1 11 0V16l1.500 1.500H5z M10 20h4") }
    val Flag by lazy { icon("Flag", "M6 20.500V4.500h11.500l-2.500 4 2.500 4H6") }
    val Globe by lazy { icon("Globe", "M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16z M4 12h16 M12 4c2.500 2.300 3.500 5 3.500 8s-1 5.700-3.500 8c-2.500-2.300-3.500-5-3.500-8s1-5.700 3.500-8z") }
    val Contrast by lazy {
        icon("Contrast", "M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16z", "M12 4a8 8 0 0 1 0 16z")
    }
    val Book by lazy { icon("Book", "M12 7c-2-1.600-4.600-2-8-2v13c3.400 0 6 .4 8 2 2-1.600 4.600-2 8-2V5c-3.400 0-6 .4-8 2z M12 7v13") }
    val Image by lazy { icon("Image", "M6 4.500h12A1.500 1.500 0 0 1 19.500 6v12a1.500 1.500 0 0 1-1.500 1.500H6A1.500 1.500 0 0 1 4.500 18V6A1.500 1.500 0 0 1 6 4.500z M4.500 16l4.500-4.500 4 4 2.500-2.500 4 4 M15 8.500h.1") }
    val Copy by lazy { icon("Copy", "M9.500 8.500h8A1.500 1.500 0 0 1 19 10v8.500a1.500 1.500 0 0 1-1.500 1.500h-8A1.500 1.500 0 0 1 8 18.500V10a1.500 1.500 0 0 1 1.500-1.500z M5 15.500V5.500A1.500 1.500 0 0 1 6.500 4H15") }
    val Flame by lazy { icon("Flame", "M12 3.500c.5 3.500 5.500 5.500 5.500 10.500a5.500 5.500 0 0 1-11 0c0-2 1-3.500 2.200-4.500.3 1.500 1 2.200 1.800 2.500-.3-3.500.3-6.500 1.500-8.500z") }
    val Reader by lazy { icon("Reader", "M6.500 4h11A1.500 1.500 0 0 1 19 5.500v13a1.500 1.500 0 0 1-1.500 1.500h-11A1.500 1.500 0 0 1 5 18.500v-13A1.500 1.500 0 0 1 6.500 4z M5 10h14 M11 10v10") }
}

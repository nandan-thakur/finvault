package app.finman.ui.fresh

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.finman.util.CardNetwork

/** Maps a stored or detected network label ("Visa", "Mastercard", ...) to a known network. */
fun networkFromLabel(label: String): CardNetwork {
    val l = label.trim().lowercase()
    return CardNetwork.values().firstOrNull { it != CardNetwork.UNKNOWN && it.displayName.lowercase() == l }
        ?: when {
            l.startsWith("master") -> CardNetwork.MASTERCARD
            l.startsWith("american") -> CardNetwork.AMEX
            l.startsWith("diners") -> CardNetwork.DINERS
            else -> CardNetwork.UNKNOWN
        }
}

private val VisaBlue = Color(0xFF1A1F71)
private val AmexBlue = Color(0xFF2E77BC)
private val RuPayBlue = Color(0xFF1B4F9C)
private val RuPayOrange = Color(0xFFF58220)
private val RuPayGreen = Color(0xFF138808)
private val McRed = Color(0xFFEB001B)
private val McOrange = Color(0xFFF79E1B)
private val DiscoverOrange = Color(0xFFF76F20)
private val DinersBlue = Color(0xFF0079BE)

/**
 * Brand mark for a card network, drawn in code (no image assets, no network).
 * Shown on a white pill so it reads on any card colour. Unknown networks fall
 * back to the plain text label. [height] is the pill height.
 */
@Composable
fun NetworkLogo(label: String, modifier: Modifier = Modifier, height: Dp = 24.dp) {
    val network = networkFromLabel(label)
    if (network == CardNetwork.UNKNOWN) {
        Text(
            label.uppercase(),
            modifier = modifier,
            style = TextStyle(fontWeight = FontWeight.Medium, fontSize = (height.value * 0.55f).sp, letterSpacing = 1.sp),
            color = Color.White,
        )
        return
    }
    val textSize = (height.value * 0.52f).sp
    val pillWidth = when (network) {
        CardNetwork.MASTERCARD -> height * 1.5f
        CardNetwork.DISCOVER -> height * 3.0f
        else -> height * 2.1f
    }
    Box(
        modifier = modifier
            .semantics { contentDescription = "${network.displayName} logo" }
            .height(height)
            .width(pillWidth)
            .clip(RoundedCornerShape(height * 0.22f))
            .background(Color.White),
        contentAlignment = Alignment.Center,
    ) {
        when (network) {
            CardNetwork.MASTERCARD -> {
                val d = height * 0.62f
                Canvas(Modifier.size(width = d * 1.6f, height = d)) {
                    val r = size.height / 2f
                    drawCircle(McRed, radius = r, center = Offset(r, r))
                    drawCircle(McOrange, radius = r, center = Offset(size.width - r, r))
                    drawCircle(Color(0xFFFF5F00), radius = r * 0.55f, center = Offset(size.width / 2f, r), alpha = 0.9f)
                }
            }
            CardNetwork.VISA -> Text(
                "VISA",
                style = TextStyle(fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic, fontSize = textSize * 1.15f),
                color = VisaBlue,
            )
            CardNetwork.AMEX -> Box(
                Modifier.padding(horizontal = height * 0.1f).clip(RoundedCornerShape(height * 0.12f)).background(AmexBlue)
                    .padding(horizontal = height * 0.14f),
                contentAlignment = Alignment.Center,
            ) {
                Text("AMEX", style = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = textSize), color = Color.White)
            }
            CardNetwork.RUPAY -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ru", style = TextStyle(fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic, fontSize = textSize * 1.1f), color = RuPayBlue)
                Text("Pay", style = TextStyle(fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic, fontSize = textSize * 1.1f), color = RuPayOrange)
                Box(Modifier.padding(start = 2.dp).size(height * 0.14f).background(RuPayGreen, CircleShape))
            }
            CardNetwork.DISCOVER -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("DISC", maxLines = 1, softWrap = false, style = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = textSize * 0.8f), color = Color(0xFF231F20))
                Box(Modifier.size(height * 0.3f).background(DiscoverOrange, CircleShape))
                Text("VER", maxLines = 1, softWrap = false, style = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = textSize * 0.8f), color = Color(0xFF231F20))
            }
            CardNetwork.DINERS -> Text(
                "Diners",
                style = TextStyle(fontWeight = FontWeight.Bold, fontSize = textSize),
                color = DinersBlue,
            )
            CardNetwork.UNKNOWN -> Unit
        }
    }
}

package app.finman.ui.fresh

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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

private fun logoRes(n: CardNetwork): Int? = when (n) {
    CardNetwork.VISA -> app.finman.R.drawable.logo_visa
    CardNetwork.MASTERCARD -> app.finman.R.drawable.logo_mastercard
    CardNetwork.AMEX -> app.finman.R.drawable.logo_amex
    CardNetwork.RUPAY -> app.finman.R.drawable.logo_rupay
    CardNetwork.DISCOVER -> app.finman.R.drawable.logo_discover
    CardNetwork.DINERS -> app.finman.R.drawable.logo_diners
    CardNetwork.UNKNOWN -> null
}

/** Width / height of each bundled logo image. */
private fun logoAspect(n: CardNetwork): Float = when (n) {
    CardNetwork.VISA -> 3.05f
    CardNetwork.MASTERCARD -> 1.62f
    CardNetwork.AMEX -> 1.0f
    CardNetwork.RUPAY -> 3.8f
    CardNetwork.DISCOVER -> 5.9f
    CardNetwork.DINERS -> 3.8f
    CardNetwork.UNKNOWN -> 1f
}

/**
 * The network's logo image (bundled files, see docs/NETWORK-LOGOS.md) on a white
 * pill so it reads on any card colour. Unknown networks fall back to the text
 * label. [height] is the pill height; [maxWidth] caps wide logos in small spots.
 */
@Composable
fun NetworkLogo(label: String, modifier: Modifier = Modifier, height: Dp = 24.dp, maxWidth: Dp = height * 3.2f) {
    val network = networkFromLabel(label)
    val res = logoRes(network)
    if (res == null) {
        Text(
            label.uppercase(),
            modifier = modifier,
            style = TextStyle(fontWeight = FontWeight.Medium, fontSize = (height.value * 0.55f).sp, letterSpacing = 1.sp),
            color = Color.White,
        )
        return
    }
    val pad = height * 0.14f
    val natural = (height - pad * 2) * logoAspect(network) + pad * 2
    Box(
        modifier = modifier
            .height(height)
            .width(if (natural < maxWidth) natural else maxWidth)
            .clip(RoundedCornerShape(height * 0.2f))
            .background(Color.White)
            .padding(pad),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(res),
            contentDescription = "${network.displayName} logo",
            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

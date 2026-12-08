package com.tivimax.player.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.tivimax.player.data.profile.Profile
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.ProfileColors
import java.util.Locale

/** G-076: Profil rozeti. Adın ilk harfi, profil renginde dolgulu daire içinde; harf koyu (OnAccent). */
@Composable
fun ProfileBadge(profile: Profile, size: Dp, modifier: Modifier = Modifier) {
    val trLocale = remember { Locale.forLanguageTag("tr-TR") }
    val color = ProfileColors[profile.colorIndex.coerceIn(0, ProfileColors.lastIndex)]
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = profile.name.trim().take(1).uppercase(trLocale),
            color = JawColors.OnAccent,
            fontSize = (size.value * 0.45f).sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

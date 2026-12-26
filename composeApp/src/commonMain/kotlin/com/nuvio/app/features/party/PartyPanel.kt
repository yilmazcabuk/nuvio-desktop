package com.nuvio.app.features.party

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nuvio.app.core.ui.nuvio
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.party_experimental
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SeatsHero(
    size: Dp,
    ringColor: Color,
    modifier: Modifier = Modifier,
) {
    val profile = rememberProfileAvatar()
    val step = size * 0.72f
    Box(modifier = modifier.width(size + step * 2)) {
        OpenSeat(size = size, modifier = Modifier.offset(x = step * 2))
        OpenSeat(size = size, modifier = Modifier.offset(x = step))
        PartyAvatar(
            name = profile.name,
            imageUrl = profile.imageUrl,
            color = profile.color,
            size = size,
            modifier = Modifier
                .zIndex(1f)
                .border(3.dp, ringColor, CircleShape),
        )
    }
}

@Composable
internal fun PartyNote(text: String) {
    val tokens = MaterialTheme.nuvio
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = tokens.colors.textMuted,
    )
}

@Composable
internal fun ExperimentalNote(textAlign: TextAlign = TextAlign.Start) {
    val tokens = MaterialTheme.nuvio
    Text(
        text = stringResource(Res.string.party_experimental),
        style = MaterialTheme.typography.bodySmall,
        color = tokens.colors.textMuted,
        textAlign = textAlign,
    )
}

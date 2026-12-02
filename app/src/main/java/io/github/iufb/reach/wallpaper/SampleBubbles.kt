package io.github.iufb.reach.wallpaper

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.iufb.reach.R
import io.github.iufb.reach.ui.components.MessageBubble
import io.github.iufb.reach.ui.theme.ReachTheme

/**
 * Примеры пузырей поверх обоев — входящий и исходящий, как в просмотре обоев Telegram iOS (#543):
 * видно, как обои смотрятся под настоящими сообщениями.
 */
@Composable
fun SampleBubbles(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SampleBubble(stringResource(R.string.wallpaper_sample_incoming), outgoing = false, Modifier.align(Alignment.Start))
        SampleBubble(stringResource(R.string.wallpaper_sample_outgoing), outgoing = true, Modifier.align(Alignment.End))
    }
}

@Composable
private fun SampleBubble(text: String, outgoing: Boolean, modifier: Modifier) {
    val colors = ReachTheme.colors
    MessageBubble(outgoing = outgoing, tail = true, modifier = modifier.widthIn(max = 280.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = colors.label, modifier = Modifier.weight(1f, fill = false))
            Text(
                SAMPLE_TIME,
                modifier = Modifier.padding(start = 8.dp),
                style = MaterialTheme.typography.labelSmall,
                color = if (outgoing) colors.bubbleOutgoingMeta else colors.bubbleIncomingMeta,
            )
        }
    }
}

private const val SAMPLE_TIME = "12:54"

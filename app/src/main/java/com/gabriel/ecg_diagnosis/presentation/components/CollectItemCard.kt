package com.gabriel.ecg_diagnosis.presentation.components

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.gabriel.ecg_diagnosis.presentation.theme.Green60
import com.gabriel.ecg_diagnosis.presentation.theme.OnPrimary
import com.gabriel.ecg_diagnosis.presentation.viewmodels.CollectItem
import java.util.Date

@Composable
fun CollectItemCard(
    item: CollectItem,
    onClick: () -> Unit,
    onProcessFileClick: (String) -> Unit // agora recebe filepath
) {
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left column: icon / hr
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.width(84.dp)
            ) {
                // Small badge with HR
                Text(
                    text = "${item.heartRate} bpm",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Green60
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Status chip
                AssistChip(
                    onClick = { /* não faz nada por enquanto */ },
                    label = { Text(item.classification) },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = androidx.compose.ui.graphics.Color(0xFFF0F8F4),
                        labelColor = MaterialTheme.colorScheme.onSurface
                    )
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Main info
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.sourceFilename,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = formatDate(item.dateMillis),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Extra row with actions
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Process button small
                    AssistChip(
                        onClick = { onProcessFileClick(item.absolutePath) }, // envia path
                        label = { Text("Processar") },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = Green60,
                            labelColor = OnPrimary
                        )
                    )

                    Text(
                        text = "Fonte: Samsung Health",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }
}

@Composable
private fun formatDate(millis: Long): String {
    val dt = Date(millis)
    val datePart = DateFormat.getMediumDateFormat(LocalContext.current).format(dt)
    val timePart = DateFormat.getTimeFormat(LocalContext.current).format(dt)
    return "$datePart • $timePart"
}

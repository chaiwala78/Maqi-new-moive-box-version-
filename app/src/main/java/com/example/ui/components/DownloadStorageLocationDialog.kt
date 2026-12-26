package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.downloader.DownloadStorage
import com.example.data.downloader.DownloadStorageOption
import com.example.ui.theme.LightGreyText
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MaQiDesign
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.PureWhite

@Composable
fun DownloadStorageLocationDialog(
    selectedKey: String,
    onSelect: (DownloadStorageOption) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val themeColor = LocalThemeColor.current
    val options = remember(context, selectedKey) {
        DownloadStorage.getAvailableLocations(context)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaQiDesign.Surface,
        title = {
            Text(
                text = "Download location",
                color = PureWhite,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = MazzardFontFamily
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "New downloads will be saved to the selected folder. Existing downloads stay untouched and playable.",
                    color = LightGreyText.copy(alpha = 0.8f),
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    fontFamily = MazzardFontFamily
                )
                Spacer(modifier = Modifier.height(4.dp))
                options.forEach { option ->
                    val isSelected = option.key == selectedKey
                    val icon = when {
                        option.isRemovable -> Icons.Default.Dns
                        option.key == DownloadStorage.KEY_INTERNAL -> Icons.Default.Download
                        else -> Icons.Default.FileDownload
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isSelected) themeColor.copy(alpha = 0.14f)
                                else Color.White.copy(alpha = 0.04f)
                            )
                            .testTag("download_location_option_${option.key}")
                            .clickable { onSelect(option) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (isSelected) themeColor else LightGreyText,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = option.label,
                                color = if (isSelected) PureWhite else PureWhite.copy(alpha = 0.9f),
                                fontSize = 14.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                fontFamily = MazzardFontFamily
                            )
                            Text(
                                text = DownloadStorage.formatFreeGb(option.availableBytes),
                                color = if (isSelected) themeColor else LightGreyText.copy(alpha = 0.78f),
                                fontSize = 12.sp,
                                fontFamily = MazzardFontFamily
                            )
                            Text(
                                text = option.subtitle,
                                color = LightGreyText.copy(alpha = 0.55f),
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontFamily = MazzardFontFamily
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Selected",
                                tint = themeColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "Done",
                    color = themeColor,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = MazzardFontFamily
                )
            }
        }
    )
}

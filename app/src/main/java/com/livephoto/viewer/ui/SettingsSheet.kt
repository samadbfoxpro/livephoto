package com.livephoto.viewer.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.livephoto.viewer.model.AlertSoundType
import com.livephoto.viewer.model.NewPhotoBehavior
import com.livephoto.viewer.model.PhotoScaleMode
import com.livephoto.viewer.model.UserSettings
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsBottomSheet(
    settings: UserSettings,
    onUpdateSettings: ((UserSettings) -> UserSettings) -> Unit,
    onPreviewSound: (AlertSoundType) -> Unit,
    onPreviewVibration: () -> Unit,
    onRescan: () -> Unit,
    onOpenManualIp: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF16181D),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = "تنظیمات نمایش زنده",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(16.dp))

            // Section 1: New Photo Behavior
            SectionTitle("رفتار هنگام رسیدن عکس جدید (روی عکس‌های قبلی)")
            Spacer(modifier = Modifier.height(8.dp))

            RadioOptionRow(
                title = "نمایش اعلان تایید / رد",
                subtitle = "اعلان بالای صفحه ظاهر شود تا خودتان تایید یا رد کنید",
                selected = settings.newPhotoBehavior == NewPhotoBehavior.NOTIFY_BANNER,
                onClick = {
                    onUpdateSettings { it.copy(newPhotoBehavior = NewPhotoBehavior.NOTIFY_BANNER) }
                }
            )
            RadioOptionRow(
                title = "انتقال خودکار به عکس جدید",
                subtitle = "بدون اعلان، بلافاصله به عکس جدید برود",
                selected = settings.newPhotoBehavior == NewPhotoBehavior.AUTO_SWITCH,
                onClick = {
                    onUpdateSettings { it.copy(newPhotoBehavior = NewPhotoBehavior.AUTO_SWITCH) }
                }
            )

            SectionDivider()

            // Section 2: Sound & Vibration
            SectionTitle("صدا و ویبره عکس جدید")
            Spacer(modifier = Modifier.height(8.dp))

            SwitchSettingRow(
                icon = Icons.Default.VolumeUp,
                title = "پخش صدا",
                subtitle = "پخش صدای اعلان هنگام اضافه شدن عکس جدید",
                checked = settings.soundEnabled,
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(soundEnabled = enabled) }
                }
            )

            AnimatedVisibility(visible = settings.soundEnabled) {
                Column(modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "میزان صدا",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                        Text(
                            text = "${(settings.soundVolume * 100).roundToInt()}%",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF90CAF9),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Slider(
                        value = settings.soundVolume,
                        onValueChange = { vol ->
                            onUpdateSettings { it.copy(soundVolume = vol) }
                        },
                        onValueChangeFinished = {
                            onPreviewSound(settings.soundType)
                        },
                        valueRange = 0f..1f
                    )

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "انتخاب صدای اعلان (برای تست ضربه بزنید):",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.7f)
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AlertSoundType.entries.forEach { sound ->
                            val isSelected = settings.soundType == sound
                            Surface(
                                onClick = {
                                    onUpdateSettings { it.copy(soundType = sound) }
                                    onPreviewSound(sound)
                                },
                                color = if (isSelected) Color(0xFF1E88E5).copy(alpha = 0.28f) else Color.White.copy(alpha = 0.07f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MusicNote,
                                        contentDescription = null,
                                        tint = if (isSelected) Color(0xFF90CAF9) else Color.White.copy(alpha = 0.65f)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = sound.displayName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isSelected) Color(0xFF90CAF9) else Color.White.copy(alpha = 0.9f),
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                }
                            }
                        }
                    }
                }
            }

            SwitchSettingRow(
                icon = Icons.Default.Vibration,
                title = "لرزش (ویبره)",
                subtitle = "ویبره هنگام دریافت عکس جدید",
                checked = settings.vibrationEnabled,
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(vibrationEnabled = enabled) }
                }
            )

            AnimatedVisibility(visible = settings.vibrationEnabled) {
                Column(modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "شدت ویبره",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                        Text(
                            text = "${(settings.vibrationIntensity * 100).roundToInt()}%",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF90CAF9),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Slider(
                        value = settings.vibrationIntensity,
                        onValueChange = { intensity ->
                            onUpdateSettings { it.copy(vibrationIntensity = intensity) }
                        },
                        onValueChangeFinished = {
                            onPreviewVibration()
                        },
                        valueRange = 0.1f..1f
                    )
                }
            }

            SectionDivider()

            // Section 3: Display
            SectionTitle("نمایشگر و صفحه")
            Spacer(modifier = Modifier.height(8.dp))

            SwitchSettingRow(
                icon = Icons.Default.BrightnessHigh,
                title = "روشن ماندن صفحه",
                subtitle = "جلوگیری از خاموش شدن خودکار صفحه نمایش",
                checked = settings.keepScreenOn,
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(keepScreenOn = enabled) }
                }
            )
            SwitchSettingRow(
                icon = Icons.Default.Info,
                title = "نمایش نوار اطلاعات پایین",
                subtitle = "نمایش نام فایل، شماره عکس و زمان",
                checked = settings.showInfoBar,
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(showInfoBar = enabled) }
                }
            )

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ScaleModeChip(
                    icon = Icons.Default.FitScreen,
                    label = "نمایش کامل (Fit)",
                    selected = settings.scaleMode == PhotoScaleMode.FIT,
                    onClick = { onUpdateSettings { it.copy(scaleMode = PhotoScaleMode.FIT) } },
                    modifier = Modifier.weight(1f)
                )
                ScaleModeChip(
                    icon = Icons.Default.Crop,
                    label = "پر کردن صفحه (Crop)",
                    selected = settings.scaleMode == PhotoScaleMode.CROP,
                    onClick = { onUpdateSettings { it.copy(scaleMode = PhotoScaleMode.CROP) } },
                    modifier = Modifier.weight(1f)
                )
            }

            SectionDivider()

            // Section 4: Connection
            SectionTitle("اتصال به سرور")
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onRescan()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("جست‌وجوی مجدد")
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenManualIp()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("ورود دستی IP")
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = Color(0xFF90CAF9),
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 14.dp),
        color = Color.White.copy(alpha = 0.12f)
    )
}

@Composable
private fun RadioOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.65f)
            )
        }
    }
}

@Composable
private fun SwitchSettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.8f)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.65f)
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ScaleModeChip(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = if (selected) Color(0xFF1E88E5).copy(alpha = 0.25f) else Color.White.copy(alpha = 0.06f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Color(0xFF90CAF9) else Color.White.copy(alpha = 0.7f)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) Color(0xFF90CAF9) else Color.White.copy(alpha = 0.85f),
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            )
        }
    }
}

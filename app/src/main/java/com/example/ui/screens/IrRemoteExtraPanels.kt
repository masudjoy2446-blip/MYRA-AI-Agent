package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.service.SavedCustomIrButton
import com.example.ui.components.GlassCard
import com.example.ui.theme.EmeraldReady
import com.example.ui.theme.NeonCyanAccent
import com.example.ui.theme.VibrantViolet

@Composable
internal fun FanRemotePanel(onCommand: (String) -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text("IR Fan Controls", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { onCommand("power") },
                colors = ButtonDefaults.buttonColors(containerColor = VibrantViolet),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("ir_fan_power_btn")
            ) {
                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = "Fan Power", tint = Color.White)
                Spacer(Modifier.width(6.dp))
                Text("Power", color = Color.White)
            }
            OutlinedButton(
                onClick = { onCommand("oscillate") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("ir_fan_oscillate_btn")
            ) {
                Text("Swing")
            }
            OutlinedButton(
                onClick = { onCommand("light") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("ir_fan_light_btn")
            ) {
                Icon(Icons.Rounded.Lightbulb, contentDescription = "Fan Light", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Light")
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = { onCommand("speed_down") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("ir_fan_speed_down_btn")
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = "Speed Down")
                Spacer(Modifier.width(6.dp))
                Text("Speed -")
            }
            FilledTonalButton(
                onClick = { onCommand("speed_up") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("ir_fan_speed_up_btn")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Speed Up")
                Spacer(Modifier.width(6.dp))
                Text("Speed +")
            }
        }

        Spacer(Modifier.height(10.dp))
        Text("Direct Fan Speeds", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (1..5).forEach { lvl ->
                FilledTonalButton(
                    onClick = { onCommand("speed_$lvl") },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("ir_fan_speed_${lvl}_btn")
                ) {
                    Text("$lvl", fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Text("Modes & Timers", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "natural" to "Breeze / Sleep",
                "reverse" to "Reverse",
                "timer_1h" to "Timer 1h",
                "timer_2h" to "Timer 2h",
                "timer_4h" to "Timer 4h",
                "timer_off" to "Timer Off"
            ).forEach { (action, label) ->
                OutlinedButton(
                    onClick = { onCommand(action) },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("ir_fan_${action}_btn")
                ) {
                    Text(label)
                }
            }
        }
    }
}

@Composable
internal fun StbAudioRemotePanel(onCommand: (String) -> Unit) {
    var showDigits by remember { mutableStateOf(false) }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text("Set-Top Box / Home Theater / Audio", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { onCommand("power") },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD9383A)),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("ir_stb_power_btn")
            ) {
                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = "Power", tint = Color.White)
                Spacer(Modifier.width(4.dp))
                Text("Power", color = Color.White)
            }
            FilledTonalButton(
                onClick = { onCommand("source") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("ir_stb_source_btn")
            ) {
                Text("Input")
            }
            OutlinedButton(
                onClick = { onCommand("mute") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("ir_stb_mute_btn")
            ) {
                Icon(Icons.AutoMirrored.Rounded.VolumeOff, contentDescription = "Mute", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Mute")
            }
        }

        Spacer(Modifier.height(10.dp))
        // Direct Input Shortcuts
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "input_hdmi" to "HDMI",
                "input_bt" to "Bluetooth",
                "input_aux" to "AUX",
                "input_usb" to "USB",
                "guide" to "Guide",
                "info" to "Info"
            ).forEach { (act, lbl) ->
                OutlinedButton(
                    onClick = { onCommand(act) },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("ir_stb_${act}_btn")
                ) {
                    Text(lbl)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        // D-Pad
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IrRoundIconButton(Icons.Rounded.KeyboardArrowUp, "Up", "ir_stb_up_btn") { onCommand("up") }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                IrRoundIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Left", "ir_stb_left_btn") { onCommand("left") }
                Button(
                    onClick = { onCommand("ok") },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = VibrantViolet),
                    modifier = Modifier
                        .size(62.dp)
                        .testTag("ir_stb_ok_btn")
                ) {
                    Text("OK", fontWeight = FontWeight.Bold, color = Color.White)
                }
                IrRoundIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Right", "ir_stb_right_btn") { onCommand("right") }
            }
            IrRoundIconButton(Icons.Rounded.KeyboardArrowDown, "Down", "ir_stb_down_btn") { onCommand("down") }
        }

        Spacer(Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = { onCommand("vol_down") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) { Text("Vol -") }
            FilledTonalButton(
                onClick = { onCommand("vol_up") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) { Text("Vol +") }
            FilledTonalButton(
                onClick = { onCommand("ch_down") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) { Text("Ch -") }
            FilledTonalButton(
                onClick = { onCommand("ch_up") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) { Text("Ch +") }
        }

        Spacer(Modifier.height(8.dp))
        // Media + Sound Controls
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { onCommand("prev_track") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous")
            }
            FilledTonalButton(
                onClick = { onCommand("play_pause") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Play/Pause")
            }
            OutlinedButton(
                onClick = { onCommand("stop") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Icon(Icons.Rounded.Stop, contentDescription = "Stop")
            }
            OutlinedButton(
                onClick = { onCommand("next_track") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Next")
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { onCommand("menu") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) { Text("Menu") }
            OutlinedButton(
                onClick = { onCommand("back") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) { Text("Back") }
            OutlinedButton(
                onClick = { onCommand("eq") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) { Text("EQ") }
            OutlinedButton(
                onClick = { onCommand("bass_up") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) { Text("Bass +") }
        }

        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { showDigits = !showDigits },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("ir_stb_toggle_digits_btn")
        ) {
            Text(if (showDigits) "Hide Number Pad (0–9)" else "Show Number Pad (0–9)")
        }

        if (showDigits) {
            Spacer(Modifier.height(10.dp))
            IrNumberPadGrid(prefixTag = "ir_stb", onDigit = onCommand)
        }
    }
}

@Composable
internal fun RgbLightRemotePanel(onCommand: (String) -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text("RGB LED Bulb / Strip Remote", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { onCommand("on") },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldReady),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("ir_rgb_on_btn")
            ) {
                Text("ON", fontWeight = FontWeight.Bold, color = Color.White)
            }
            Button(
                onClick = { onCommand("off") },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD9383A)),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("ir_rgb_off_btn")
            ) {
                Text("OFF", fontWeight = FontWeight.Bold, color = Color.White)
            }
            FilledTonalButton(
                onClick = { onCommand("bright_down") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Text("Dim -")
            }
            FilledTonalButton(
                onClick = { onCommand("bright_up") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Text("Bright +")
            }
        }

        Spacer(Modifier.height(12.dp))
        Text("Colors & White Presets", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))

        val colorRows = listOf(
            listOf("red" to Color(0xFFE53935), "green" to Color(0xFF43A047), "blue" to Color(0xFF1E88E5)),
            listOf("orange" to Color(0xFFFB8C00), "cyan" to Color(0xFF00ACC1), "purple" to Color(0xFF8E24AA)),
            listOf("yellow" to Color(0xFFFDD835), "pink" to Color(0xFFEC407A), "warm" to Color(0xFFFFD180)),
            listOf("white" to Color(0xFFF5F5F5))
        )
        colorRows.forEach { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { (action, swatchColor) ->
                    val darkText = action in setOf("yellow", "warm", "white", "cyan")
                    Button(
                        onClick = { onCommand(action) },
                        colors = ButtonDefaults.buttonColors(containerColor = swatchColor),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("ir_rgb_${action}_btn")
                    ) {
                        Text(
                            text = action.replaceFirstChar { it.uppercase() },
                            color = if (darkText) Color.Black else Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        Text("Lighting Effects", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("flash" to "Flash", "strobe" to "Strobe", "fade" to "Fade", "smooth" to "Smooth").forEach { (act, lbl) ->
                OutlinedButton(
                    onClick = { onCommand(act) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("ir_rgb_${act}_btn")
                ) {
                    Text(lbl)
                }
            }
        }
    }
}

@Composable
internal fun ProjectorRemotePanel(onCommand: (String) -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text("Projector Remote Controls", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { onCommand("power") },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD9383A)),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("ir_proj_power_btn")
            ) {
                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = "Projector Power", tint = Color.White)
                Spacer(Modifier.width(4.dp))
                Text("Power", color = Color.White)
            }
            FilledTonalButton(
                onClick = { onCommand("source") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) { Text("HDMI / Source") }
            OutlinedButton(
                onClick = { onCommand("blank") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) { Text("Blank") }
        }

        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IrRoundIconButton(Icons.Rounded.KeyboardArrowUp, "Up", "ir_proj_up_btn") { onCommand("up") }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                IrRoundIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Left", "ir_proj_left_btn") { onCommand("left") }
                Button(
                    onClick = { onCommand("ok") },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = VibrantViolet),
                    modifier = Modifier
                        .size(62.dp)
                        .testTag("ir_proj_ok_btn")
                ) { Text("OK", color = Color.White, fontWeight = FontWeight.Bold) }
                IrRoundIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Right", "ir_proj_right_btn") { onCommand("right") }
            }
            IrRoundIconButton(Icons.Rounded.KeyboardArrowDown, "Down", "ir_proj_down_btn") { onCommand("down") }
        }

        Spacer(Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onCommand("keystone_up") }, modifier = Modifier.weight(1f).height(48.dp)) { Text("Keystone +") }
            OutlinedButton(onClick = { onCommand("keystone_down") }, modifier = Modifier.weight(1f).height(48.dp)) { Text("Keystone -") }
            OutlinedButton(onClick = { onCommand("freeze") }, modifier = Modifier.weight(1f).height(48.dp)) { Text("Freeze") }
        }
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onCommand("menu") }, modifier = Modifier.weight(1f).height(48.dp)) {
                Icon(Icons.Rounded.Menu, contentDescription = "Menu", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Menu")
            }
            OutlinedButton(onClick = { onCommand("back") }, modifier = Modifier.weight(1f).height(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Back")
            }
            FilledTonalButton(onClick = { onCommand("vol_down") }, modifier = Modifier.weight(1f).height(48.dp)) { Text("Vol -") }
            FilledTonalButton(onClick = { onCommand("vol_up") }, modifier = Modifier.weight(1f).height(48.dp)) { Text("Vol +") }
        }
    }
}

@Composable
internal fun CameraRemotePanel(brandId: String, onCommand: (String) -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        val specNote = when (brandId) {
            "canon_cam" -> "Canon RC-1/RC-6 IR protocol (32.7 kHz). Enable Self-Timer/Remote mode on your Canon camera."
            "nikon_cam" -> "Nikon ML-L3 IR protocol (38 kHz). Enable Remote release mode on your Nikon DSLR."
            "sony_cam" -> "Sony RMT-DSLR1/2 SIRC 20-bit protocol (40 kHz). Enable IR Remote Ctrl in camera Setup."
            else -> "Pentax IR remote shutter protocol (38 kHz)."
        }
        Text("DSLR / Mirrorless Camera Trigger", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(specNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))

        Button(
            onClick = { onCommand("shutter") },
            colors = ButtonDefaults.buttonColors(containerColor = VibrantViolet),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("ir_cam_shutter_btn")
        ) {
            Icon(Icons.Rounded.CameraAlt, contentDescription = "Take Photo", tint = Color.White)
            Spacer(Modifier.width(8.dp))
            Text("Shutter / Take Photo Now", color = Color.White, fontWeight = FontWeight.Bold)
        }

        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = { onCommand("shutter_2s") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("ir_cam_2s_btn")
            ) {
                Icon(Icons.Rounded.Timer, contentDescription = "2s Delay", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("2s Timer")
            }
            if (brandId == "sony_cam") {
                OutlinedButton(
                    onClick = { onCommand("record") },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("ir_cam_rec_btn")
                ) {
                    Icon(Icons.Rounded.Videocam, contentDescription = "Record Video", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Record")
                }
            }
        }
    }
}

@Composable
internal fun CustomIrRemotePanel(
    savedButtons: List<SavedCustomIrButton>,
    onSendCustomPattern: (mode: String, addr: String, cmd: String, rawPayload: String, freq: Int) -> Unit,
    onSaveCustomButton: (name: String, addr: String, cmd: String, freq: Int, mode: String, rawPayload: String) -> Unit,
    onDeleteCustomButton: (String) -> Unit
) {
    var inputMode by remember { mutableStateOf("NEC") }
    var buttonName by remember { mutableStateOf("") }
    var customAddressHex by remember { mutableStateOf("00FF") }
    var customCommandHex by remember { mutableStateOf("12ED") }
    var rawPayload by remember { mutableStateOf("") }
    var selectedFreq by remember { mutableIntStateOf(38000) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Custom IR Builder (NEC / Pronto Hex / Raw)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Test NEC hex codes, Pronto Hex strings (0000 ...), or raw microsecond pulse timings and save them for 1-tap use.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "NEC" to "NEC Hex",
                    "PRONTO" to "Pronto Hex",
                    "RAW" to "Raw Timings"
                ).forEach { (modeKey, modeLabel) ->
                    FilterChip(
                        selected = inputMode == modeKey,
                        onClick = { inputMode = modeKey },
                        label = { Text(modeLabel) },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("ir_custom_mode_${modeKey.lowercase()}")
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = buttonName,
                onValueChange = { buttonName = it },
                label = { Text("Button Label (e.g., Living Room AC Power)") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ir_custom_name_input")
            )
            Spacer(Modifier.height(8.dp))

            if (inputMode == "NEC") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = customAddressHex,
                        onValueChange = { customAddressHex = it },
                        label = { Text("Address Hex") },
                        placeholder = { Text("00FF") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ir_custom_addr_input")
                    )
                    OutlinedTextField(
                        value = customCommandHex,
                        onValueChange = { customCommandHex = it },
                        label = { Text("Command Hex") },
                        placeholder = { Text("12ED") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ir_custom_cmd_input")
                    )
                }
            } else {
                OutlinedTextField(
                    value = rawPayload,
                    onValueChange = { rawPayload = it },
                    label = {
                        Text(
                            if (inputMode == "PRONTO") "Pronto Hex Code (starts with 0000)"
                            else "Raw Microseconds (e.g. 9000, 4500, 560, 1690...)"
                        )
                    },
                    placeholder = {
                        Text(
                            if (inputMode == "PRONTO") "0000 006D 0022 0002 0157 00AC ..."
                            else "9000, 4500, 560, 560, 560, 1690"
                        )
                    },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ir_custom_raw_input")
                )
            }

            if (inputMode != "PRONTO") {
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(36000 to "36 kHz", 38000 to "38 kHz", 40000 to "40 kHz").forEach { (freq, lbl) ->
                        FilterChip(
                            selected = selectedFreq == freq,
                            onClick = { selectedFreq = freq },
                            label = { Text(lbl) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        onSendCustomPattern(inputMode, customAddressHex, customCommandHex, rawPayload, selectedFreq)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VibrantViolet),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("ir_send_custom_btn")
                ) {
                    Icon(Icons.Rounded.Send, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Test Send", color = Color.White)
                }
                FilledTonalButton(
                    onClick = {
                        val effectiveName = buttonName.ifBlank {
                            when (inputMode) {
                                "PRONTO" -> "Pronto Button"
                                "RAW" -> "Raw IR Button"
                                else -> "Custom $customAddressHex:$customCommandHex"
                            }
                        }
                        onSaveCustomButton(
                            effectiveName,
                            customAddressHex,
                            customCommandHex,
                            selectedFreq,
                            inputMode,
                            rawPayload
                        )
                        buttonName = ""
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("ir_save_custom_btn")
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save Button")
                }
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Saved Remote Buttons (${savedButtons.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(8.dp))
            if (savedButtons.isEmpty()) {
                Text(
                    text = "No custom buttons saved yet. Add one above to fire it with one tap.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    savedButtons.forEach { btn ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, NeonCyanAccent.copy(alpha = 0.25f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(btn.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    val subtitle = when (btn.mode.uppercase()) {
                                        "PRONTO" -> "Pronto Hex • ${btn.rawPayload.take(26)}..."
                                        "RAW" -> "Raw Timings • ${btn.frequencyHz / 1000} kHz"
                                        else -> "NEC 0x${btn.addressHex}:0x${btn.commandHex} • ${btn.frequencyHz / 1000} kHz"
                                    }
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    FilledTonalButton(
                                        onClick = {
                                            onSendCustomPattern(
                                                btn.mode,
                                                btn.addressHex,
                                                btn.commandHex,
                                                btn.rawPayload,
                                                btn.frequencyHz
                                            )
                                        },
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Icon(Icons.Rounded.FlashOn, contentDescription = "Send ${btn.name}", modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Send")
                                    }
                                    IconButton(
                                        onClick = { onDeleteCustomButton(btn.id) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete ${btn.name}")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun IrNumberPadGrid(prefixTag: String, onDigit: (String) -> Unit) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("prev_ch", "0", "exit")
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { key ->
                    val label = when (key) {
                        "prev_ch" -> "LAST"
                        "exit" -> "EXIT"
                        else -> key
                    }
                    FilledTonalButton(
                        onClick = { onDigit(key) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("${prefixTag}_digit_${key}_btn")
                    ) {
                        Text(label, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
internal fun IrRoundIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDesc: String,
    testTag: String,
    onClick: () -> Unit
) {
    FilledTonalButton(
        onClick = onClick,
        shape = CircleShape,
        modifier = Modifier
            .size(56.dp)
            .testTag(testTag)
    ) {
        Icon(imageVector = icon, contentDescription = contentDesc)
    }
}

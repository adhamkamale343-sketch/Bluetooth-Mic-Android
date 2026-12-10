package com.bluetoothmic.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.AudioDeviceInfo
import android.media.AudioAttributes
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioTrack.Builder
import android.media.AudioRecord.Builder as RecordBuilder
import android.media.AudioTrack.MODE_STREAM
import android.media.AudioTrack.WRITE_BLOCKING
import android.media.AudioRecord.READ_BLOCKING
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlin.concurrent.thread
import kotlin.math.max

private val Bg = Color(0xFF07110D)
private val Panel = Color(0xFF102019)
private val Green = Color(0xFF31D68B)
private val Muted = Color(0xFF9AB3A6)

class MainActivity : ComponentActivity() {
    private var recorder: AudioRecord? = null
    private var player: AudioTrack? = null
    @Volatile private var running = false
    @Volatile private var muted = false
    @Volatile private var outputVolume = 0.8f
    @Volatile private var echoAmount = 0f
    private var worker: Thread? = null
    private lateinit var audioManager: AudioManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        setContent { BluetoothMicScreen() }
    }

    private fun outputs(): List<AudioDeviceInfo> =
        audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter {
            it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER ||
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }

    private fun start(deviceId: Int?) {
        if (running) return
        val rate = 48000
        val minIn = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val minOut = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minIn <= 0 || minOut <= 0) return
        val input = RecordBuilder()
            .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_IN_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(max(minIn, 4096))
            .build()
        val output = Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(max(minOut, 4096))
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setTransferMode(MODE_STREAM)
            .build()
        val selected = outputs().firstOrNull { it.id == deviceId }
        if (selected != null) output.setPreferredDevice(selected)
        input.startRecording()
        output.play()
        recorder = input
        player = output
        running = true
        worker = thread(name = "BluetoothMicAudio") {
            val buffer = ShortArray(256)
            val delay = ShortArray(rate / 3)
            var cursor = 0
            while (running) {
                val count = try { input.read(buffer, 0, buffer.size, READ_BLOCKING) } catch (_: Exception) { -1 }
                if (count > 0) {
                    for (i in 0 until count) {
                        val dry = buffer[i].toInt()
                        val delayed = delay[cursor].toInt()
                        delay[cursor] = buffer[i]
                        cursor = (cursor + 1) % delay.size
                        val wet = if (muted) 0 else (dry + delayed * echoAmount).toInt()
                        buffer[i] = (wet * outputVolume).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    }
                    try { output.write(buffer, 0, count, WRITE_BLOCKING) } catch (_: Exception) { break }
                } else if (count < 0) break
            }
            try { input.stop() } catch (_: Exception) {}
            try { input.release() } catch (_: Exception) {}
            try { output.stop() } catch (_: Exception) {}
            try { output.release() } catch (_: Exception) {}
        }
    }

    private fun stop() {
        running = false
        try { recorder?.stop() } catch (_: Exception) {}
        worker?.join(500)
        recorder = null
        player = null
        worker = null
    }

    override fun onDestroy() {
        stop()
        super.onDestroy()
    }

    @Composable
    private fun BluetoothMicScreen() {
        var isOn by remember { mutableStateOf(false) }
        var isMuted by remember { mutableStateOf(false) }
        var volume by remember { mutableFloatStateOf(0.8f) }
        var echo by remember { mutableFloatStateOf(0f) }
        var devices by remember { mutableStateOf(outputs()) }
        var selectedId by remember { mutableIntStateOf(-1) }
        var message by remember { mutableStateOf("جاهز للتشغيل") }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) { start(if (selectedId == -1) null else selectedId); isOn = running; message = if (running) "الميكروفون يعمل الآن" else "تعذر بدء الصوت" }
            else message = "لازم تسمح باستخدام الميكروفون"
        }
        MaterialTheme(colorScheme = darkColorScheme(primary = Green, background = Bg, surface = Panel)) {
            Column(Modifier.fillMaxSize().background(Bg).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(24.dp))
                Text("BLUETOOTH MIC", color = Green, fontSize = 13.sp, letterSpacing = 3.sp)
                Text("Live Microphone", color = Color.White, fontSize = 28.sp)
                Spacer(Modifier.height(28.dp))
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(if (isOn) Icons.Default.Mic else Icons.Default.MicOff, null, tint = if (isOn) Green else Muted, modifier = Modifier.size(54.dp))
                        Spacer(Modifier.height(10.dp))
                        Text(if (isOn) "LIVE" else "STANDBY", color = if (isOn) Green else Muted, fontSize = 20.sp)
                        Text(message, color = Muted, fontSize = 13.sp)
                        Spacer(Modifier.height(18.dp))
                        Button(onClick = {
                            if (isOn) { stop(); isOn = false; message = "تم إيقاف الميكروفون" }
                            else if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                start(if (selectedId == -1) null else selectedId); isOn = running; message = if (running) "الميكروفون يعمل الآن" else "تعذر بدء الصوت"
                            } else permission.launch(Manifest.permission.RECORD_AUDIO)
                        }, colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Bg), modifier = Modifier.fillMaxWidth()) {
                            Text(if (isOn) "STOP MICROPHONE" else "START MICROPHONE")
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text("AUDIO OUTPUT", color = Green, modifier = Modifier.align(Alignment.Start), fontSize = 12.sp, letterSpacing = 2.sp)
                Spacer(Modifier.height(8.dp))
                Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        devices.forEach { device ->
                            val label = when (device.type) {
                                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone Speaker"
                                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth • " + (device.productName?.toString() ?: "Speaker")
                                AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired Headphones"
                                else -> device.productName?.toString() ?: "Audio Output"
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = selectedId == device.id, onClick = {
                                    selectedId = device.id
                                    if (isOn) { stop(); start(selectedId); isOn = running }
                                }, colors = RadioButtonDefaults.colors(selectedColor = Green))
                                Text(label, color = Color.White)
                            }
                        }
                        TextButton(onClick = { devices = outputs() }) { Text("Refresh devices", color = Green) }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Speaker, null, tint = Green); Text("  Output volume", color = Color.White) }
                        Slider(value = volume, onValueChange = { volume = it; outputVolume = it }, colors = SliderDefaults.colors(thumbColor = Green, activeTrackColor = Green))
                        Text("Echo", color = Color.White)
                        Slider(value = echo, onValueChange = { echo = it; echoAmount = it * 0.55f }, colors = SliderDefaults.colors(thumbColor = Green, activeTrackColor = Green))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Mute microphone", color = Color.White)
                            Spacer(Modifier.weight(1f))
                            Switch(checked = isMuted, onCheckedChange = { isMuted = it; muted = it }, colors = SwitchDefaults.colors(checkedThumbColor = Green))
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Text("Keep your phone volume low to prevent feedback.", color = Muted, fontSize = 11.sp)
            }
        }
    }
}

package com.laneisland.car

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.laneisland.link.Frame

/** Один экран: готовность и что видит телефон. */
class CarActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        LinkService.start(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(background = Bg, surface = Card, primary = Accent)) {
                CarScreen()
            }
        }
    }
}

private val Bg = Color(0xFF0B0C14)
private val Card = Color(0xFF1B1C2A)
private val Accent = Color(0xFF9B85FF)
private val TextPrimary = Color(0xFFF2F2F8)
private val TextSecondary = Color(0xFFA5A6BC)
private val Ok = Color(0xFF3CCB86)
private val Needed = Color(0xFFFFB547)
private val Idle = Color(0xFF6F7088)

@Composable
@ReadOnlyComposable
private fun tr(ru: String, en: String): String =
    if (LocalConfiguration.current.locales[0].language == "ru") ru else en

@Composable
private fun CarScreen() {
    val context = LocalContext.current
    val status by CarHub.status.collectAsStateWithLifecycle()
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumes++
        onPauseOrDispose { }
    }
    val access = remember(resumes, status.listenerConnected) {
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    }
    val bluetooth = remember(resumes) { LinkService.canConnect(context) }
    val overlay = remember(resumes) { Settings.canDrawOverlays(context) }
    val notifications = remember(resumes) { NotificationManagerCompat.from(context).areNotificationsEnabled() }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { resumes++ }
    val askBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) LinkService.start(context)
        resumes++
    }

    Box(Modifier.fillMaxSize().background(Bg)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).safeDrawingPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("LaneIsland Car", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                Text(
                    tr("Пульт для телефона: остров на телефоне управляет музыкой магнитолы", "Phone remote: the phone's island controls the head unit's music"),
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextSecondary,
                )
                Spacer(Modifier.size(4.dp))
                Section {
                    Line(
                        tr("Доступ к уведомлениям", "Notification access"),
                        if (access) tr("Есть — видим плеер магнитолы", "Granted — the player is visible") else tr("Нужен, чтобы видеть плеер", "Needed to see the player"),
                        if (access) Ok else Needed,
                        action = if (access) null else tr("Выдать", "Grant"),
                    ) {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }
                    Line(
                        "Bluetooth",
                        when {
                            !bluetooth -> tr("Нужно разрешение, чтобы телефон мог подключиться", "Permission needed for the phone to connect")
                            status.serverUp -> tr("Ждём телефон", "Waiting for the phone")
                            else -> tr("Bluetooth выключен", "Bluetooth is off")
                        },
                        if (bluetooth && status.serverUp) Ok else Needed,
                        action = if (bluetooth) null else tr("Разрешить", "Allow"),
                    ) { askBluetooth.launch(Manifest.permission.BLUETOOTH_CONNECT) }
                    Line(
                        tr("Телефон", "Phone"),
                        status.phone?.let { tr("Подключён: $it", "Connected: $it") }
                            ?: tr("Не подключён — откройте LaneIsland на телефоне", "Not connected — open LaneIsland on the phone"),
                        if (status.phone != null) Ok else Idle,
                    )
                }
                Section {
                    Line(
                        tr("Ссылки с телефона", "Links from the phone"),
                        when {
                            overlay -> tr("«Поделиться» → LaneIsland на телефоне сразу открывает трек в Lane", "Share → LaneIsland on the phone opens the track in Lane right away")
                            notifications -> tr("Без «поверх других окон» ссылка придёт уведомлением — нажмите его", "Without \"display over other apps\" the link arrives as a notification — tap it")
                            else -> tr("Разрешите показ поверх других окон, чтобы треки с телефона открывались сами", "Allow display over other apps so tracks from the phone open by themselves")
                        },
                        when {
                            overlay -> Ok
                            notifications -> Idle
                            else -> Needed
                        },
                        action = when {
                            overlay -> null
                            !notifications -> tr("Уведомления", "Notifications")
                            else -> tr("Разрешить", "Allow")
                        },
                    ) {
                        if (!overlay && notifications) {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri())
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }
                        } else {
                            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                    Line(tr("Сейчас играет", "Now playing"), nowText(status.now), if (status.now?.track != null) Ok else Idle)
                }
            }
        }
    }
}

@Composable
private fun nowText(now: Frame.Now?): String {
    val t = now?.track ?: return tr("Ничего", "Nothing")
    val vol = tr("громкость", "volume") + " ${now.volume.current}/${now.volume.max}"
    return listOf(t.title, t.artist, t.appLabel, vol).filter { it.isNotBlank() }.joinToString(" · ")
}

@Composable
private fun Section(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Card).padding(horizontal = 18.dp, vertical = 8.dp),
    ) { content() }
}

@Composable
private fun Line(title: String, status: String, dot: Color, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(dot, CircleShape))
        Spacer(Modifier.size(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(status, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
        if (action != null) {
            Text(
                action,
                style = MaterialTheme.typography.labelLarge,
                color = Bg,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Accent)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }
    }
}

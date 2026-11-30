package com.laneisland.ui

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.laneisland.LaneApp
import com.laneisland.bridge.BridgeState
import com.laneisland.bridge.BridgeStatus
import com.laneisland.bridge.Hidden
import com.laneisland.bridge.IslandExpandWatcher
import com.laneisland.bridge.LaneListener
import com.laneisland.bridge.Quiet
import com.laneisland.bridge.SourceOnScreen
import com.laneisland.keepalive.Rebind
import com.laneisland.remote.CarLink
import com.laneisland.ui.components.AmbientBackground
import com.laneisland.ui.components.ChoiceRow
import com.laneisland.ui.components.Readiness
import com.laneisland.ui.components.SectionCard
import com.laneisland.ui.components.StatusRow
import com.laneisland.ui.components.ToggleRow
import com.laneisland.ui.components.balanced
import com.laneisland.ui.i18n.tr
import com.laneisland.ui.theme.LaneTheme
import com.laneisland.ui.theme.Motion

/** Единственный экран: живой остров, готовность и три настройки. */
@Composable
fun HomeScreen() {
    val context = LocalContext.current
    val colors = LaneTheme.colors
    val status by BridgeState.status.collectAsStateWithLifecycle()
    val settings by LaneApp.prefs.settings.collectAsStateWithLifecycle()

    // Разрешения выдаются в системных настройках — перепроверяем при каждом возвращении на экран.
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumes++
        onPauseOrDispose { }
    }
    val checks = remember(resumes, status.listenerConnected) { Checks.read(context) }
    var btAsked by remember { mutableIntStateOf(0) }
    val btGranted = remember(resumes, btAsked) { CarLink.hasPermission(context) }
    val bonded = remember(resumes, btAsked) { CarLink.bonded(context) }
    var showAllDevices by remember { mutableStateOf(false) }
    val askBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { btAsked++ }

    Box(Modifier.fillMaxSize()) {
        AmbientBackground(colors = colors.ambient, seed = 7L, modifier = Modifier.fillMaxSize())
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .safeDrawingPadding()
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Spacer(Modifier.height(18.dp))
                Column(Modifier.padding(horizontal = 4.dp)) {
                    Text("LaneIsland", style = MaterialTheme.typography.displaySmall, color = colors.textPrimary)
                    Text(
                        tr("Плеер SkLane в Origin Island", "SkLane player in Origin Island"),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.textSecondary,
                    )
                }
                Spacer(Modifier.height(6.dp))

                IslandPreview(
                    now = status.nowPlaying,
                    onCommand = { command -> sendCommand(command, status) },
                )
                AnimatedContent(
                    targetState = caption(status, checks.listenerAccess, settings.anyPlayer),
                    transitionSpec = { fadeIn(Motion.soft()) togetherWith fadeOut(Motion.snappy()) },
                    label = "caption",
                    modifier = Modifier.fillMaxWidth(),
                ) { text ->
                    Text(
                        text,
                        style = MaterialTheme.typography.labelMedium.balanced(),
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    )
                }
                Spacer(Modifier.height(4.dp))

                SectionCard(tr("Готовность", "Setup")) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusRow(
                            title = tr("Доступ к уведомлениям", "Notification access"),
                            status = if (checks.listenerAccess) {
                                tr("Есть — видим сессию плеера", "Granted — the player's session is visible")
                            } else {
                                tr("Нужен, чтобы видеть плеер и брать обложку из его карточки", "Needed to see the player and take the cover from its card")
                            },
                            readiness = if (checks.listenerAccess) Readiness.Ok else Readiness.Needed,
                            action = tr("Выдать", "Grant"),
                            onAction = { Checks.openListenerSettings(context) },
                        )
                        StatusRow(
                            title = tr("Батарея без ограничений", "Unrestricted battery"),
                            status = if (checks.battery) {
                                tr("Система не усыпит мост", "The system won't put the bridge to sleep")
                            } else {
                                tr("Иначе остров пропадёт через пару минут", "Otherwise the island disappears in a few minutes")
                            },
                            readiness = if (checks.battery) Readiness.Ok else Readiness.Needed,
                            action = tr("Снять", "Allow"),
                            onAction = { Checks.openBattery(context) },
                        )
                        StatusRow(
                            title = tr("История использования", "Usage access"),
                            status = if (checks.usageAccess) {
                                tr("Остров прячется, пока SkLane открыт", "The island hides while SkLane is open")
                            } else {
                                tr("Чтобы остров прятался, пока SkLane открыт", "So the island hides while SkLane is open")
                            },
                            readiness = if (checks.usageAccess) Readiness.Ok else Readiness.Optional,
                            action = tr("Выдать", "Grant"),
                            onAction = { Checks.openUsageAccess(context) },
                        )
                        StatusRow(
                            title = tr("Автозапуск", "Auto-start"),
                            status = tr("Разрешите в «Фоновой работе» — мост поднимется после перезагрузки", "Allow it in background settings so the bridge returns after a reboot"),
                            readiness = Readiness.Optional,
                            action = tr("Открыть", "Open"),
                            onAction = { Checks.openAutostart(context) },
                        )
                        StatusRow(
                            title = "SkLane",
                            status = if (checks.sourceInstalled) {
                                tr("Установлен", "Installed")
                            } else {
                                tr("Не найден — установите плеер", "Not found — install the player")
                            },
                            readiness = if (checks.sourceInstalled) Readiness.Ok else Readiness.Needed,
                            action = null,
                            onAction = { },
                        )
                    }
                }

                SectionCard(tr("Настройки", "Settings")) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ToggleRow(
                            title = tr("Любой плеер", "Any player"),
                            status = if (settings.anyPlayer) {
                                tr("Любой играющий, кроме уже поддержанных островом", "Any playing app, except ones the island already supports")
                            } else {
                                tr("Только SkLane", "SkLane only")
                            },
                            checked = settings.anyPlayer,
                            onChange = { on -> LaneApp.prefs.update { it.copy(anyPlayer = on) } },
                        )
                        ToggleRow(
                            title = tr("Прятать на паузе", "Hide when paused"),
                            status = if (settings.hideOnPause) {
                                tr("Через 5 секунд после паузы", "5 seconds after pausing")
                            } else {
                                tr("Остров остаётся и на паузе", "The island stays while paused")
                            },
                            checked = settings.hideOnPause,
                            onChange = { on -> LaneApp.prefs.update { it.copy(hideOnPause = on) } },
                        )
                        ChoiceRow(
                            title = tr("Сворачивать плеер", "Collapse the player"),
                            status = when {
                                !checks.expandWatch -> tr("Недоступно на этой прошивке", "Not available on this firmware")
                                settings.collapseAfterSec == 0 -> tr("Раскрытый плеер остаётся, пока его не свернёте", "The expanded player stays until you collapse it")
                                else -> tr("Через ${settings.collapseAfterSec} с без нажатий", "After ${settings.collapseAfterSec} s without taps")
                            },
                            options = listOf(10 to tr("10 с", "10 s"), 20 to tr("20 с", "20 s"), 30 to tr("30 с", "30 s"), 0 to tr("Нет", "Off")),
                            selected = settings.collapseAfterSec,
                            onSelect = { sec -> LaneApp.prefs.update { it.copy(collapseAfterSec = sec) } },
                        )
                        ToggleRow(
                            title = tr("Удерживать остров", "Keep the island"),
                            status = if (settings.continuousAnchor) {
                                tr("Беззвучный поток, пока играет музыка", "A silent stream while music plays")
                            } else {
                                tr("Только короткий импульс при старте", "Only a short pulse on start")
                            },
                            checked = settings.continuousAnchor,
                            onChange = { on -> LaneApp.prefs.update { it.copy(continuousAnchor = on) } },
                        )
                        ToggleRow(
                            title = tr("Прятать при звонке", "Hide during calls"),
                            status = tr("И в режиме автомобиля", "And in car mode"),
                            checked = settings.quietInCalls,
                            onChange = { on -> LaneApp.prefs.update { it.copy(quietInCalls = on) } },
                        )
                    }
                }

                SectionCard(tr("Магнитола", "Head unit")) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (!btGranted) {
                            StatusRow(
                                title = tr("Пульт магнитолы", "Head unit remote"),
                                status = tr(
                                    "Музыка играет в машине, а остров и кнопки громкости телефона ей управляют. Нужен доступ к Bluetooth",
                                    "Music plays in the car while the island and the phone's volume keys control it. Needs Bluetooth access",
                                ),
                                readiness = Readiness.Optional,
                                action = tr("Разрешить", "Allow"),
                                onAction = { askBluetooth.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                            )
                        } else if (bonded.isEmpty()) {
                            StatusRow(
                                title = tr("Пульт магнитолы", "Head unit remote"),
                                status = tr("Сначала сопрягите телефон с магнитолой по Bluetooth", "Pair the phone with the head unit over Bluetooth first"),
                                readiness = Readiness.Optional,
                                action = null,
                                onAction = { },
                            )
                        } else {
                            Text(
                                tr(
                                    "Выберите магнитолу с LaneIsland Car — пока она играет, в острове её музыка, а кнопки громкости телефона меняют громкость в машине",
                                    "Pick the head unit running LaneIsland Car — while it plays, the island shows its music and the phone's volume keys change the car's volume",
                                ),
                                style = MaterialTheme.typography.labelMedium.balanced(),
                                color = colors.textSecondary,
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                            // Закреплённая — всегда первой; выбранная прячет остальные, пока не нажали «Все».
                            val pinned = settings.carPinned
                            val ordered = bonded.sortedBy { it.address != pinned }
                            val chosen = ordered.filter { it.address == settings.carAddress }
                                .takeIf { it.isNotEmpty() && !showAllDevices }
                            val cars = ordered.filter { it.car || it.address == pinned }
                            val visible = chosen ?: if (showAllDevices || cars.isEmpty()) ordered else cars
                            visible.forEach { device ->
                                val address = device.address
                                val selected = settings.carAddress == address
                                val isPinned = pinned == address
                                ToggleRow(
                                    title = if (isPinned) "\uD83D\uDCCC ${device.name}" else device.name,
                                    status = when {
                                        !selected && isPinned -> tr("Закреплена · выключено", "Pinned · off")
                                        !selected -> tr("Выключено", "Off")
                                        status.car?.connected == true -> tr("На связи", "Connected")
                                        else -> tr("Ждём магнитолу: Bluetooth и LaneIsland Car на ней", "Waiting for the head unit: Bluetooth and LaneIsland Car on it")
                                    },
                                    checked = selected,
                                    onChange = { on ->
                                        LaneApp.prefs.update { it.copy(carAddress = if (on) address else null) }
                                        showAllDevices = false
                                    },
                                )
                            }
                            val active = bonded.firstOrNull { it.address == settings.carAddress }
                            if (active != null) {
                                ToggleRow(
                                    title = tr("Закрепить в списке", "Pin in the list"),
                                    status = if (pinned == active.address) {
                                        tr("${active.name} всегда первой", "${active.name} always comes first")
                                    } else {
                                        tr("Чтобы магнитола не терялась среди устройств", "So the head unit doesn't get lost among devices")
                                    },
                                    checked = pinned == active.address,
                                    onChange = { on -> LaneApp.prefs.update { it.copy(carPinned = if (on) active.address else null) } },
                                )
                                ToggleRow(
                                    title = tr("Автоподключение", "Auto-connect"),
                                    status = if (settings.carAutoConnect) {
                                        tr("Как только телефон соединится с магнитолой по Bluetooth", "As soon as the phone connects to the head unit over Bluetooth")
                                    } else {
                                        tr("Только кнопкой «Подключить»", "Only with the Connect button")
                                    },
                                    checked = settings.carAutoConnect,
                                    onChange = { on -> LaneApp.prefs.update { it.copy(carAutoConnect = on) } },
                                )
                                if (status.car?.connected != true) {
                                    StatusRow(
                                        title = tr("Подключить сейчас", "Connect now"),
                                        status = tr("Телефон рядом с магнитолой и соединён с ней по Bluetooth", "The phone is near the head unit and connected over Bluetooth"),
                                        readiness = Readiness.Optional,
                                        action = tr("Подключить", "Connect"),
                                        onAction = { LaneListener.instance?.connectCarNow() },
                                    )
                                }
                            }
                            if (visible.size < bonded.size) {
                                StatusRow(
                                    title = tr("Нет в списке?", "Not listed?"),
                                    status = tr("Показать все сопряжённые устройства", "Show all paired devices"),
                                    readiness = Readiness.Optional,
                                    action = tr("Все", "All"),
                                    onAction = { showAllDevices = true },
                                )
                            }
                        }
                    }
                }

                SectionCard(tr("Совет", "Tip")) {
                    StatusRow(
                        title = tr("Два плеера в шторке?", "Two players in the shade?"),
                        status = tr(
                            "Скройте уведомления SkLane — управление останется в острове",
                            "Hide SkLane's notifications — controls stay in the island",
                        ),
                        readiness = Readiness.Optional,
                        action = tr("Открыть", "Open"),
                        onAction = { Checks.openSourceNotifications(context) },
                    )
                }

                Text(
                    "v${checks.version} · ${context.packageName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textTertiary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 20.dp),
                )
            }
        }
    }
}

@Composable
private fun caption(status: BridgeStatus, access: Boolean, anyPlayer: Boolean): String {
    val now = status.nowPlaying
    return when {
        !access -> tr("Выдайте доступ к уведомлениям — без него плеер не виден", "Grant notification access — the player isn't visible without it")
        !status.listenerConnected -> tr("Подключаемся к системе…", "Connecting to the system…")
        status.quiet == Quiet.Call -> tr("Пауза на время звонка", "Paused during the call")
        status.quiet == Quiet.Car -> tr("Пауза: режим автомобиля", "Paused: car mode")
        now != null && status.hidden == Hidden.Paused -> tr("На паузе — остров убран до продолжения", "Paused — the island is back when music resumes")
        now != null && now.remote -> tr("В острове музыка магнитолы: ${now.appLabel}", "The island shows the head unit's music: ${now.appLabel}")
        now != null && status.hidden == Hidden.SourceOnScreen -> tr("${now.appLabel} открыт — остров спрятан", "${now.appLabel} is open — the island is hidden")
        now != null -> tr("Сейчас в острове: ${now.appLabel}. Нажмите на пилюлю", "In the island now: ${now.appLabel}. Tap the pill")
        anyPlayer -> tr("Включите музыку в любом плеере", "Start music in any player")
        else -> tr("Включите музыку в SkLane", "Start music in SkLane")
    }
}

private fun sendCommand(command: Command, status: BridgeStatus) {
    val listener = LaneListener.instance ?: return
    val playing = status.nowPlaying?.playing == true
    listener.pressKey(
        when (command) {
            Command.PlayPause -> if (playing) KeyEvent.KEYCODE_MEDIA_PAUSE else KeyEvent.KEYCODE_MEDIA_PLAY
            Command.Next -> KeyEvent.KEYCODE_MEDIA_NEXT
            Command.Prev -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        },
    )
}

/** Проверки и переходы в системные настройки. */
private data class Checks(
    val listenerAccess: Boolean,
    val battery: Boolean,
    val usageAccess: Boolean,
    val expandWatch: Boolean,
    val sourceInstalled: Boolean,
    val version: String,
) {
    companion object {
        fun read(context: Context): Checks {
            val pm = context.packageManager
            return Checks(
                listenerAccess = Rebind.hasAccess(context),
                battery = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName),
                usageAccess = SourceOnScreen.hasAccess(context),
                expandWatch = IslandExpandWatcher.readable(context),
                sourceInstalled = runCatching { pm.getPackageInfo(LaneApp.SOURCE_PACKAGE, 0) }.isSuccess,
                version = runCatching { pm.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "",
            )
        }

        fun openListenerSettings(context: Context) {
            val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    ComponentName(context, LaneListener::class.java).flattenToString(),
                )
            if (!start(context, detail)) start(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        @android.annotation.SuppressLint("BatteryLife")
        fun openBattery(context: Context) {
            val request = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${context.packageName}".toUri())
            if (!start(context, request)) openAppDetails(context)
        }

        /** Экран фоновой работы vivo/iQOO; на других прошивках — карточка приложения. */
        fun openAutostart(context: Context) {
            val screens = listOf(
                Intent("permission.intent.action.softPermissionDetail")
                    .setComponent(ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.SoftPermissionDetailActivity"))
                    .putExtra("packagename", context.packageName),
                Intent().setComponent(ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity")),
                Intent().setComponent(ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager")),
            )
            if (screens.none { start(context, it) }) openAppDetails(context)
        }

        /** Сразу на страницу приложения в «Доступе к истории использования», если прошивка умеет. */
        fun openUsageAccess(context: Context) {
            val direct = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, "package:${context.packageName}".toUri())
            if (!start(context, direct)) start(context, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }

        fun openSourceNotifications(context: Context) {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, LaneApp.SOURCE_PACKAGE)
            if (!start(context, intent)) {
                start(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${LaneApp.SOURCE_PACKAGE}".toUri()))
            }
        }

        private fun openAppDetails(context: Context) {
            start(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
        }

        private fun start(context: Context, intent: Intent): Boolean =
            runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }
}

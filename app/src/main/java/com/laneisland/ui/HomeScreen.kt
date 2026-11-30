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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.laneisland.LaneApp
import com.laneisland.Settings as LaneSettings
import com.laneisland.bridge.BridgeState
import com.laneisland.bridge.BridgeStatus
import com.laneisland.bridge.Hidden
import com.laneisland.bridge.IslandExpandWatcher
import com.laneisland.bridge.LaneListener
import com.laneisland.bridge.Quiet
import com.laneisland.bridge.SourceOnScreen
import com.laneisland.keepalive.Rebind
import com.laneisland.remote.BondedDevice
import com.laneisland.remote.CarLink
import com.laneisland.ui.components.ActionRow
import com.laneisland.ui.components.AmbientBackground
import com.laneisland.ui.components.IconToggle
import com.laneisland.ui.components.LiquidSegmented
import com.laneisland.ui.components.PillButton
import com.laneisland.ui.components.Readiness
import com.laneisland.ui.components.Sheet
import com.laneisland.ui.components.ToggleTile
import com.laneisland.ui.components.ValueSlider
import com.laneisland.ui.components.balanced
import com.laneisland.ui.components.bouncyClickable
import com.laneisland.ui.glass.FrostedCard
import com.laneisland.ui.i18n.tr
import com.laneisland.ui.theme.DuoIcon
import com.laneisland.ui.theme.DuoIcons
import com.laneisland.ui.theme.LaneTheme
import com.laneisland.ui.theme.Motion
import com.laneisland.ui.theme.Shapes

private enum class Panel { Setup, Car }

/**
 * Единственный экран, без прокрутки на телефоне 6,3″ (≈405×880 dp): сверху остров, снизу — под
 * большим пальцем — магнитола, сворачивание и четыре плитки-переключателя. Редкое (разрешения,
 * выбор магнитолы) — в листах, которые открываются кнопками.
 */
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
    val askBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { btAsked++ }
    var panel by remember { mutableStateOf<Panel?>(null) }

    Box(Modifier.fillMaxSize()) {
        AmbientBackground(colors = colors.ambient, seed = 7L, modifier = Modifier.fillMaxSize())
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            // Крупный шрифт или маленький экран — тогда уж прокрутка, чем обрезанные кнопки.
            val compact = maxHeight < 700.dp
            Column(
                Modifier
                    .fillMaxSize()
                    .then(if (compact) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier.widthIn(max = 560.dp).fillMaxWidth().then(if (compact) Modifier else Modifier.weight(1f)),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Header(needed = checks.needed, onClick = { panel = Panel.Setup })
                    IslandPreview(now = status.nowPlaying, onCommand = { command -> sendCommand(command, status) })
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
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        )
                    }
                    if (!compact) Spacer(Modifier.weight(1f))
                    CarCard(
                        status = status,
                        settings = settings,
                        btGranted = btGranted,
                        bonded = bonded,
                        onAskBluetooth = { askBluetooth.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                        onOpen = { panel = Panel.Car },
                    )
                    CollapseCard(settings = settings, available = checks.expandWatch)
                    Tiles(settings)
                }
            }
        }

        Sheet(
            visible = panel == Panel.Setup,
            title = tr("Готовность", "Setup"),
            icon = if (checks.needed == 0) DuoIcons.Shield else DuoIcons.Warning,
            onDismiss = { panel = null },
        ) {
            SetupContent(checks)
        }
        Sheet(
            visible = panel == Panel.Car,
            title = tr("Магнитола", "Head unit"),
            icon = DuoIcons.Car,
            onDismiss = { panel = null },
        ) {
            CarContent(
                status = status,
                settings = settings,
                btGranted = btGranted,
                bonded = bonded,
                onAskBluetooth = { askBluetooth.launch(Manifest.permission.BLUETOOTH_CONNECT) },
            )
        }
    }
}

/** Название и кнопка готовности: зелёная — всё выдано, янтарная — сколько ещё нужно. */
@Composable
private fun Header(needed: Int, onClick: () -> Unit) {
    val colors = LaneTheme.colors
    val tone by animateColorAsState(if (needed == 0) colors.success else colors.warning, Motion.snappy(), label = "ready")
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("LaneIsland", style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)
            Text(
                tr("Плеер SkLane в Origin Island", "SkLane player in Origin Island"),
                style = MaterialTheme.typography.labelMedium,
                color = colors.textSecondary,
            )
        }
        Row(
            Modifier
                .bouncyClickable(glowColor = tone, glowShape = Shapes.Pill, onClick = onClick)
                .clip(Shapes.Pill)
                .background(tone.copy(alpha = 0.14f))
                .heightIn(min = 44.dp)
                .padding(start = 10.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DuoIcon(if (needed == 0) DuoIcons.Shield else DuoIcons.Warning, colors.textPrimary, accent = tone.copy(alpha = 0.7f), size = 22.dp)
            Text(
                if (needed == 0) tr("Готово", "Ready") else tr("Нужно: $needed", "Needed: $needed"),
                style = MaterialTheme.typography.labelLarge,
                color = colors.textPrimary,
            )
        }
    }
}

/** Магнитола одной карточкой: кто, на связи ли, громкость ползунком. Тап — лист с настройками. */
@Composable
private fun CarCard(
    status: BridgeStatus,
    settings: LaneSettings,
    btGranted: Boolean,
    bonded: List<BondedDevice>,
    onAskBluetooth: () -> Unit,
    onOpen: () -> Unit,
) {
    val colors = LaneTheme.colors
    val car = status.car
    val device = bonded.firstOrNull { it.address == settings.carAddress }
    val connected = car?.connected == true
    val tone by animateColorAsState(
        when {
            connected -> colors.success
            device != null -> colors.warning
            else -> colors.accent
        },
        Motion.snappy(),
        label = "carTone",
    )
    FrostedCard(Modifier.fillMaxWidth().bouncyClickable(pressedScale = 0.98f, onClick = onOpen), shape = Shapes.Card) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DuoIcon(DuoIcons.Car, colors.textPrimary, accent = tone.copy(alpha = 0.6f), size = 28.dp)
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        device?.name ?: tr("Пульт магнитолы", "Head unit remote"),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        when {
                            !btGranted -> tr("Музыка в машине, управление с телефона", "Music in the car, control from the phone")
                            device == null -> tr("Выберите магнитолу с LaneIsland Car", "Pick the head unit running LaneIsland Car")
                            connected && status.nowPlaying?.remote == true -> tr("На связи · играет ${status.nowPlaying?.appLabel}", "Connected · ${status.nowPlaying?.appLabel} playing")
                            connected -> tr("На связи", "Connected")
                            settings.carAutoConnect -> tr("Ждём магнитолу", "Waiting for the head unit")
                            else -> tr("Не подключена", "Not connected")
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                when {
                    !btGranted -> PillButton(tr("Разрешить", "Allow"), onClick = onAskBluetooth)
                    device == null -> PillButton(tr("Выбрать", "Pick"), onClick = onOpen)
                    !connected -> PillButton(tr("Подключить", "Connect")) { LaneListener.instance?.connectCarNow() }
                }
            }
            AnimatedVisibility(
                visible = connected && (car?.volume ?: -1) >= 0 && (car?.volumeMax ?: 0) > 0,
                enter = fadeIn(Motion.snappy()) + expandVertically(Motion.soft()),
                exit = fadeOut(Motion.snappy()) + shrinkVertically(Motion.soft()),
            ) {
                ValueSlider(
                    icon = DuoIcons.Volume,
                    value = car?.volume ?: 0,
                    max = car?.volumeMax ?: 0,
                    label = tr("Громкость в машине", "Car volume"),
                ) { v -> LaneListener.instance?.setCarVolume(v) }
            }
        }
    }
}

/** Сворачивание раскрытого плеера — ступенчатый «жидкий» слайдер в одну строку. */
@Composable
private fun CollapseCard(settings: LaneSettings, available: Boolean) {
    val colors = LaneTheme.colors
    FrostedCard(Modifier.fillMaxWidth(), shape = Shapes.Card) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            DuoIcon(DuoIcons.Timer, colors.textPrimary, accent = colors.accent.copy(alpha = 0.55f), size = 26.dp)
            Spacer(Modifier.size(10.dp))
            Column(Modifier.weight(0.9f)) {
                Text(tr("Сворачивать", "Collapse"), style = MaterialTheme.typography.labelLarge, color = colors.textPrimary, maxLines = 1)
                Text(
                    if (available) tr("раскрытый плеер", "expanded player") else tr("недоступно", "unavailable"),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                    maxLines = 1,
                )
            }
            LiquidSegmented(
                options = listOf(10 to tr("10 с", "10 s"), 20 to tr("20 с", "20 s"), 30 to tr("30 с", "30 s"), 0 to tr("Нет", "Off")),
                selected = settings.collapseAfterSec,
                onSelect = { sec -> if (available) LaneApp.prefs.update { it.copy(collapseAfterSec = sec) } },
                modifier = Modifier.weight(1.5f),
            )
        }
    }
}

/** Четыре настройки — плитками 2×2, как в пункте управления. */
@Composable
private fun Tiles(settings: LaneSettings) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ToggleTile(
                icon = DuoIcons.Apps,
                title = tr("Любой плеер", "Any player"),
                state = if (settings.anyPlayer) tr("Все, кроме поддержанных", "All but supported") else tr("Только SkLane", "SkLane only"),
                checked = settings.anyPlayer,
                modifier = Modifier.weight(1f),
            ) { on -> LaneApp.prefs.update { it.copy(anyPlayer = on) } }
            ToggleTile(
                icon = DuoIcons.PauseCircle,
                title = tr("Прятать на паузе", "Hide when paused"),
                state = if (settings.hideOnPause) tr("Через 5 с", "After 5 s") else tr("Остров остаётся", "Island stays"),
                checked = settings.hideOnPause,
                modifier = Modifier.weight(1f),
            ) { on -> LaneApp.prefs.update { it.copy(hideOnPause = on) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ToggleTile(
                icon = DuoIcons.Anchor,
                title = tr("Удерживать", "Keep island"),
                state = if (settings.continuousAnchor) tr("Беззвучный поток", "Silent stream") else tr("Импульс при старте", "Pulse on start"),
                checked = settings.continuousAnchor,
                modifier = Modifier.weight(1f),
            ) { on -> LaneApp.prefs.update { it.copy(continuousAnchor = on) } }
            ToggleTile(
                icon = DuoIcons.Phone,
                title = tr("Прятать при звонке", "Hide on calls"),
                state = tr("И в режиме авто", "And in car mode"),
                checked = settings.quietInCalls,
                modifier = Modifier.weight(1f),
            ) { on -> LaneApp.prefs.update { it.copy(quietInCalls = on) } }
        }
    }
}

@Composable
private fun SetupContent(checks: Checks) {
    val context = LocalContext.current
    val colors = LaneTheme.colors
    ActionRow(
        icon = DuoIcons.Bell,
        title = tr("Доступ к уведомлениям", "Notification access"),
        status = if (checks.listenerAccess) tr("Есть — видим сессию плеера", "Granted — the player's session is visible") else tr("Нужен, чтобы видеть плеер и его обложку", "Needed to see the player and its cover"),
        readiness = if (checks.listenerAccess) Readiness.Ok else Readiness.Needed,
        action = tr("Выдать", "Grant"),
        onAction = { Checks.openListenerSettings(context) },
    )
    ActionRow(
        icon = DuoIcons.Battery,
        title = tr("Батарея без ограничений", "Unrestricted battery"),
        status = if (checks.battery) tr("Система не усыпит мост", "The system won't put the bridge to sleep") else tr("Иначе остров пропадёт через пару минут", "Otherwise the island disappears in a few minutes"),
        readiness = if (checks.battery) Readiness.Ok else Readiness.Needed,
        action = tr("Снять", "Allow"),
        onAction = { Checks.openBattery(context) },
    )
    ActionRow(
        icon = DuoIcons.Note,
        title = "SkLane",
        status = if (checks.sourceInstalled) tr("Установлен", "Installed") else tr("Не найден — установите плеер", "Not found — install the player"),
        readiness = if (checks.sourceInstalled) Readiness.Ok else Readiness.Needed,
        action = null,
        onAction = { },
    )
    ActionRow(
        icon = DuoIcons.Eye,
        title = tr("История использования", "Usage access"),
        status = tr("Остров прячется, пока SkLane открыт", "The island hides while SkLane is open"),
        readiness = if (checks.usageAccess) Readiness.Ok else Readiness.Optional,
        action = tr("Выдать", "Grant"),
        onAction = { Checks.openUsageAccess(context) },
    )
    ActionRow(
        icon = DuoIcons.Power,
        title = tr("Автозапуск", "Auto-start"),
        status = tr("Мост поднимется после перезагрузки", "The bridge returns after a reboot"),
        readiness = Readiness.Optional,
        action = tr("Открыть", "Open"),
        onAction = { Checks.openAutostart(context) },
    )
    ActionRow(
        icon = DuoIcons.Layers,
        title = tr("Два плеера в шторке?", "Two players in the shade?"),
        status = tr("Скройте уведомления SkLane — управление останется в острове", "Hide SkLane's notifications — controls stay in the island"),
        readiness = Readiness.Optional,
        action = tr("Открыть", "Open"),
        onAction = { Checks.openSourceNotifications(context) },
    )
    Text(
        "v${checks.version} · ${context.packageName}",
        style = MaterialTheme.typography.labelSmall,
        color = colors.textTertiary,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
    )
}

@Composable
private fun CarContent(
    status: BridgeStatus,
    settings: LaneSettings,
    btGranted: Boolean,
    bonded: List<BondedDevice>,
    onAskBluetooth: () -> Unit,
) {
    val colors = LaneTheme.colors
    var showAll by remember { mutableStateOf(false) }
    if (!btGranted) {
        ActionRow(
            icon = DuoIcons.Bluetooth,
            title = tr("Доступ к Bluetooth", "Bluetooth access"),
            status = tr("Музыка играет в машине, а остров и кнопки громкости телефона ей управляют", "Music plays in the car while the island and the phone's volume keys control it"),
            readiness = Readiness.Needed,
            action = tr("Разрешить", "Allow"),
            onAction = onAskBluetooth,
        )
        return
    }
    if (bonded.isEmpty()) {
        ActionRow(
            icon = DuoIcons.Bluetooth,
            title = tr("Нет сопряжённых устройств", "No paired devices"),
            status = tr("Сначала сопрягите телефон с магнитолой по Bluetooth", "Pair the phone with the head unit over Bluetooth first"),
            readiness = Readiness.Needed,
            action = null,
            onAction = { },
        )
        return
    }
    // Закреплённая — всегда первой; выбранная прячет остальные, пока не нажали «Все».
    val pinned = settings.carPinned
    val ordered = bonded.sortedBy { it.address != pinned }
    val chosen = ordered.filter { it.address == settings.carAddress }.takeIf { it.isNotEmpty() && !showAll }
    val cars = ordered.filter { it.car || it.address == pinned }
    val visible = chosen ?: if (showAll || cars.isEmpty()) ordered else cars
    visible.forEach { device ->
        val selected = settings.carAddress == device.address
        DeviceRow(
            device = device,
            selected = selected,
            pinned = pinned == device.address,
            status = when {
                !selected -> tr("Нажмите, чтобы выбрать", "Tap to pick")
                status.car?.connected == true -> tr("На связи", "Connected")
                else -> tr("Ждём: Bluetooth и LaneIsland Car на ней", "Waiting: Bluetooth and LaneIsland Car on it")
            },
            connected = selected && status.car?.connected == true,
            onSelect = {
                LaneApp.prefs.update { it.copy(carAddress = if (selected) null else device.address) }
                showAll = false
            },
            onPin = { on -> LaneApp.prefs.update { it.copy(carPinned = if (on) device.address else null) } },
        )
    }
    if (visible.size < bonded.size) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            PillButton(tr("Показать все устройства (${bonded.size})", "Show all devices (${bonded.size})")) { showAll = true }
        }
    }
    if (settings.carAddress != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ToggleTile(
                icon = DuoIcons.Auto,
                title = tr("Автоподключение", "Auto-connect"),
                state = if (settings.carAutoConnect) tr("По Bluetooth", "On Bluetooth") else tr("Только кнопкой", "Button only"),
                checked = settings.carAutoConnect,
                modifier = Modifier.weight(1f),
            ) { on -> LaneApp.prefs.update { it.copy(carAutoConnect = on) } }
            ToggleTile(
                icon = DuoIcons.Link,
                title = tr("Подключить", "Connect"),
                state = if (status.car?.connected == true) tr("На связи", "Connected") else tr("Сейчас", "Now"),
                checked = status.car?.connected == true,
                modifier = Modifier.weight(1f),
            ) { LaneListener.instance?.connectCarNow() }
        }
    }
    ActionRow(
        icon = DuoIcons.Share,
        title = tr("Трек из Lane — в машину", "A track from Lane to the car"),
        status = tr("В Lane на телефоне: «Поделиться» → «На магнитолу»", "In Lane on the phone: Share → To the head unit"),
        readiness = Readiness.Optional,
        action = null,
        onAction = { },
    )
    Text(
        tr("На магнитоле нужен LaneIsland Car", "The head unit needs LaneIsland Car"),
        style = MaterialTheme.typography.labelSmall,
        color = colors.textTertiary,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun DeviceRow(
    device: BondedDevice,
    selected: Boolean,
    pinned: Boolean,
    connected: Boolean,
    status: String,
    onSelect: () -> Unit,
    onPin: (Boolean) -> Unit,
) {
    val colors = LaneTheme.colors
    val bg by animateColorAsState(if (selected) colors.accent.copy(alpha = 0.18f) else colors.card, Motion.snappy(), label = "devBg")
    val fill = when {
        connected -> colors.success
        selected -> colors.accent
        else -> colors.textTertiary
    }
    Row(
        Modifier
            .fillMaxWidth()
            .bouncyClickable(pressedScale = 0.97f, onClick = onSelect)
            .clip(Shapes.Chip)
            .background(bg)
            .heightIn(min = 60.dp)
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DuoIcon(if (device.car) DuoIcons.Car else DuoIcons.Bluetooth, colors.textPrimary, accent = fill.copy(alpha = 0.6f), size = 26.dp)
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(device.name, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(status, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconToggle(DuoIcons.Pin, tr("Закрепить первой в списке", "Pin to the top"), pinned, onPin)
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
    /** Без этого мост не работает: доступ к уведомлениям, батарея, сам плеер. */
    val needed: Int get() = listOf(listenerAccess, battery, sourceInstalled).count { !it }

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

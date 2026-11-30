package com.laneisland.screenshots

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.laneisland.bridge.BridgeState
import com.laneisland.bridge.BridgeStatus
import com.laneisland.bridge.CarStatus
import com.laneisland.bridge.NowPlaying
import com.laneisland.ui.HomeScreen
import com.laneisland.ui.theme.LaneTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Снимки экрана на JVM (без телефона). Запуск: gradlew testPowerampDebugUnitTest -Pscreenshots
 * Картинки — в app/build/outputs/roborazzi.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// Экран пользователя: 1216×2640, 6,3″ — около 405×880 dp при xxhdpi.
@Config(sdk = [35], qualifiers = "ru-w405dp-h880dp-xxhdpi")
class ScreenshotTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun cover(): Bitmap {
        val b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val p = Paint().apply {
            shader = LinearGradient(0f, 0f, 256f, 256f, 0xFFFF5C8A.toInt(), 0xFF7C5CFF.toInt(), Shader.TileMode.CLAMP)
        }
        Canvas(b).drawRect(0f, 0f, 256f, 256f, p)
        return b
    }

    private fun playing(title: String = "Ночной город", artist: String = "Lane Session Band", playing: Boolean = true): BridgeStatus {
        val art = cover()
        return BridgeStatus(
            listenerConnected = true,
            mirroring = true,
            nowPlaying = NowPlaying(
                packageName = "com.skiy.lane",
                appLabel = "SkLane",
                title = title,
                artist = artist,
                art = art.asImageBitmap(),
                artSource = art,
                playing = playing,
                durationMs = 214_000,
                positionMs = 83_000,
                positionAt = SystemClock.elapsedRealtime(),
                speed = 1f,
            ),
        )
    }

    private fun render(status: BridgeStatus) {
        BridgeState.update { status }
        compose.mainClock.autoAdvance = false
        compose.setContent { LaneTheme { HomeScreen() } }
        compose.runOnUiThread {
            val content = compose.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 120, 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 48))
                .build()
            ViewCompat.dispatchApplyWindowInsets(content, insets)
        }
        compose.mainClock.advanceTimeBy(2_000)
    }

    private fun expand() {
        compose.onNodeWithContentDescription(if (compose.activity.resources.configuration.locales[0].language == "ru") "Остров" else "Island")
            .performClick()
        compose.mainClock.advanceTimeBy(2_000)
    }

    private fun open(text: String) {
        compose.onNodeWithText(text, substring = true).performClick()
        compose.mainClock.advanceTimeBy(2_000)
    }

    private fun shot(name: String) = compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")

    @Test
    fun emptyRu() {
        render(BridgeStatus())
        shot("1_empty_ru")
    }

    @Test
    fun collapsedRu() {
        render(playing())
        shot("2_collapsed_ru")
    }

    @Test
    fun expandedRu() {
        render(playing(title = "Очень длинное название трека, которое не помещается в одну строку", artist = "Исполнитель с длинным именем и ещё соавторы"))
        expand()
        shot("3_expanded_ru")
    }

    @Test
    fun carRu() {
        render(
            playing().copy(
                nowPlaying = playing().nowPlaying?.copy(remote = true, appLabel = "Lane"),
                car = CarStatus(connected = true, name = "Teyes-BT", volume = 18, volumeMax = 40),
            ),
        )
        expand()
        shot("6_car_expanded_ru")
    }

    @Test
    fun setupSheetRu() {
        render(playing())
        open("Нужно")
        shot("7_setup_sheet_ru")
    }

    @Test
    fun carSheetRu() {
        render(playing())
        open("Пульт магнитолы")
        shot("8_car_sheet_ru")
    }

    @Test
    @Config(qualifiers = "en-w405dp-h880dp-xxhdpi")
    fun expandedEn() {
        render(playing(playing = false))
        expand()
        shot("4_expanded_paused_en")
    }

    @Test
    @Config(qualifiers = "ru-w360dp-h640dp-xhdpi")
    fun narrowRu() {
        render(playing())
        expand()
        shot("5_narrow_ru")
    }
}

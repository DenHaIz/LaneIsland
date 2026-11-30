plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val appVersionName = "0.3"

android {
    namespace = "com.laneisland"
    compileSdk = 37

    defaultConfig {
        minSdk = 34
        targetSdk = 36
        versionCode = 3
        versionName = appVersionName
    }

    // Origin Player пускает в остров только музыкальные приложения из своего белого списка,
    // поэтому мост ставится под именем пакета одного из них. Код у всех вариантов один.
    flavorDimensions += "identity"
    productFlavors {
        // OriginOS 7 Global: пакет из белого списка Origin Player, который он обслуживает через
        // обычную медиа-сессию. Проверено на vivo V2515 — полный нативный плеер в острове.
        create("poweramp") {
            dimension = "identity"
            applicationId = "com.maxmpz.audioplayer"
        }
        // Запасной вариант для Global, если на телефоне уже стоит настоящий Poweramp.
        create("soundcloud") {
            dimension = "identity"
            applicationId = "com.soundcloud.android"
        }
        // Китайская OriginOS: Luna из её белого списка.
        create("luna") {
            dimension = "identity"
            applicationId = "com.luna.music"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Подпись debug-ключом из общего ANDROID_USER_HOME — APK сразу ставится на телефон.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { test ->
            // Скриншоты экрана (Robolectric) — только по запросу: gradlew testPowerampDebugUnitTest -Pscreenshots
            if (project.hasProperty("screenshots")) {
                test.systemProperty("roborazzi.test.record", "true")
                test.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
                test.filter.includeTestsMatching("com.laneisland.screenshots.*")
            } else {
                test.filter.excludeTestsMatching("com.laneisland.screenshots.*")
            }
        }
    }
}

kotlin {
    compilerOptions {
        optIn.addAll(
            "androidx.compose.foundation.ExperimentalFoundationApi",
        )
    }
}

dependencies {
    implementation(project(":link"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.profileinstaller)

    testImplementation(libs.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.test.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

// Все release-APK в dist/ с понятными именами: LaneIsland-poweramp-0.2.apk и т.д.
tasks.register<Copy>("dist") {
    dependsOn("assembleRelease")
    from(layout.buildDirectory.dir("outputs/apk")) {
        include("*/release/*.apk")
        eachFile {
            val flavor = relativePath.segments.first()
            relativePath = RelativePath(true, "LaneIsland-$flavor-$appVersionName.apk")
        }
    }
    into(rootProject.layout.projectDirectory.dir("dist"))
    includeEmptyDirs = false
}

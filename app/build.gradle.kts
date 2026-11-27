plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val appVersionName = "0.1"

android {
    namespace = "com.laneisland"
    compileSdk = 37

    defaultConfig {
        minSdk = 34
        targetSdk = 36
        versionCode = 1
        versionName = appVersionName
    }

    // Origin Player пускает в остров только музыкальные приложения из своего белого списка,
    // поэтому мост ставится под именем пакета одного из них. Код у всех вариантов один.
    flavorDimensions += "identity"
    productFlavors {
        create("joox") {
            dimension = "identity"
            applicationId = "com.tencent.ibg.joox"
        }
        create("salt") {
            dimension = "identity"
            applicationId = "com.salt.music"
        }
        create("hiby") {
            dimension = "identity"
            applicationId = "com.hiby.music"
        }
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
            // Скриншоты экрана (Robolectric) — только по запросу: gradlew testJooxDebugUnitTest -Pscreenshots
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

// Все release-APK в dist/ с понятными именами: LaneIsland-joox-1.0.apk и т.д.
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

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val appVersionName = "0.4"

// Приложение для магнитолы: отдаёт телефону, что играет, и выполняет его команды.
// Своё имя пакета — маскироваться на магнитоле не под кого.
android {
    namespace = "com.laneisland.car"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.laneisland.car"
        minSdk = 34
        targetSdk = 36
        versionCode = 4
        versionName = appVersionName
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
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
}

dependencies {
    implementation(project(":link"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)

    testImplementation(libs.junit)
}

tasks.register<Copy>("dist") {
    dependsOn("assembleRelease")
    from(layout.buildDirectory.file("outputs/apk/release/car-release.apk")) {
        rename { "LaneIsland-Car-$appVersionName.apk" }
    }
    into(rootProject.layout.projectDirectory.dir("dist"))
}

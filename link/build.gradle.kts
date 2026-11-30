plugins {
    alias(libs.plugins.android.library)
}

// Общее для телефона и магнитолы: протокол Bluetooth-связи и перемотка медиа-клавишами.
android {
    namespace = "com.laneisland.link"
    compileSdk = 37

    defaultConfig {
        minSdk = 34
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(libs.androidx.media3.session)
    testImplementation(libs.junit)
}

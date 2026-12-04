plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "ru.svoytil.agent"
    compileSdk = 35

    defaultConfig {
        applicationId = "ru.svoytil.agent"
        minSdk = 26
        targetSdk = 35
        versionCode = 81
        versionName = "0.12.67"
        buildConfigField("String", "API_BASE_URL", "\"https://agent.svoy-til.ru\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Имя выходного APK: svoy-tyl_v<версия>.apk
    applicationVariants.all {
        val variant = this
        outputs.all {
            val output = this as com.android.build.gradle.internal.api.BaseVariantOutputImpl
            output.outputFileName = "svoy-tyl_v${variant.versionName}.apk"
        }
    }
}

dependencies {
    // Compose
    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // Сеть
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.code.gson:gson:2.11.0")

    // Фоновые задачи
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // Виджеты (Glance)
    implementation("androidx.glance:glance-appwidget:1.1.1")

    // Загрузка изображений
    implementation("io.coil-kt:coil-compose:2.6.0")

    // Безопасность (шифрованное хранение токена устройства)
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // Биометрия (доступ к секретам по отпечатку пальца)
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")

    // Wake word (офлайн, Vosk)
    implementation("com.alphacephei:vosk-android:0.3.75")
    implementation("net.java.dev.jna:jna:5.13.0@aar")

    // Состояние виджета Glance (PreferencesGlanceStateDefinition)
    implementation("androidx.datastore:datastore-preferences:1.1.1")
}

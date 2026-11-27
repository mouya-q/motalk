plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val apiUrl = (project.findProperty("motalkApiUrl") as String?) ?: "http://10.0.2.2:8080"

android {
    namespace = "com.mouya.motalk"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mouya.motalk"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("String", "API_BASE_URL", "\"$apiUrl\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    buildTypes {
        debug { manifestPlaceholders["cleartextAllowed"] = "true" }
        release { manifestPlaceholders["cleartextAllowed"] = "false" }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    // compose-bom 2026.06.01 -> Compose 1.11.4 / material3 1.4.0
    // (minCompileSdk 34~35, minAGP 8.1.1~8.6.0)，与本项目 compileSdk 36 + AGP 8.13.2 兼容。
    // 注意：2026.08.00 起 Compose 1.12 要求 compileSdk 37 + AGP 9.1.0，升级前须先升级工具链。
    val composeBom = platform("androidx.compose:compose-bom:2026.06.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.13.0")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")

    // ktor 3.5.3 配套 okhttp 5.3.2（minCompileSdk 1，无限制）。
    // 注意：3.6.0+ 会拉入 okhttp 5.5.x，该版本要求 compileSdk 37，在 compileSdk 36 下会
    // 直接在 :app:checkDebugAarMetadata 失败。
    implementation("io.ktor:ktor-client-core:3.5.3")
    implementation("io.ktor:ktor-client-okhttp:3.5.3")
    implementation("io.ktor:ktor-client-content-negotiation:3.5.3")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.5.3")
    implementation("io.ktor:ktor-client-websockets:3.5.3")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    debugImplementation("androidx.compose.ui:ui-tooling")
}


kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
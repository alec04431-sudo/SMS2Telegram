plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val konturBotToken = providers.gradleProperty("KONTUR_BOT_TOKEN")
    .orElse(providers.environmentVariable("KONTUR_BOT_TOKEN"))
    .getOrElse("")
    .replace("\\r", "")
    .replace("\\n", "")
    .trim()
val konturAdminChatId = providers.gradleProperty("KONTUR_ADMIN_CHAT_ID")
    .orElse(providers.environmentVariable("KONTUR_ADMIN_CHAT_ID"))
    .getOrElse("")
    .replace("\\r", "")
    .replace("\\n", "")
    .trim()

android {
    namespace = "com.tigerworkshop.sms2telegram"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.tigerworkshop.sms2telegram"
        minSdk = 21
        targetSdk = 36
        versionCode = 7
        versionName = "1.3.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Supplied only at build time; never commit the real token to the repository.
        val escapedKonturBotToken = konturBotToken
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
        buildConfigField("String", "KONTUR_BOT_TOKEN", "\"$escapedKonturBotToken\"")
        val escapedKonturAdminChatId = konturAdminChatId.replace("\\", "\\\\").replace("\"", "\\\"")
        buildConfigField("String", "KONTUR_ADMIN_CHAT_ID", "\"$escapedKonturAdminChatId\"")
    }

    buildTypes {
        release {
            // Enables code-related app optimization.
            isMinifyEnabled = true

            // Enables resource shrinking.
            isShrinkResources = true

            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
        viewBinding = true
        buildConfig = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
}

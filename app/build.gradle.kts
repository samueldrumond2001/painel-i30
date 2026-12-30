plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Pasta de saida curta, opcional: evita o limite de tamanho de caminho do Windows (-Psaida=C:/algum/lugar).
providers.gradleProperty("saida").orNull?.let { layout.buildDirectory.set(file(it)) }

android {
    namespace = "br.i30.painel"
    compileSdk = 37

    defaultConfig {
        applicationId = "br.i30.painel"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            // Uso pessoal: assinado com a chave de debug deste PC para poder atualizar por cima.
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.02.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}

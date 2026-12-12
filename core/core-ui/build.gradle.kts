plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace  = "dev.renomerx.fsx.core.ui"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    api(platform(libs.compose.bom))
    api(libs.bundles.compose)
    api(libs.compose.material3)
    api(libs.compose.material.icons)
    api(libs.coil.compose)
    api(libs.palette)

    implementation(project(":core:core-model"))
    implementation(project(":core:core-common"))

    debugApi(libs.compose.ui.tooling)
    debugApi(libs.compose.ui.test.manifest)
}
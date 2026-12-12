plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "dev.renomerx.fsx.core.database"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

ksp {
    val rawSchemasDir = file("$projectDir/schemas")
    val resolvedSchemaPath = if (
        rawSchemasDir.absolutePath.any { it.isWhitespace() } &&
        System.getProperty("os.name").lowercase().contains("win")
    ) {
        runCatching {
            val proc = ProcessBuilder("cmd", "/c", "for %I in (\"${rawSchemasDir.absolutePath}\") do @echo %~sI")
                .redirectErrorStream(true)
                .start()
            val shortPath = proc.inputStream.bufferedReader().readText().trim()
            proc.waitFor()
            shortPath.takeIf { it.isNotBlank() && !it.any(Char::isWhitespace) }
        }.getOrNull() ?: rawSchemasDir.absolutePath
    } else {
        rawSchemasDir.absolutePath
    }
    arg("room.schemaLocation", resolvedSchemaPath)
}

dependencies {
    implementation(project(":core:core-model"))
    implementation(project(":core:core-common"))

    implementation(libs.bundles.room)
    ksp(libs.room.compiler)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.bundles.testing)
    testImplementation(libs.room.testing)
}
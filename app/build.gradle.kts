import java.io.File
import java.net.URI
import java.util.Properties
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.process.CommandLineArgumentProvider

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Backend host per machine, set in local.properties (not committed):
//   backendBaseUrl=http://10.0.2.2:8000      (emulator, no adb reverse)
//   backendBaseUrl=http://192.168.1.20:8000  (phone on the same Wi-Fi)
// Default is localhost: works with `adb reverse tcp:8000 tcp:8000` (phone over USB or emulator).
val backendBaseUrl: String = run {
    val props = Properties()
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { props.load(it) }
    props.getProperty("backendBaseUrl") ?: "http://localhost:8000"
}

// Google sign in: Web client ID (public, not a secret). Override in local.properties if needed.
val googleWebClientId: String = run {
    val props = Properties()
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { props.load(it) }
    props.getProperty("googleWebClientId")
        ?: "288616084064-8r47digl5m3lhbivvsetr85ba4g18qm7.apps.googleusercontent.com"
}

android {
    namespace = "com.example.medtrack"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.medtrack"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        buildConfigField("String", "BACKEND_BASE_URL", "\"$backendBaseUrl\"")
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"$googleWebClientId\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // shared debug key: same SHA-1 on every PC, so Google sign in works for the whole team
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets {
        getByName("androidTest").assets.directories.add("$projectDir/schemas")
    }
}

dependencies {
    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.text)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.work.runtime)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation("io.coil-kt:coil-compose:2.7.0")

    // google sign in
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")

    testImplementation(libs.junit)

    androidTestImplementation(composeBom)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.room.testing)

    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation("androidx.work:work-runtime:2.11.2")

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)
}

class RoomSchemaArgProvider(
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    val schemaDir: File,
) : CommandLineArgumentProvider {

    override fun asArguments(): Iterable<String> {
        return listOf("room.schemaLocation=${schemaDir.path}")
    }
}

ksp {
    // KSP arguments cannot contain spaces. gradle property roomSchemaLocation
    // (machine-local, e.g. a junction) overrides the path when the repo path has one.
    arg(
        RoomSchemaArgProvider(
            File(
                providers.gradleProperty("roomSchemaLocation")
                    .orElse(file("schemas").absolutePath)
                    .get(),
            )
        )
    )
}
// Phone on USB + localhost backend: forward the phone's backend port to this laptop
// on every build, so re-plugging the phone never needs a manual `adb reverse`.
// No device or no adb: prints a line and the build carries on.
val adbReverse = tasks.register("adbReverse") {
    val adb = androidComponents.sdkComponents.adb
    val uri = URI(backendBaseUrl)
    val usesLocalhost = uri.host == "localhost" || uri.host == "127.0.0.1"
    val port = if (uri.port > 0) uri.port else 80
    onlyIf { usesLocalhost }
    doLast {
        fun adbRun(vararg args: String): String = try {
            val p = ProcessBuilder(adb.get().asFile.absolutePath, *args).redirectErrorStream(true).start()
            p.inputStream.bufferedReader().readText().also { p.waitFor() }
        } catch (e: Exception) {
            ""
        }
        val devices = adbRun("devices").lines().drop(1)
            .map { it.split("\t") }
            .filter { it.size == 2 && it[1].trim() == "device" }
            .map { it[0] }
        if (devices.isEmpty()) println("adbReverse: no device plugged in, skipped")
        devices.forEach { serial ->
            adbRun("-s", serial, "reverse", "tcp:$port", "tcp:$port")
            println("adbReverse: $serial port $port -> this computer")
        }
    }
}
tasks.named("preBuild") { dependsOn(adbReverse) }

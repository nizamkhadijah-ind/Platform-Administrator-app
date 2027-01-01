import com.android.build.api.variant.BuildConfigField
import java.security.MessageDigest
import java.util.Base64
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt.android)
}

android {
    namespace = "com.sumberbarokah.adminapp"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.sumberbarokah.adminapp"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val localDebugKeystore = file("${rootDir}/debug.keystore")

    signingConfigs {
        if (localDebugKeystore.exists()) {
            create("debugConfig") {
                storeFile = localDebugKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
        create("release") {
            val keystorePath = System.getenv("ANDROID_RELEASE_KEYSTORE_FILE")
            val storePass = System.getenv("ANDROID_RELEASE_STORE_PASSWORD")
            val keyAliasValue = System.getenv("ANDROID_RELEASE_KEY_ALIAS")
            val keyPass = System.getenv("ANDROID_RELEASE_KEY_PASSWORD")

            if (
                !keystorePath.isNullOrBlank() &&
                !storePass.isNullOrBlank() &&
                !keyAliasValue.isNullOrBlank() &&
                !keyPass.isNullOrBlank()
            ) {
                storeFile = file(keystorePath)
                storeType = "PKCS12"
                storePassword = storePass
                keyAlias = keyAliasValue
                keyPassword = keyPass
            }
        }
    }

    buildTypes {
        debug {
            if (localDebugKeystore.exists()) {
                signingConfig = signingConfigs.getByName("debugConfig")
            }
            isMinifyEnabled = false
        }
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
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

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }

    sourceSets {
        getByName("androidTest").assets.directories.add("$projectDir/schemas")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.incremental", "true")
    arg("room.generateKotlin", "true")
}

abstract class GenerateEmbeddedCatalogKeyTask : DefaultTask() {
    @get:Input
    abstract val productionMode: Property<Boolean>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    init {
        outputs.upToDateWhen { false }
        doNotTrackState("Reads embedded catalog key secret from environment variable without caching.")
    }

    @TaskAction
    fun generate() {
        val outRoot = outputDir.get().asFile
        val targetDir = outRoot.resolve("p2a")
        if (targetDir.exists()) {
            targetDir.deleteRecursively()
        }
        targetDir.mkdirs()

        val keyBytes: ByteArray
        val mode: String
        if (productionMode.get()) {
            mode = "PRODUCTION"
            val rawSecret = System.getenv(SECRET_ENV_NAME)
            if (rawSecret.isNullOrBlank()) {
                throw GradleException(
                    "Release build failed closed: environment variable $SECRET_ENV_NAME is missing or empty.",
                )
            }
            val trimmed = rawSecret.trim()
            if (trimmed.length % 4 != 0 || !STRICT_BASE64_REGEX.matches(trimmed)) {
                throw GradleException(
                    "Release build failed closed: $SECRET_ENV_NAME is not valid standard Base64.",
                )
            }
            val decoded = try {
                Base64.getDecoder().decode(trimmed)
            } catch (_: IllegalArgumentException) {
                throw GradleException(
                    "Release build failed closed: $SECRET_ENV_NAME could not be Base64-decoded.",
                )
            }
            if (Base64.getEncoder().encodeToString(decoded) != trimmed) {
                decoded.fill(0)
                throw GradleException(
                    "Release build failed closed: $SECRET_ENV_NAME is not canonical Base64.",
                )
            }
            if (decoded.size != EXPECTED_KEY_BYTES) {
                val actualLen = decoded.size
                decoded.fill(0)
                throw GradleException(
                    "Release build failed closed: $SECRET_ENV_NAME must decode to exact $EXPECTED_KEY_BYTES bytes (got $actualLen).",
                )
            }
            keyBytes = decoded
        } else {
            mode = "DEBUG_FIXTURE"
            keyBytes = MessageDigest.getInstance("SHA-256")
                .digest(DEBUG_FIXTURE_LABEL.toByteArray(Charsets.UTF_8))
        }

        try {
            val fingerprint = MessageDigest.getInstance("SHA-256")
                .digest(keyBytes)
                .joinToString(separator = "") { b -> "%02x".format(b) }

            if (productionMode.get()) {
                val expectedFpRaw = System.getenv(EXPECTED_FINGERPRINT_ENV_NAME)?.trim()?.lowercase()
                if (expectedFpRaw.isNullOrEmpty()) {
                    throw GradleException(
                        "Release build failed closed: environment variable $EXPECTED_FINGERPRINT_ENV_NAME is missing or empty.",
                    )
                }
                if (!SHA256_HEX_REGEX.matches(expectedFpRaw)) {
                    throw GradleException(
                        "Release build failed closed: $EXPECTED_FINGERPRINT_ENV_NAME must be exact 64 hexadecimal characters.",
                    )
                }
                val matched = MessageDigest.isEqual(
                    fingerprint.toByteArray(Charsets.US_ASCII),
                    expectedFpRaw.toByteArray(Charsets.US_ASCII),
                )
                if (!matched) {
                    throw GradleException(
                        "Release build failed closed: $SECRET_ENV_NAME SHA-256 fingerprint does not match $EXPECTED_FINGERPRINT_ENV_NAME.",
                    )
                }
            }

            targetDir.resolve("catalog_key.bin").writeBytes(keyBytes)
            targetDir.resolve("catalog_key_meta.properties").writeText(
                buildString {
                    appendLine("mode=$mode")
                    appendLine("key_length_bytes=$EXPECTED_KEY_BYTES")
                    appendLine("key_sha256_fingerprint=$fingerprint")
                },
                Charsets.UTF_8,
            )
            logger.lifecycle("Embedded P2-A catalog key asset generated (mode=$mode, bytes=$EXPECTED_KEY_BYTES).")
        } finally {
            keyBytes.fill(0)
        }
    }

    companion object {
        const val SECRET_ENV_NAME = "ADMIN_CATALOG_PRODUCTION_KEY_B64"
        const val EXPECTED_FINGERPRINT_ENV_NAME = "EXPECTED_CATALOG_KEY_SHA256_FINGERPRINT"
        const val EXPECTED_KEY_BYTES = 32
        private const val DEBUG_FIXTURE_LABEL =
            "pos-parfum-debug-test-fixture-catalog-key-do-not-use-in-production"
        private val STRICT_BASE64_REGEX = Regex("^[A-Za-z0-9+/=]+$")
        private val SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")
    }
}

androidComponents {
    onVariants { variant ->
        val isRelease = variant.buildType == "release"
        val mode = if (isRelease) "PRODUCTION" else "DEBUG_FIXTURE"
        val taskName = "generate${variant.name.replaceFirstChar { it.uppercaseChar() }}CatalogKey"
        val taskProvider = tasks.register<GenerateEmbeddedCatalogKeyTask>(taskName) {
            group = "security"
            description = "Embeds P2-A catalog key asset for ${variant.name} (never cached or logged)."
            productionMode.set(isRelease)
            outputDir.set(layout.buildDirectory.dir("generated/catalogKey/${variant.name}/assets"))
        }
        variant.sources.assets?.addGeneratedSourceDirectory(
            taskProvider,
            GenerateEmbeddedCatalogKeyTask::outputDir,
        )
        variant.buildConfigFields?.put(
            "CATALOG_KEY_EMBEDDED_MODE",
            BuildConfigField("String", "\"$mode\"", "Embedded P2-A catalog key mode (non-secret)"),
        )
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.mlkit.barcode.scanning)
    implementation(libs.zxing.core)
    implementation(libs.bouncycastle.bcprov)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.kotlinx.coroutines.test)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

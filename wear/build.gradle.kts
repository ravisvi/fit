import java.io.File
import java.util.Properties
import org.gradle.api.GradleException
import org.gradle.api.file.Directory
import org.gradle.api.provider.ProviderFactory

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

/**
 * Holds verified Android upload keystore credentials resolved for release bundle signing.
 *
 * @property storeFile Resolved keystore file on disk.
 * @property storePassword Password protecting the keystore container.
 * @property keyAlias Alias of the upload signing key inside the keystore.
 * @property keyPassword Password protecting the upload signing key.
 */
data class WearUploadSigningCredentials(
    val storeFile: File,
    val storePassword: String,
    val keyAlias: String,
    val keyPassword: String,
)

/**
 * Loads optional upload signing properties from gitignored `keystore.properties` using
 * configuration-cache-tracked file contents.
 *
 * @param providers Gradle [ProviderFactory] tracking file existence and contents.
 * @param rootDir Repository root directory containing optional `keystore.properties`.
 */
fun loadWearKeystoreProperties(
    providers: ProviderFactory,
    rootDir: Directory,
): Properties {
    val text = providers.fileContents(rootDir.file("keystore.properties")).asText.orNull
    return Properties().apply {
        if (!text.isNullOrBlank()) {
            load(text.reader())
        }
    }
}

/**
 * Resolves a release configuration value from environment variables, Gradle properties, or
 * gitignored `keystore.properties` in priority order.
 *
 * @param key Configuration key name.
 * @param providers Gradle [ProviderFactory] for configuration-cache-safe lookups.
 * @param keystoreProps Loaded properties from `keystore.properties` if present.
 */
fun resolveWearReleaseProperty(
    key: String,
    providers: ProviderFactory,
    keystoreProps: Properties,
): String? {
    val envValue = providers.environmentVariable(key).orNull?.trim()?.takeIf { it.isNotEmpty() }
    if (envValue != null) return envValue
    val gradleValue = providers.gradleProperty(key).orNull?.trim()?.takeIf { it.isNotEmpty() }
    if (gradleValue != null) return gradleValue
    return keystoreProps.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() }
}

/**
 * Resolves and validates shared upload signing credentials; returns `null` when all inputs are
 * absent (leaving release unsigned locally) and fails fast on partial inputs or missing files.
 *
 * @param providers Gradle [ProviderFactory] for configuration-cache-safe lookups.
 * @param rootDir Repository root directory used to resolve relative keystore paths.
 */
fun resolveWearUploadSigningCredentials(
    providers: ProviderFactory,
    rootDir: Directory,
): WearUploadSigningCredentials? {
    val keystoreProps = loadWearKeystoreProperties(providers, rootDir)
    val storePath = resolveWearReleaseProperty("SIMPLYFIT_UPLOAD_STORE_FILE", providers, keystoreProps)
    val storePassword = resolveWearReleaseProperty("SIMPLYFIT_UPLOAD_STORE_PASSWORD", providers, keystoreProps)
    val keyAlias = resolveWearReleaseProperty("SIMPLYFIT_UPLOAD_KEY_ALIAS", providers, keystoreProps)
    val keyPassword = resolveWearReleaseProperty("SIMPLYFIT_UPLOAD_KEY_PASSWORD", providers, keystoreProps)
    val values = listOf(storePath, storePassword, keyAlias, keyPassword)
    if (values.all { it == null }) return null
    if (values.any { it == null }) {
        throw GradleException(
            "Incomplete release signing configuration: provide all of SIMPLYFIT_UPLOAD_STORE_FILE, " +
                "SIMPLYFIT_UPLOAD_STORE_PASSWORD, SIMPLYFIT_UPLOAD_KEY_ALIAS, and SIMPLYFIT_UPLOAD_KEY_PASSWORD.",
        )
    }
    val rawFile = File(storePath!!)
    val resolvedStoreFile = if (rawFile.isAbsolute) rawFile else rootDir.file(storePath).asFile
    if (!resolvedStoreFile.isFile) {
        throw GradleException("Release upload keystore file not found at: ${resolvedStoreFile.absolutePath}")
    }
    return WearUploadSigningCredentials(
        storeFile = resolvedStoreFile,
        storePassword = storePassword!!,
        keyAlias = keyAlias!!,
        keyPassword = keyPassword!!,
    )
}

/**
 * Resolves and validates a positive integer Android `versionCode` from environment or Gradle properties.
 *
 * @param key Environment/Gradle property key name.
 * @param defaultValue Default positive integer used when [key] is unset.
 * @param providers Gradle [ProviderFactory] for configuration-cache-safe lookups.
 */
fun resolveWearPositiveVersionCode(
    key: String,
    defaultValue: Int,
    providers: ProviderFactory,
): Int {
    val raw = providers.environmentVariable(key).orNull?.trim()?.takeIf { it.isNotEmpty() }
        ?: providers.gradleProperty(key).orNull?.trim()?.takeIf { it.isNotEmpty() }
        ?: return defaultValue
    val parsed = raw.toIntOrNull()
        ?: throw GradleException("$key must be a positive integer, got '$raw'.")
    if (parsed <= 0) {
        throw GradleException("$key must be > 0, got $parsed.")
    }
    return parsed
}

val appVersionCode = resolveWearPositiveVersionCode("SIMPLYFIT_APP_VERSION_CODE", 2, providers)
val wearVersionCode = resolveWearPositiveVersionCode("SIMPLYFIT_WEAR_VERSION_CODE", 3, providers)
if (appVersionCode == wearVersionCode) {
    throw GradleException(
        "Colliding versionCode=$wearVersionCode for :app and :wear under com.ravi.simplyfit; " +
            "set distinct SIMPLYFIT_APP_VERSION_CODE and SIMPLYFIT_WEAR_VERSION_CODE values.",
    )
}
val wearVersionName = providers.environmentVariable("SIMPLYFIT_VERSION_NAME").orNull
    ?.trim()?.takeIf { it.isNotEmpty() }
    ?: providers.gradleProperty("SIMPLYFIT_VERSION_NAME").orNull?.trim()?.takeIf { it.isNotEmpty() }
    ?: "0.2.0"
val uploadSigning = resolveWearUploadSigningCredentials(providers, rootProject.layout.projectDirectory)

android {
    namespace = "com.ravi.fit.wear"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        // Must match :app applicationId so Play Services Wearable MessageClient pairs phone <-> watch.
        applicationId = "com.ravi.simplyfit"
        minSdk = 30
        targetSdk = 36
        versionCode = wearVersionCode
        versionName = wearVersionName
    }

    signingConfigs {
        if (uploadSigning != null) {
            create("release") {
                storeFile = uploadSigning.storeFile
                storePassword = uploadSigning.storePassword
                keyAlias = uploadSigning.keyAlias
                keyPassword = uploadSigning.keyPassword
            }
        }
    }

    buildTypes {
        release {
            if (uploadSigning != null) {
                signingConfig = signingConfigs.getByName("release")
            }
            // Explicit defensive setting: AGP 9.5.2 defaults to SYMBOL_TABLE for release builds,
            // and bundled AndroidX .so libraries ship pre-stripped (upstream symbols tracked under
            // Google IssueTracker #592140388).
            ndk {
                debugSymbolLevel = "SYMBOL_TABLE"
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.systemProperties["robolectric.pixelCopyRenderMode"] = "hardware"
                val recordSnapshots = providers.gradleProperty("recordSnapshots").orElse("false").get()
                it.systemProperties["tinyteam.recordSnapshots"] = recordSnapshots
                if (recordSnapshots.equals("true", ignoreCase = true) &&
                    !it.systemProperties.containsKey("roborazzi.test.record")
                ) {
                    it.systemProperties["roborazzi.test.record"] = "true"
                }
            }
        }
    }
}

roborazzi {
    outputDir.set(layout.projectDirectory.dir("src/test/snapshots"))
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.ui)
    implementation(libs.ui.graphics)
    implementation(libs.ui.tooling.preview)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.wear.compose.foundation)
    implementation(libs.wear.compose.material3)
    implementation(libs.wear.compose.ui.tooling)
    implementation(libs.wear.tooling.preview)
    implementation(libs.wear.tiles)
    implementation(libs.wear.protolayout)
    implementation(libs.wear.protolayout.expression)
    implementation(libs.health.services.client)
    implementation(libs.play.services.wearable)
    implementation(libs.guava)

    debugImplementation(libs.ui.tooling)
    debugImplementation(libs.ui.test.manifest)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
    testImplementation(libs.ui.test.junit4)
    testImplementation(libs.wear.tiles.testing)
}

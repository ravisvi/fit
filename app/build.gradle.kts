import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.roborazzi)
}

val localProperties = Properties().apply {
    val localPropsFile = rootProject.file("local.properties")
    if (localPropsFile.isFile) {
        localPropsFile.inputStream().use(::load)
    }
}
val defaultGeminiApiKey: String = localProperties
    .getProperty("GEMINI_API_KEY", "")
    .trim()
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")
val defaultGitHubFeedbackToken: String = localProperties
    .getProperty("GITHUB_FEEDBACK_TOKEN", "")
    .trim()
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")
val defaultGitHubFeedbackRepo: String = localProperties
    .getProperty("GITHUB_FEEDBACK_REPO", "ravisvi/fit")
    .trim()
    .ifEmpty { "ravisvi/fit" }
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")

android {
    namespace = "com.ravi.fit"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.ravi.simplyfit"
        minSdk = 34
        targetSdk = 37
        versionCode = 2
        versionName = "0.2.0"
        buildConfigField("String", "DEFAULT_GEMINI_API_KEY", "\"$defaultGeminiApiKey\"")
        buildConfigField("String", "DEFAULT_GITHUB_FEEDBACK_TOKEN", "\"$defaultGitHubFeedbackToken\"")
        buildConfigField("String", "DEFAULT_GITHUB_FEEDBACK_REPO", "\"$defaultGitHubFeedbackRepo\"")
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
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
    implementation(libs.material3)
    implementation(libs.material.icons.core)
    implementation(libs.activity.compose)
    implementation(libs.core.splashscreen)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.navigation.compose)
    implementation(libs.datastore.preferences)
    implementation(libs.health.connect.client)
    implementation(libs.play.services.wearable)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    implementation(libs.kotlinx.coroutines.android)
    ksp(libs.room.compiler)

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
    testImplementation(libs.room.testing)
}

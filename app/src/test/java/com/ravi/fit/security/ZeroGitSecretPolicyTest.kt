package com.ravi.fit.security

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Automated guardrail test suite verifying Zero-Git API Key Security, Zero Audio Focus,
 * release bundle secret zeroing, workflow credential hygiene, and disjoint phone/Wear versioning
 * across the repository source tree.
 */
class ZeroGitSecretPolicyTest {

    /**
     * Verifies `.gitignore` excludes `local.properties`, `.env*`, and keystore artifacts, and scans
     * tracked source, Gradle, workflow, `:wear`, manifest, and documentation files to ensure zero
     * hardcoded API keys, GitHub tokens, or PEM private keys exist.
     */
    @Test
    fun repositoryFiles_neverContainHardcodedSecrets_andGitignoreProtectsSensitiveFiles() {
        val repoRoot = resolveRepoRoot()
        val gitignoreText = File(repoRoot, ".gitignore").readText()
        assertTrue(".gitignore must exclude local.properties", gitignoreText.contains("local.properties"))
        assertTrue(".gitignore must exclude .env", gitignoreText.contains(".env"))
        assertTrue(".gitignore must exclude keystore.properties", gitignoreText.contains("keystore.properties"))
        assertTrue(".gitignore must exclude *.jks", gitignoreText.contains("*.jks"))

        val secretRegex = Regex(
            "(AIza[0-9A-Za-z_\\-]{20,}|AQ\\.[0-9A-Za-z_\\-]{20,}|ghp_[0-9A-Za-z_]{20,}|" +
                "github_pat_[0-9A-Za-z_]{20,}|gho_[0-9A-Za-z_]{20,}|" +
                "-----BEGIN " + "(?:RSA |EC |OPENSSH )?" + "PRIVATE KEY-----)",
        )
        val filesToScan = collectSourceAndConfigFiles(repoRoot)
        assertTrue("Expected non-empty source scan", filesToScan.isNotEmpty())
        assertTrue(
            "Expected .github/workflows/play-internal.yml in secret scan",
            filesToScan.any { it.relativeTo(repoRoot).path == ".github/workflows/play-internal.yml" },
        )
        assertTrue(
            "Expected wear/build.gradle.kts in secret scan",
            filesToScan.any { it.relativeTo(repoRoot).path == "wear/build.gradle.kts" },
        )

        val violations = filesToScan.mapNotNull { file ->
            val content = file.readText()
            if (secretRegex.containsMatchIn(content)) file.relativeTo(repoRoot).path else null
        }
        assertTrue("Hardcoded secret or private key detected in: $violations", violations.isEmpty())
    }

    /**
     * Verifies `app/build.gradle.kts` zeroes `DEFAULT_GEMINI_API_KEY` and
     * `DEFAULT_GITHUB_FEEDBACK_TOKEN` inside `buildTypes.release` so developer `local.properties`
     * secrets never compile into Play Console release `.aab` bundles.
     */
    @Test
    fun appBuildGradle_zeroesDeveloperBuildConfigSecretsInReleaseBuildType() {
        val repoRoot = resolveRepoRoot()
        val appGradleText = File(repoRoot, "app/build.gradle.kts").readText()
        val releaseBlock = extractBraceBlock(appGradleText, "release {")
        assertTrue(
            "buildTypes.release must explicitly zero DEFAULT_GEMINI_API_KEY",
            releaseBlock.contains("buildConfigField(\"String\", \"DEFAULT_GEMINI_API_KEY\", \"\\\"\\\"\")"),
        )
        assertTrue(
            "buildTypes.release must explicitly zero DEFAULT_GITHUB_FEEDBACK_TOKEN",
            releaseBlock.contains("buildConfigField(\"String\", \"DEFAULT_GITHUB_FEEDBACK_TOKEN\", \"\\\"\\\"\")"),
        )
    }

    /**
     * Regression guard against AGP 9 partial R8 `packageScope` optimization over `kotlin.**` /
     * `kotlinx.**`, which repackages subclasses into the root package while leaving
     * `kotlin.sequences.*` superclasses package-private and crashes Play release builds at launch
     * with `IllegalAccessError`.
     */
    @Test
    fun releaseBuildTypes_doNotEnablePartialR8PackageScopeOverKotlinStdlib() {
        val repoRoot = resolveRepoRoot()
        for (gradlePath in listOf("app/build.gradle.kts", "wear/build.gradle.kts")) {
            val gradleText = File(repoRoot, gradlePath).readText()
            val releaseBlock = extractBraceBlock(gradleText, "release {")
            val activeLines = releaseBlock
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("//") && !it.startsWith("*") }
                .joinToString("\n")
            assertFalse(
                "$gradlePath buildTypes.release must not configure partial R8 packageScope over kotlin.**",
                activeLines.contains("packageScope"),
            )
        }
    }

    /**
     * Verifies `:app` and `:wear` share `applicationId = "com.ravi.simplyfit"`, enforce non-colliding
     * default `versionCode` values (`2` vs `3`), validate cross-module collisions, and keep Wear OS
     * `targetSdk = 36`.
     */
    @Test
    fun phoneAndWearBuildGradle_enforceSharedApplicationIdAndDisjointVersionCodes() {
        val repoRoot = resolveRepoRoot()
        val appGradleText = File(repoRoot, "app/build.gradle.kts").readText()
        val wearGradleText = File(repoRoot, "wear/build.gradle.kts").readText()

        assertTrue(appGradleText.contains("applicationId = \"com.ravi.simplyfit\""))
        assertTrue(wearGradleText.contains("applicationId = \"com.ravi.simplyfit\""))
        assertTrue("wear/build.gradle.kts must keep targetSdk = 36", wearGradleText.contains("targetSdk = 36"))

        val appDefaultCode = Regex("""resolvePositiveVersionCode\("SIMPLYFIT_APP_VERSION_CODE",\s*(\d+)""")
            .find(appGradleText)?.groupValues?.get(1)?.toInt()
        val wearDefaultCode = Regex("""resolveWearPositiveVersionCode\("SIMPLYFIT_WEAR_VERSION_CODE",\s*(\d+)""")
            .find(wearGradleText)?.groupValues?.get(1)?.toInt()
        assertEquals(2, appDefaultCode)
        assertEquals(3, wearDefaultCode)
        assertNotEquals(appDefaultCode, wearDefaultCode)

        assertTrue(appGradleText.contains("if (appVersionCode == wearVersionCode)"))
        assertTrue(wearGradleText.contains("if (appVersionCode == wearVersionCode)"))
    }

    /**
     * Verifies `.github/workflows/play-internal.yml` isolates decoded credentials to `$RUNNER_TEMP`
     * with `chmod 600`, cleans them up in an `if: always()` step, builds both `.aab` bundles,
     * computes disjoint even/odd version codes, and targets `internal` and `wear:internal`.
     */
    @Test
    fun playInternalWorkflow_enforcesRunnerTempCleanupAndDisjointTracks() {
        val repoRoot = resolveRepoRoot()
        val workflowText = File(repoRoot, ".github/workflows/play-internal.yml").readText()

        assertTrue(workflowText.contains("APP_VERSION_CODE=$((10 + GITHUB_RUN_NUMBER * 2))"))
        assertTrue(workflowText.contains("WEAR_VERSION_CODE=$((11 + GITHUB_RUN_NUMBER * 2))"))
        assertTrue(workflowText.contains("\$RUNNER_TEMP/simplyfit-upload.jks"))
        assertTrue(workflowText.contains("\$RUNNER_TEMP/play-service-account.json"))
        assertTrue(workflowText.contains("chmod 600"))
        assertTrue(workflowText.contains("./gradlew :app:bundleRelease :wear:bundleRelease"))
        assertTrue(workflowText.contains("track: internal"))
        assertTrue(workflowText.contains("track: wear:internal"))
        assertTrue(workflowText.contains("if: always()"))
        assertTrue(
            "Workflow must delete decoded RUNNER_TEMP credentials",
            workflowText.contains("rm -f \"\$RUNNER_TEMP/simplyfit-upload.jks\" \"\$RUNNER_TEMP/play-service-account.json\""),
        )
        assertFalse(
            "Workflow must not store credentials under GITHUB_WORKSPACE",
            workflowText.contains("GITHUB_WORKSPACE/simplyfit-upload.jks"),
        )
        val smokeUnitIndex = workflowText.indexOf("com.ravi.fit.ReleaseLaunchSmokeTest")
        val emulatorGateIndex = workflowText.indexOf("scripts/verify_release_aab_launch.sh")
        val playUploadIndex = workflowText.indexOf("r0adkll/upload-google-play@v1")
        assertTrue(
            "Workflow must run ReleaseLaunchSmokeTest before uploading to Google Play",
            smokeUnitIndex in 0 until playUploadIndex,
        )
        assertTrue(
            "Workflow must run scripts/verify_release_aab_launch.sh before uploading to Google Play",
            emulatorGateIndex in 0 until playUploadIndex,
        )
    }

    /**
     * Verifies production `app/src/main` sources never import or reference forbidden Android audio
     * focus or media playback APIs so Nike Run Club / Spotify audio is never interrupted.
     */
    @Test
    fun mainSources_strictlyObeyZeroAudioFocusPolicy() {
        val repoRoot = resolveRepoRoot()
        val mainDir = File(repoRoot, "app/src/main/java")
        val forbiddenTokens = listOf(
            "AudioManager",
            "AudioFocusRequest",
            "requestAudioFocus",
            "abandonAudioFocus",
            "MediaPlayer",
            "MediaSession",
            "SoundPool",
            "ToneGenerator",
            "TextToSpeech",
        )
        val kotlinFiles = mainDir.walkTopDown().filter { file -> file.isFile && file.extension == "kt" }.toList()
        assertTrue(kotlinFiles.isNotEmpty())

        val violations = mutableListOf<String>()
        kotlinFiles.forEach { file ->
            val text = file.readText()
            forbiddenTokens.forEach { token ->
                if (text.contains(token)) {
                    violations.add("${file.relativeTo(repoRoot).path}: $token")
                }
            }
        }
        assertTrue("Zero Audio Focus violation(s): $violations", violations.isEmpty())
    }

    /**
     * Verifies the lightweight `:wear` strength-only companion never invokes `ExerciseClient`
     * (which would interfere with Fitbit Exercise run tracking on Pixel Watch 3) and obeys the
     * Zero Audio Focus policy.
     */
    @Test
    fun wearSources_neverUseExerciseClientOrAudioFocus() {
        val repoRoot = resolveRepoRoot()
        val wearDir = File(repoRoot, "wear/src/main/java")
        if (!wearDir.exists()) return
        val forbiddenTokens = listOf(
            "ExerciseClient",
            "ExerciseType.RUNNING",
            "AudioManager",
            "AudioFocusRequest",
            "requestAudioFocus",
            "MediaPlayer",
            "MediaSession",
        )
        val kotlinFiles = wearDir.walkTopDown().filter { file -> file.isFile && file.extension == "kt" }.toList()
        assertTrue("Expected non-empty :wear source scan", kotlinFiles.isNotEmpty())
        val violations = mutableListOf<String>()
        kotlinFiles.forEach { file ->
            val text = file.readText()
            forbiddenTokens.forEach { token ->
                if (text.contains(token)) {
                    violations.add("${file.relativeTo(repoRoot).path}: $token")
                }
            }
        }
        assertTrue(":wear strength-only guardrail violation(s): $violations", violations.isEmpty())
    }

    /**
     * Verifies root `README.md` exists, links at least [MIN_README_SCREENSHOTS] screenshots under
     * `docs/screenshots/`, and every referenced local screenshot is a non-empty valid PNG file.
     */
    @Test
    fun readmeDocumentation_existsAndReferencesValidLocalPngScreenshots() {
        val repoRoot = resolveRepoRoot()
        val readmeFile = File(repoRoot, "README.md")
        assertTrue("Expected root README.md to exist", readmeFile.isFile)

        val readmeText = readmeFile.readText()
        val screenshotPaths = README_SCREENSHOT_REGEX.findAll(readmeText)
            .map { match -> match.value }
            .distinct()
            .toList()
        assertTrue(
            "Expected at least $MIN_README_SCREENSHOTS screenshots in README.md, found ${screenshotPaths.size}",
            screenshotPaths.size >= MIN_README_SCREENSHOTS,
        )
        screenshotPaths.forEach { relativePath ->
            assertValidPngFile(File(repoRoot, relativePath), relativePath)
        }
    }

    /**
     * Asserts that [pngFile] exists, is non-empty, and begins with the 8-byte PNG signature.
     *
     * @param pngFile Resolved filesystem path of the referenced screenshot.
     * @param relativePath Repo-relative path used in failure messages.
     */
    private fun assertValidPngFile(
        pngFile: File,
        relativePath: String,
    ) {
        assertTrue("Missing screenshot referenced by README.md: $relativePath", pngFile.isFile)
        val header = pngFile.inputStream().use { stream -> stream.readNBytes(PNG_SIGNATURE.size) }
        assertTrue(
            "Expected valid PNG header for $relativePath",
            header.contentEquals(PNG_SIGNATURE),
        )
    }

    /**
     * Extracts a balanced `{ ... }` block beginning at [marker] from Gradle script text.
     *
     * @param sourceText Full script contents to search.
     * @param marker Opening block token such as `"release {"`.
     */
    private fun extractBraceBlock(
        sourceText: String,
        marker: String,
    ): String {
        val startIndex = sourceText.indexOf(marker)
        assertTrue("Expected block marker '$marker'", startIndex >= 0)
        var depth = 0
        var endIndex = startIndex
        for (idx in startIndex until sourceText.length) {
            when (sourceText[idx]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        endIndex = idx + 1
                        break
                    }
                }
            }
        }
        return sourceText.substring(startIndex, endIndex)
    }

    /**
     * Resolves the canonical root repository directory whether Gradle executes tests from `:app` or root.
     */
    private fun resolveRepoRoot(): File {
        val startDir = File(System.getProperty("user.dir") ?: ".").canonicalFile
        return generateSequence(startDir) { dir -> dir.parentFile }
            .firstOrNull { dir -> File(dir, "settings.gradle.kts").isFile }
            ?: startDir
    }

    /**
     * Collects tracked-style source, manifest, Gradle, workflow, `:wear`, and doc files while
     * skipping build outputs and gitignored `local.properties`.
     *
     * @param repoRoot Root project directory.
     */
    private fun collectSourceAndConfigFiles(repoRoot: File): List<File> {
        val scanRoots = listOf(
            File(repoRoot, "app/src"),
            File(repoRoot, "wear/src"),
            File(repoRoot, ".github/workflows"),
            File(repoRoot, "docs"),
            File(repoRoot, "app/build.gradle.kts"),
            File(repoRoot, "wear/build.gradle.kts"),
            File(repoRoot, "build.gradle.kts"),
            File(repoRoot, "settings.gradle.kts"),
            File(repoRoot, "gradle.properties"),
            File(repoRoot, "AGENTS.md"),
            File(repoRoot, "README.md"),
        )
        return scanRoots
            .filter(File::exists)
            .flatMap { entry ->
                if (entry.isFile) {
                    listOf(entry)
                } else {
                    entry.walkTopDown()
                        .filter { f -> f.isFile && f.extension in SCANNED_EXTENSIONS }
                        .toList()
                }
            }
    }

    /**
     * File extensions, PNG signature bytes, and documentation screenshot constants for [ZeroGitSecretPolicyTest].
     */
    companion object {
        private val SCANNED_EXTENSIONS: Set<String> = setOf("kt", "kts", "xml", "md", "properties", "toml", "yml", "yaml")
        private val README_SCREENSHOT_REGEX: Regex = Regex("docs/screenshots/[A-Za-z0-9._-]+\\.png")
        private val PNG_SIGNATURE: ByteArray = byteArrayOf(
            0x89.toByte(),
            0x50,
            0x4E,
            0x47,
            0x0D,
            0x0A,
            0x1A,
            0x0A,
        )
        private const val MIN_README_SCREENSHOTS: Int = 3
    }
}

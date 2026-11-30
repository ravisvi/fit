package com.ravi.fit.security

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Automated guardrail test suite verifying Zero-Git API Key Security and Zero Audio Focus policies
 * across the repository source tree.
 */
class ZeroGitSecretPolicyTest {

    /**
     * Verifies `.gitignore` excludes `local.properties` and `.env*`, and scans tracked source,
     * Gradle, manifest, and documentation files to ensure zero Google API keys (`AIza...`) exist.
     */
    @Test
    fun repositoryFiles_neverContainHardcodedGoogleApiKeys_andGitignoreProtectsLocalProperties() {
        val repoRoot = resolveRepoRoot()
        val gitignoreText = File(repoRoot, ".gitignore").readText()
        assertTrue(".gitignore must exclude local.properties", gitignoreText.contains("local.properties"))
        assertTrue(".gitignore must exclude .env", gitignoreText.contains(".env"))

        val apiKeyRegex = Regex(
            "(AIza[0-9A-Za-z_\\-]{20,}|AQ\\.[0-9A-Za-z_\\-]{20,}|ghp_[0-9A-Za-z_]{20,}|github_pat_[0-9A-Za-z_]{20,}|gho_[0-9A-Za-z_]{20,})",
        )
        val filesToScan = collectSourceAndConfigFiles(repoRoot)
        assertTrue("Expected non-empty source scan", filesToScan.isNotEmpty())

        val violations = filesToScan.mapNotNull { file ->
            val content = file.readText()
            if (apiKeyRegex.containsMatchIn(content)) file.relativeTo(repoRoot).path else null
        }
        assertTrue("Hardcoded Google API key detected in: $violations", violations.isEmpty())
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
     * Resolves the canonical root repository directory whether Gradle executes tests from `:app` or root.
     */
    private fun resolveRepoRoot(): File {
        val startDir = File(System.getProperty("user.dir") ?: ".").canonicalFile
        return generateSequence(startDir) { dir -> dir.parentFile }
            .firstOrNull { dir -> File(dir, "settings.gradle.kts").isFile }
            ?: startDir
    }

    /**
     * Collects tracked-style source, manifest, Gradle, and doc files while skipping build outputs
     * and gitignored `local.properties`.
     *
     * @param repoRoot Root project directory.
     */
    private fun collectSourceAndConfigFiles(repoRoot: File): List<File> {
        val scanRoots = listOf(
            File(repoRoot, "app/src"),
            File(repoRoot, "docs"),
            File(repoRoot, "app/build.gradle.kts"),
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
        private val SCANNED_EXTENSIONS: Set<String> = setOf("kt", "kts", "xml", "md", "properties", "toml")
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

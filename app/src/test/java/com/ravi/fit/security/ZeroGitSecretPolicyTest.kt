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

        val apiKeyRegex = Regex("(AIza[0-9A-Za-z_\\-]{20,}|AQ\\.[0-9A-Za-z_\\-]{20,})")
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
            "MediaPlayer",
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
     * File extensions inspected by the Zero-Git secret scanner.
     */
    companion object {
        private val SCANNED_EXTENSIONS: Set<String> = setOf("kt", "kts", "xml", "md", "properties", "toml")
    }
}

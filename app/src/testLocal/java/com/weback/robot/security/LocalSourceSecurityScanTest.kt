package com.weback.robot.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import javax.xml.parsers.DocumentBuilderFactory

class LocalSourceSecurityScanTest {

    private fun resolveAppRoot(): File {
        val candidates = listOf(File(".").canonicalFile, File("app").canonicalFile)
        return candidates.firstOrNull { dir ->
            File(dir, "src/main/java").isDirectory && File(dir, "src/local/AndroidManifest.xml").isFile
        } ?: error("Cannot locate app module root from ${File(".").canonicalPath}")
    }

    internal fun scanKotlinTreesForViolations(
        mainDir: File,
        localDir: File,
        appRoot: File = mainDir.parentFile!!.parentFile!!
    ): List<String> {
        val alwaysForbiddenTokens = listOf(
            "setDefaultSSLSocketFactory",
            "SSLContext.setDefault",
            "EncryptedSharedPreferences",
            "MasterKey",
            "FirebaseAnalytics",
            "com.yugong",
            "com.tutk",
            "com.weback.cleaner",
            "libIOTCAPIs",
            "libAVAPIs",
            "libtutk_ffmpeg",
            "X509TrustManager",
            "HostnameVerifier",
            "SecretKeySpec",
            "getSharedPreferences",
            "DefaultAppContainer",
            "DefaultPilotContainer",
            "PilotCapabilityBridgeImpl",
            "PilotUiWorkflow",
            "com.weback.robot.app.pilot",
            "com.weback.robot.app.session",
            "com.weback.robot.protocol.auth",
            "com.weback.robot.protocol.inventory",
            "com.weback.robot.protocol.pilot",
            "com.weback.robot.protocol.ws",
            "com.weback.robot.ui.pilot",
            "AuthorizedPilotEndpointTrustPolicy",
            "KeystoreAeadTokenStore",
            "TokenStore",
            "java.net.ServerSocket",
            "java.net.DatagramSocket",
            "java.net.MulticastSocket",
            "java.net.HttpURLConnection",
            "java.net.URLConnection",
            "okhttp3",
            "InetAddress.getByName",
            "InetAddress.getAllByName",
            "getOutputStream",
            "Socket()"
        )

        val mainOnlyForbiddenTokens = listOf(
            "ReceiveOnlyTcpSource",
            "LocalLanTrustPolicy",
            "LocalDiagnosticSanitizer",
            "java.net.Socket",
            "java.net.InetAddress"
        )

        val localAllowlistByToken = mapOf(
            "ReceiveOnlyTcpSource" to setOf(
                "src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt",
                "src/local/java/com/weback/robot/core/VariantAppContainerFactory.kt"
            ),
            "LocalLanTrustPolicy" to setOf(
                "src/local/java/com/weback/robot/security/LocalLanTrustPolicy.kt",
                "src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt",
                "src/local/java/com/weback/robot/core/VariantAppContainerFactory.kt"
            ),
            "LocalDiagnosticSanitizer" to setOf(
                "src/local/java/com/weback/robot/security/LocalDiagnosticSanitizer.kt",
                "src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt",
                "src/local/java/com/weback/robot/core/VariantAppContainerFactory.kt"
            ),
            "java.net.Socket" to setOf(
                "src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt"
            ),
            "java.net.InetAddress" to setOf(
                "src/local/java/com/weback/robot/security/LocalLanTrustPolicy.kt"
            )
        )

        val violations = mutableListOf<String>()

        fun lineContainsToken(line: String, token: String): Boolean = when (token) {
            "java.net.Socket" -> Regex("""\bjava\.net\.Socket\b""").containsMatchIn(line)
            "java.net.InetAddress" -> Regex("""\bjava\.net\.InetAddress\b""").containsMatchIn(line)
            else -> line.contains(token)
        }

        fun scanFile(file: File, isMain: Boolean) {
            val relPath = file.relativeTo(appRoot).path.replace('\\', '/')
            var inBlockComment = false
            file.readLines().forEachIndexed { idx, rawLine ->
                val trimmed = rawLine.trim()
                if (inBlockComment) {
                    if (trimmed.contains("*/")) {
                        inBlockComment = false
                    }
                    return@forEachIndexed
                }
                if (trimmed.startsWith("/*")) {
                    if (!trimmed.contains("*/")) {
                        inBlockComment = true
                    }
                    return@forEachIndexed
                }
                if (trimmed.startsWith("//") || trimmed.startsWith("*")) {
                    return@forEachIndexed
                }
                alwaysForbiddenTokens.forEach { token ->
                    if (lineContainsToken(trimmed, token)) {
                        violations.add("$relPath:${idx + 1}: $token")
                    }
                }
                if (isMain) {
                    mainOnlyForbiddenTokens.forEach { token ->
                        if (lineContainsToken(trimmed, token)) {
                            violations.add("$relPath:${idx + 1}: $token")
                        }
                    }
                } else {
                    localAllowlistByToken.forEach { (token, allowedFiles) ->
                        if (lineContainsToken(trimmed, token) && relPath !in allowedFiles) {
                            violations.add("$relPath:${idx + 1}: unallowlisted $token")
                        }
                    }
                }
            }
        }

        mainDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { scanFile(it, isMain = true) }
        localDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { scanFile(it, isMain = false) }
        return violations
    }

    @Test
    fun testMainAndLocalSourcesEnforceSecurityPrivacyAndCloudIsolation() {
        val appRoot = resolveAppRoot()
        val mainDir = File(appRoot, "src/main/java")
        val localDir = File(appRoot, "src/local/java")
        assertTrue(mainDir.isDirectory)
        assertTrue(localDir.isDirectory)

        val violations = scanKotlinTreesForViolations(mainDir, localDir, appRoot)
        assertTrue("Prohibited tokens or unallowlisted networking found in main/local sources: $violations", violations.isEmpty())

        // Verify receive-only and no-DNS invariants on the allowlisted live-LAN files
        val tcpSourceFile = File(appRoot, "src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt")
        assertTrue("ReceiveOnlyTcpSource.kt must exist in src/local/", tcpSourceFile.isFile)
        val tcpText = tcpSourceFile.readText()
        assertTrue("ReceiveOnlyTcpSource must use Socket(Proxy.NO_PROXY)", tcpText.contains("Socket(Proxy.NO_PROXY)"))
        assertFalse("ReceiveOnlyTcpSource must never mention allowLoopback", tcpText.contains("allowLoopback"))

        val policyFile = File(appRoot, "src/local/java/com/weback/robot/security/LocalLanTrustPolicy.kt")
        assertTrue("LocalLanTrustPolicy.kt must exist in src/local/", policyFile.isFile)
        val policyText = policyFile.readText()
        assertTrue("LocalLanTrustPolicy must construct raw InetAddress.getByAddress", policyText.contains("InetAddress.getByAddress"))
        assertFalse("LocalLanTrustPolicy must never include allowLoopback bypass", policyText.contains("allowLoopback"))

        // Verify AndroidManifest boundaries directly
        val docFactory = DocumentBuilderFactory.newInstance()
        val mainManifest = docFactory.newDocumentBuilder().parse(File(appRoot, "src/main/AndroidManifest.xml"))
        assertEquals(0, mainManifest.getElementsByTagName("uses-permission").length)
        val appElems = mainManifest.getElementsByTagName("application")
        assertEquals(1, appElems.length)
        val appAttrs = appElems.item(0).attributes
        assertEquals("false", appAttrs.getNamedItem("android:usesCleartextTraffic")?.nodeValue)
        assertEquals("false", appAttrs.getNamedItem("android:allowBackup")?.nodeValue)

        val localManifest = docFactory.newDocumentBuilder().parse(File(appRoot, "src/local/AndroidManifest.xml"))
        val localPerms = localManifest.getElementsByTagName("uses-permission")
        assertEquals(1, localPerms.length)
        assertEquals(
            "android.permission.INTERNET",
            localPerms.item(0).attributes.getNamedItem("android:name")?.nodeValue
        )

        // Verify Gradle build script isolates cloudPilot/testCloudPilot exclusively to debug and pilot
        // and does not leak src/local into debug/pilot/release
        val gradleText = File(appRoot, "build.gradle.kts").readText()
        assertFalse("app/build.gradle.kts must not use destructive setSrcDirs", gradleText.contains("setSrcDirs"))
        assertTrue(gradleText.contains("testBuildType = \"pilot\""))
        assertFalse(gradleText.contains("getByName(\"local\").java.srcDir(\"src/cloudPilot"))
        assertFalse(gradleText.contains("getByName(\"testLocal\").java.srcDir(\"src/testCloudPilot"))
        assertFalse(gradleText.contains("getByName(\"debug\").java.srcDir(\"src/local"))
        assertFalse(gradleText.contains("getByName(\"pilot\").java.srcDir(\"src/local"))
        assertFalse(gradleText.contains("getByName(\"release\").java.srcDir(\"src/local"))
    }

    @Test
    fun negativeControlsCatchSocketInMainOutputStreamInLocalAndDnsLookup() {
        val tempRoot = Files.createTempDirectory("local_security_scan_neg_").toFile()
        try {
            val mainDir = File(tempRoot, "src/main/java/com/weback/robot").apply { mkdirs() }
            val localDir = File(tempRoot, "src/local/java/com/weback/robot/protocol/local").apply { mkdirs() }
            val localCoreDir = File(tempRoot, "src/local/java/com/weback/robot/core").apply { mkdirs() }
            val localSecDir = File(tempRoot, "src/local/java/com/weback/robot/security").apply { mkdirs() }

            // 1. Socket leaked into src/main/java
            File(mainDir, "Leak.kt").writeText("import java.net.Socket\nclass Leak\n")
            // 2. OutputStream & ServerSocket inside ReceiveOnlyTcpSource.kt
            File(localDir, "ReceiveOnlyTcpSource.kt").writeText(
                "import java.net.ServerSocket\nfun bad(s: java.net.Socket) { s.getOutputStream() }\n"
            )
            // 3. InetAddress.getByName inside LocalLanTrustPolicy.kt
            File(localSecDir, "LocalLanTrustPolicy.kt").writeText(
                "val a = java.net.InetAddress.getByName(\"robot.local\")\n"
            )
            // 4. java.net.Socket outside allowlist (in VariantAppContainerFactory.kt)
            File(localCoreDir, "VariantAppContainerFactory.kt").writeText(
                "import java.net.Socket\nobject VariantAppContainerFactory\n"
            )

            val violations = scanKotlinTreesForViolations(
                mainDir = File(tempRoot, "src/main/java"),
                localDir = File(tempRoot, "src/local/java"),
                appRoot = tempRoot
            )
            assertTrue("Must detect java.net.Socket in main", violations.any { it.contains("Leak.kt") && it.contains("java.net.Socket") })
            assertTrue("Must detect ServerSocket in local", violations.any { it.contains("ReceiveOnlyTcpSource.kt") && it.contains("ServerSocket") })
            assertTrue("Must detect getOutputStream in local", violations.any { it.contains("ReceiveOnlyTcpSource.kt") && it.contains("getOutputStream") })
            assertTrue("Must detect InetAddress.getByName in policy", violations.any { it.contains("LocalLanTrustPolicy.kt") && it.contains("InetAddress.getByName") })
            assertTrue("Must detect unallowlisted Socket in VariantAppContainerFactory", violations.any { it.contains("VariantAppContainerFactory.kt") && it.contains("java.net.Socket") })
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}

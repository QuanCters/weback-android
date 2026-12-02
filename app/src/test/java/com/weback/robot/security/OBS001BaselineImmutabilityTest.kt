package com.weback.robot.security

import java.io.File
import java.security.MessageDigest
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test

/** The signed pack audits the OBS slice independently of earlier and later approved work. */
internal object ObsSlice {
    const val canonical = "68d2aea811b554a3a9dff4f9b02fe88394fd4c80"
    const val start = "8cbb918fb574cdd4d776bacde550892a97abb4c0"
    val root = generateSequence(File(".").canonicalFile) { it.parentFile }
        .first { it.resolve("specs/product/approval-register.md").isFile }

    fun git(vararg args: String): ByteArray {
        val process = ProcessBuilder(listOf("git", "-C", root.path) + args)
            .redirectError(ProcessBuilder.Redirect.INHERIT).start()
        val bytes = process.inputStream.use { it.readBytes() }
        check(process.waitFor() == 0) { "git failed: ${args.joinToString(" ")}" }
        return bytes
    }

    fun blob(revision: String, path: String) = git("show", "$revision:$path")

    // A feature worktree audits itself. After landing, the first-parent integration merge
    // records the complete feature tip independently of any mutable tracker field.
    fun landingParent(featureStart: String, tip: String): String? {
        val firstParent = git("rev-list", "--first-parent", tip).decodeToString().lineSequence().toSet()
        if (featureStart in firstParent) return null
        val landing = git("rev-list", "--reverse", "--merges", "--ancestry-path",
            "$featureStart..$tip").decodeToString().lineSequence().first { it.isNotBlank() && it in firstParent }
        val parents = git("show", "-s", "--format=%P", landing).decodeToString().trim().split(' ')
        require(parents.size == 2) { "Expected the OBS integration merge at $landing" }
        git("merge-base", "--is-ancestor", featureStart, parents[1])
        return parents[1]
    }

    val reviewedHead: String? by lazy { landingParent(start, "HEAD") }

    fun candidate(path: String) = reviewedHead?.let { blob(it, path) } ?: root.resolve(path).readBytes()
}

class OBS001BaselineImmutabilityTest {
    private val pins = mapOf(
        "app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt" to
            "9c49f2c7f9b94e25557fdc7c26c6b23d01e28cab404e722dc491e4ca430a2fba",
        "app/src/local/java/com/weback/robot/security/LocalDiagnosticSanitizer.kt" to
            "2abf598ccaae6963333198487ee40c1782fe9195aacc6e2ce02c1b71e1f53a30",
        "app/src/local/java/com/weback/robot/security/LocalLanTrustPolicy.kt" to
            "354ddea7202a5ebea3c41171d5ac7c20c36d3e63828aeaa86ea7fa9714e04a3f",
        "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt" to
            "9addde184ae3942b679c9ba2c4784fe24a9fe9fb1ac666e9f77c542f839405d6",
        "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt" to
            "2f1734d6c1fcf49815c84ce1f975ba5574457092b212c9b6e721b0b55f2a8303",
        "app/src/main/java/com/weback/robot/domain/map/LocalCodecError.kt" to
            "29bdf1469468d7dcf05b431d25a01aa4fd98bdf4e583446164fe96a6426538b3",
        "app/src/main/java/com/weback/robot/protocol/local/SyntheticReplayTelemetrySource.kt" to
            "bfbeccccb6baae6359cd2c8d6520676d5336339738ec247c11aab77ef8875559",
        "app/src/main/AndroidManifest.xml" to
            "300535795bb52a5b61c68042a1ae10ce518908c1eaffedcfde55a4d6056c6113",
        "app/src/local/AndroidManifest.xml" to
            "a07410ae4ebcd49c0ffb77277d6ffcbff0c4182f7b2d7a25d72330a49d972e97",
        "app/src/main/res/xml/network_security_config.xml" to
            "dea35ebed76536c24c13f74036f02dc874f944147cb3a49c2ad0550f71e3e0c7",
        "app/src/testLocal/java/com/weback/robot/security/LocalPrivacyRedactionTest.kt" to
            "6207e01904b285fbbb9d8388fccba7002aaada3a3ac51b3a1d5e552d3fe53bd8",
        "app/src/test/java/com/weback/robot/app/local/LocalDiagnosticLoggerTest.kt" to
            "8a287c2cfe05240db61b60c9e81a988840272872d967d266864b93735efe1cb3",
        "app/src/main/java/com/weback/robot/security/SecretRedactor.kt" to
            "5958edb48b911bc738b916d8e1f466fc85779e0f53b513cc2ac059493ac35fb3",
        "app/src/test/java/com/weback/robot/security/SecretRedactorTest.kt" to
            "c1d8adb2ca073117a603e97a1d8175fc7b85b15148d62d9061abf13407b3c113",
        "app/src/test/java/com/weback/robot/app/local/LocalMapRepositoryTest.kt" to
            "9b95aa01cc316037ddced9b4133758cb5a217444079308cf88ebca639066c568",
        "app/src/testLocal/java/com/weback/robot/app/local/LocalTimeoutAndEofTest.kt" to
            "b279d0207fcf010c8c3af72c5ba844aaa2691808ca26128a48189d5ec6ba236b",
        "app/src/testLocal/java/com/weback/robot/app/local/LocalLifecycleTeardownTest.kt" to
            "b449a08981a3365b6fbe1b0c9fda91086870cd3dae6ecbf8f7d79c9df3a09770",
        "app/src/testLocal/java/com/weback/robot/app/local/LocalBackpressureBoundsTest.kt" to
            "7f12521fc3a9c074cea3cf23bf5f501ee418dbdfdb8cfb9442ad9f6d52e5d8a7",
        "app/src/testLocal/java/com/weback/robot/protocol/local/ReceiveOnlyTcpBoundaryTest.kt" to
            "34ec4a7ac96b2ca9044f7fb3512eb790d32345f10cc2d271e156afc9e8d43e7e",
        "app/src/testLocal/java/com/weback/robot/security/LocalLanTrustPolicyTest.kt" to
            "db1022d986b7bf708265c9dcd0ecbadf7d50eb5f682e12dad6d68dc8ee3da45d",
        "app/src/testLocal/java/com/weback/robot/security/LocalSourceSecurityScanTest.kt" to
            "10c33beaee6ef40035f877db4a15c3d15ef8efcb1a5a25a691f595bdb4913633",
        "app/src/testLocal/java/com/weback/robot/core/LocalBuildSeparationTest.kt" to
            "1d11962be2d620306f99c877585d73bed19747180df957514f073f9445d707a2",
        "app/src/main/java/com/weback/robot/protocol/local/LocalTelemetryStreamSource.kt" to
            "50178556bf846f8c0428b786f0dda7b651490cb92ec030b786ac8c39328eb48f",
        "app/src/pilot/AndroidManifest.xml" to
            "b7d9c6945b3a0eb539157ad0a601fbe2b4e309665b77ed34c0c7e16dc9d2439f",
        "app/src/main/res/xml/data_extraction_rules.xml" to
            "9ccf53e8c648736adbf95a27d70ace297c7e3b56d6e48e878194f98c51b36b21",
        "app/src/main/java/com/weback/robot/domain/map/RasterSnapshot.kt" to
            "fd654905f07230ba673bc1b036bd3882687bf1676c5b3b654114770105f2e0b9",
        "app/src/main/java/com/weback/robot/domain/map/RawHoslamFrame.kt" to
            "ea2e98da5661f0659fc4d4db80740bc9ad6299868feb08f06d334b2bb2a0b6ac",
        "app/src/main/java/com/weback/robot/domain/map/HoslamFrame.kt" to
            "a018d0d364dbe67a00d79e9c1fc663f0c938ac9ffa9d8059e2ce37ef4e7d536b",
        "app/src/main/java/com/weback/robot/domain/map/HoslamFrameKind.kt" to
            "c58f8b7c0df85f7b3e0068848104c03b999a7f7dbf06049df7d29ccbe5500a75",
        "app/src/main/java/com/weback/robot/ui/map/MapCanvas.kt" to
            "0f6e7f4f819935260d9266735c2e4e83362402ceadbfddae51a2cd8c9893ee63",
        "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamByteUtils.kt" to
            "9700a3dd1d0dbdf30b6802f4b6c78ed32a3af6924e5f86dba6c6df24cbc27180",
        "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFeedResult.kt" to
            "20145fafc31672d78a76451c6e51682a1f3217b6c0ae895e45b4e1057b8b1037",
        "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamDecodeResult.kt" to
            "2be24aa14b22fccbd252a6ba7b3dc8fd1db44b16a13da148acfb50c8324ed2ef",
        "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFinishResult.kt" to
            "aae01c5866a80a8827d44fc5aaa23c775bf5575045fdf34f3308d11b9dcdb21b",
        "app/src/main/java/com/weback/robot/app/local/LocalMapModels.kt" to
            "b6d805e7c8dfb6ffef4cb5f25ac942865aac15bef25159c1ef69c9b0417d5494",
        "app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt" to
            "70de59080d4420e963511ea5bf36c0ee4c4f7bcd4dd3d0aee970687cd3996c98",
        "app/src/main/java/com/weback/robot/ui/map/MapScreen.kt" to
            "d486a46e48c1478d4ab0a681331c34ccd03b8e819b6e1f1cf97f0ef1e5df2ae9",
        "app/src/main/java/com/weback/robot/MainActivity.kt" to
            "192d1af2a082a5b151280e0616c71b7e2e9eb52636a6d42ea99d849519bdda96",
    )

    private fun digest(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test fun landingUsesTheDeliveredTipEvenWhenEarlierFeatureCommitsAreAncestors() {
        val replayStart = ObsSlice.git("rev-parse", "e5329b7").decodeToString().trim()
        val replayTip = ObsSlice.git("rev-parse", "d99de5f").decodeToString().trim()
        assertEquals(null, ObsSlice.landingParent(replayStart, replayTip))
        assertEquals(replayTip, ObsSlice.landingParent(replayStart, "defdb66"))
    }

    @Test fun allOriginalPinsMatchTheCanonicalGitObjects() {
        assertEquals(38, pins.size)
        for ((path, expected) in pins) {
            assertEquals(path, expected, digest(ObsSlice.blob(ObsSlice.canonical, path)))
        }
    }

    private fun assertFrozen(paths: Collection<String>) {
        require(paths.isNotEmpty())
        for (path in paths) {
            // A reviewed predecessor added sixteen variant-boundary assertions at 590dd84.
            val expected = if (path.endsWith("/LocalBuildSeparationTest.kt")) {
                digest(ObsSlice.blob("590dd84", path))
            } else {
                pins.getValue(path)
            }
            assertEquals(path, expected, digest(ObsSlice.candidate(path)))
        }
    }

    @Test fun localTransportAndTrustPolicyStayFrozen() =
        assertFrozen(pins.keys.filter { it.startsWith("app/src/local/java/") })

    @Test fun codecDomainAndReplaySourceStayFrozen() =
        assertFrozen(pins.keys.filter { "/protocol/local/" in it || "/domain/map/" in it })

    @Test fun privacyAndRegressionOraclesStayFrozen() =
        assertFrozen(pins.keys.filter { it.startsWith("app/src/test") || it.endsWith("/SecretRedactor.kt") })

    @Test fun inspectorDoesNotChangeRasterCache() =
        assertFrozen(pins.keys.filter { it.endsWith("/MapCanvas.kt") })

    @Test fun manifestsAndSecurityResourcesKeepTheirOriginalPermissionSurface() {
        assertFrozen(pins.keys.filter { it.endsWith(".xml") })
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val manifest = ObsSlice.candidate("app/src/local/AndroidManifest.xml").inputStream().use {
            factory.newDocumentBuilder().parse(it)
        }
        val permissions = manifest.getElementsByTagName("uses-permission")
        assertEquals(1, permissions.length)
        assertEquals("android.permission.INTERNET", permissions.item(0).attributes
            .getNamedItemNS("http://schemas.android.com/apk/res/android", "name").nodeValue)
    }
}

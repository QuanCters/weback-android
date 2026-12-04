package com.weback.robot.security

import java.io.InputStream
import java.nio.charset.StandardCharsets.US_ASCII
import java.security.MessageDigest
import java.util.Base64

/** Authenticated historical data only. No processes, private Git database, threads or native bridge. */
internal class HistoricalSliceWitness private constructor(private val objects: Map<String, Obj>) {
    private data class Obj(val kind: String, val bytes: ByteArray)
    data class Entry(val mode: String, val oid: String)

    fun resolve(revision: String): String {
        require(Regex("[0-9a-f]{7,40}").matches(revision)) { "Historical revision must be an object identity" }
        return objects.keys.filter { it.startsWith(revision) }.single().also { require(objects.getValue(it).kind == "commit") }
    }
    private fun obj(oid: String, kind: String): ByteArray = objects.getValue(oid).also {
        require(it.kind == kind) { "Historical object type mismatch" }
    }.bytes
    fun parents(revision: String): List<String> = obj(resolve(revision), "commit").toString(US_ASCII)
        .substringBefore("\n\n").lineSequence().filter { it.startsWith("parent ") }.map { it.removePrefix("parent ") }.toList()
    fun tree(revision: String): String = obj(resolve(revision), "commit").toString(US_ASCII).lineSequence().first()
        .also { require(it.startsWith("tree ")) }.removePrefix("tree ")
    private fun entries(oid: String): Map<String, Entry> {
        val bytes = obj(oid, "tree"); val answer = linkedMapOf<String, Entry>(); var at = 0
        while (at < bytes.size) {
            val space = bytes.indexOfFrom(32, at); val zero = bytes.indexOfFrom(0, space + 1)
            require(space > at && zero > space && zero + 21 <= bytes.size)
            val mode = bytes.copyOfRange(at, space).toString(US_ASCII)
            val name = bytes.copyOfRange(space + 1, zero).toString(Charsets.UTF_8)
            require(mode in setOf("40000", "100644", "100755") && name.isNotEmpty() && name !in setOf(".", "..") && '/' !in name)
            require(answer.put(name, Entry(mode, hex(bytes.copyOfRange(zero + 1, zero + 21)))) == null)
            at = zero + 21
        }
        return answer
    }
    private fun ByteArray.indexOfFrom(value: Int, start: Int): Int = (start until size)
        .firstOrNull { this[it].toInt() == value } ?: -1
    fun inventory(revision: String): Map<String, Entry> {
        val result = linkedMapOf<String, Entry>()
        fun visit(oid: String, prefix: String, depth: Int) {
            require(depth < 64)
            for ((name, item) in entries(oid)) {
                val path = prefix + name
                if (item.mode == "40000") visit(item.oid, "$path/", depth + 1) else result[path] = item
            }
        }
        visit(tree(revision), "", 0); return result
    }
    fun blob(revision: String, path: String): ByteArray {
        require(!path.startsWith('/') && path.split('/').all { it.isNotEmpty() && it !in setOf(".", "..") })
        return obj(inventory(revision).getValue(path).oid, "blob").copyOf()
    }
    fun firstParents(revision: String): List<String> {
        val result = mutableListOf<String>(); var current: String? = resolve(revision)
        while (current != null && current in objects) {
            require(current !in result); result += current
            current = parents(current).firstOrNull()
        }
        return result
    }
    fun ancestor(start: String, tip: String): Boolean {
        val wanted = resolve(start); val seen = mutableSetOf<String>(); val todo = ArrayDeque<String>(); todo.add(resolve(tip))
        while (todo.isNotEmpty()) {
            val current = todo.removeFirst(); if (current == wanted) return true
            if (current in objects && seen.add(current)) todo.addAll(parents(current))
        }
        return false
    }
    fun changedPaths(base: String, tip: String): Set<String> {
        val before = inventory(base); val after = inventory(tip)
        return (before.keys + after.keys).filter { before[it] != after[it] }.toSortedSet()
    }
    /** A line LCS yields only added/deleted lines; expected assertions remain literal in the caller. */
    fun diff(base: String, tip: String, path: String): String {
        val before = blob(base, path).toString(Charsets.UTF_8).split('\n')
        val after = blob(tip, path).toString(Charsets.UTF_8).split('\n')
        require(before.size.toLong() * after.size <= 4_000_000)
        val lengths = Array(before.size + 1) { IntArray(after.size + 1) }
        for (i in before.indices.reversed()) for (j in after.indices.reversed())
            lengths[i][j] = if (before[i] == after[j]) lengths[i + 1][j + 1] + 1 else maxOf(lengths[i + 1][j], lengths[i][j + 1])
        var i = 0; var j = 0; val lines = mutableListOf<String>()
        while (i < before.size || j < after.size) {
            when {
                i < before.size && j < after.size && before[i] == after[j] -> { i++; j++ }
                j < after.size && (i == before.size || lengths[i][j + 1] > lengths[i + 1][j]) -> lines += "+" + after[j++]
                else -> lines += "-" + before[i++]
            }
        }
        return lines.joinToString("\n")
    }
    /** Historical operations only. null means the caller's existing current-checkout Git operation. */
    fun text(args: List<String>): String? {
        if (args.size == 4 && args.take(3) == listOf("ls-tree", "-rz", "--name-only")) {
            val paths = inventory(args[3]).keys
            return paths.joinToString("\u0000", postfix = if (paths.isEmpty()) "" else "\u0000")
        }
        if (args.size == 6 && args.take(4) == listOf("diff", "--no-renames", "--name-only", "-z")) {
            val paths = changedPaths(args[4], args[5])
            return paths.joinToString("\u0000", postfix = if (paths.isEmpty()) "" else "\u0000")
        }
        if (args.firstOrNull() == "show" && args.size == 2 && ':' in args[1] && !args[1].startsWith("HEAD:"))
            return blob(args[1].substringBefore(':'), args[1].substringAfter(':')).toString(Charsets.UTF_8)
        if (args.firstOrNull() == "rev-parse" && Regex("[0-9a-f]{7,40}(?:\\^\\{commit})?").matches(args.last()))
            return resolve(args.last().removeSuffix("^{commit}"))
        if (args.take(2) == listOf("cat-file", "blob")) return obj(args.last(), "blob").toString(Charsets.UTF_8)
        if (args.firstOrNull() == "diff") {
            val range = args.first { ".." in it }.split(".."); require(range.size == 2)
            return if ("--name-only" in args) changedPaths(range[0], range[1]).joinToString("\n")
            else diff(range[0], range[1], args.last().removePrefix(":(top,literal)"))
        }
        return null
    }
    fun validateCurrentModels(source: String) {
        for ((name, dimension) in listOf("lastFrameWidth" to "width", "lastFrameHeight" to "height")) {
            val expected = "val $name: Int?\n        get() = currentSnapshot?.$dimension"
            require(source.windowed(expected.length).count { it == expected } == 1) { "Changed dimension getter $name" }
            require(Regex("val\\s+$name\\b").findAll(source).count() == 1)
        }
    }
    fun validateCurrentStop(source: String) {
        val expected = ".onNodeWithTag(\"btn_live_stop\").assertIsDisplayed().assertIsEnabled().performClick()"
        require(source.windowed(expected.length).count { it == expected } == 1) { "Missing or duplicated approved Stop interaction" }
    }
    fun validateCurrentFile(path: String, actual: ByteArray) {
        require(actual.contentEquals(blob(INCIDENT, path))) { "Current invariant changed: $path" }
    }
    fun validateHistoricalPaths(actual: Set<String>, allowed: Set<String>) {
        require(actual == allowed) { "Unapproved historical feature path" }
    }
    companion object {
        const val OBS_START = "8cbb918fb574cdd4d776bacde550892a97abb4c0"
        const val OBS_TIP = "a02bd9ecbc91200d602a2754d0ec4a416aa1e5a0"
        const val UX_BASE = "4ce01135b365fc10005f5070609a823eb4a6f172"
        const val UX_TIP = "eae82748e6b38ed5aa18b4b48a580d6273857115"
        const val INCIDENT = "d36d21f9d703a421746ae43707e79d5675667d35"
        const val RESOURCE_SHA256 = "25f01e35d5a1280f4c8911196ae9fef992c20ec048b12a9cb20c2c188c9027ff"
        private val roots = mapOf(
            "68d2aea811b554a3a9dff4f9b02fe88394fd4c80" to "cb7dbf916d2cb759f5f39b977852264ae6489d9b",
            OBS_START to "12accf238298f39a052d411141c095d00a443a0d", OBS_TIP to "18f6a55d81960ceef39f14995627cdbe28bb7225",
            UX_BASE to "27a317e796434026bb362a5d7461b1971c082f81", UX_TIP to "3063876a1f066d3bb9e731e0a616010d481f83c1",
            "590dd84e94b3fec40f2092f64f67a191265c20db" to "405572b8d859bf0f2a0a9175c373f710af35bdb9",
            "e5329b7e1e2d6ab2be781064c229025a269b7bff" to "3a09dd7e4721230e2ffef75e196e6bf24e98719d",
            "d99de5fc25a37d6e463ff3da90d906a755845d25" to "d77c0da3470a87c34ac62f88a03001af4d1e95fb",
            "defdb6665892d5999d867c7353cf2b8de81b5db0" to "fc4c5ffbfa00ac1b79672114b803598fdd27e1fd",
            INCIDENT to "22553854f047430547721947c1665524916b23ea")
        private val requiredBlobs = """0863d47af7f82cc6a8f1e42499b3e2e5b8366889
08fb8abe06851d50eaae3624a8e24d7849cb8429
0f8ab6f8e3c6200c763f12206d1b6ab8af450216
0ff87165f472d143e5faeb6b1e634fbd343c655f
1215341fdf1bfae4b8d9a10fc72d3e9ec2366af6
15214d9d01f0138a714aa9f4d1657094be0c9df5
164b67cfbdb529bbf79f5b7fbe1af02a52e998c3
1751cdc2f7d25358889f0f2f7aa4dc2027c34725
181345b6e7f05d8cefe494efba26dbe8c0399464
19640437693ddafe2f16bc450f2506f9e159e307
1bcc3b722da474fd8280e0b7536589a65cb4b023
1dac3d9750f7ba7d285ed85aef8f973ac00caf2e
1e680d7578e74421ec11b2632b9159bc302add64
208cff73f588707ae070eb53a28e88c19288e1cb
2130cfdd778ee24cf873714e3bf6da791e89bf03
21ba89437543b5f649791384ba7a8d230a6ec918
2680b1f97e13a842c9ad09bfa26d98bfd11819c1
26c03bc48d0d686fed3e6868cc7b6fb212b6a727
2d74b8780fd94efea00a9b8124b562d48593799b
2ff676674c85735077fca4069a366c2d5d9a8956
33bb79f3b88ed420377287d40be107dd49a17155
38709f4429affe7fb18114da6d6d7282c1b33b49
3ef9460749914d91861c8c9cae62bd97c8b8cd63
4220c91ade75bd935faf668df0de213c72a2e228
47150d15ee96658abec155e12f5f07233673675d
48ab7ff72cec7cf29077afe595b36d448f712ca1
4903c592a2c55fcc2607251c1ea4cadd6b9645a6
4a30330299f37933727b75a096f3908406523809
4bc5ee8ef4e93c62b23f64a6aac1ae3ff2f32175
4d685a747a5131a86d59345ab0672fe06cb3a816
4f348fc6bce2c0ab27b9cbb63e9368fe399f85be
55375220534509dcf9cac29f6541d115ece7724a
5d11c209749c35b94aac4bf0bc14b31070c39b7a
5e074f3eb8641fcee8674266612305a2c17fe9bf
5e291c24eeea5444f7dcd04317d68f2b68520ed4
5f32e91aa3ef928856e556b11374faacbd0c9734
6084a8bd1018a51f1737edc309c2312e7b845e62
6115950862363ee36769a4cc0323679f04e62e83
65995941c6b5e7d40761910a7af87ff34f565e65
65a30afe68232a1e32a668e22c51f91cc92f15e3
65ffe3b20d51c7744ebb7f5ce30ff1935dbfc9cb
69ccaf5b7ce1a660a2a9be0d234ef53679b2bf40
6aaea11e1250ce6abe5f58e13e8493f5827dc8a7
6c6fd4b0959330f25807f03ae281b4d892f02eab
6fad51accca35ece627619309b3a709afafaa430
7037feba1becbccbf2f1934b1685262c4f09a3e9
71dc664e655a4aa972b2c944acc79f83189c640c
78962a17b6045ec70120ed2242b23ed22f3608ab
7aabde35bbea79edc7eeb1edc8b2f8bcb9627b45
7d4926dfdfd714fbedf5a82028b09ef59c415ece
7f86eacc254289f03772fe0cc0f6d628a7a102db
8748fcad6a8d230d43d1477a1c2eef12c76a288c
890b9a472e9aab20552f9622ff7ecd414f497fde
8fd5174c2d33f9c5702f97bdb767584c055e0a0e
94c7b2fe5dc4e40afc4aaf98b61d2ebde5a65c53
94f6bb2740bf07689475cd1418296a5d7129d2b4
98c335f2aa0a27d57b538b5ed2a688737c9a3abf
999a0486c84b185c91862a518851830704e27d0a
9b63f6f637b2f565f6048e819190eebd1d0c6066
9d27909ce6993cc8fbc76de6e25a806397dddb00
a577e9ecba254683a0f77f16f987e6ea5787ae85
a70e85d587bbe2e6843c441af317214fc06c872f
a844ac3a292d675c19072c56aba69c0b5d3856c1
a9643d0714d21049396b4e0d002182f3010ce4bd
aa9d6a4e8c24a7d3d0bdabb902d3d3d47375a8d4
ab1d9d344ccc4d18fac17cdd6aa30157ca25e91c
ad89d9e7cffd4873479320a1ae54a31592a6856b
af2865256427a2d545018a0bf38263ef46f8c990
b5dc98c45cd9172b5937e7bc3d25cdf88f976ac2
b6472a203330a262e3c1d3f48ec08c7001807825
b6c2d577b5934bfb72ac82787aa93f019e148dcc
bb80d93e635e5c82935f00b119939b3d7518ff3d
be61def1b62ceb8a407db8062263015938519a94
c03ffc93f61ed160bc867a853ad497eb415bdc3a
c0aea955d0a77bdd224bcbc32629bce3984caee8
c2b0222adaf26a597cabda559e0183ce7f3ae5e2
c2f814a483987f366a61d55571534b193d2916b5
c38262e47f3719d51bea7ca6275b3a85babd9f3d
c605bf6a05ae0314ab9fd497973cc83c5fdd18a0
c9da4bd7230732da17f334f93e3614871bce9b3e
cae2354be501c968268811b986f3b97962ec64e3
cafedbe2866e4326e9507ec9725a56f67876bb16
d061899839571df443040483a98376d2b79b0c05
d9bcac8b9378db51056fe0241e664de6f41616dd
d9d7b877970998c9a1eecf0de2b9ec87ba4bf5ca
db7966f815a3c1ac7652f93b241ac38ad4962c5c
dcf1a4ed06e2a71742b99fa427dcf23a6c6dba72
de3dd0dcc98c203d86b1235f52e1c37545d27f3b
e43ec08d8f8be45b8a21089b6fd91b1e1fa04855
e7621ddcb54b9e66af1db36f5760e917e004ef77
e920a3ce1462475a926b0eb4b07aae9242f20b09
ea9d73cd59212edc1433157bb617c0175f479319
ee0805552ede6597396d1c7d89024e8eb7ff1641
f12bd48e358df893831904964e4489f1e5cd1150
f8083d71fbecab3c1a742a542fb1598b3fd4a231
f81ecdb0a25b07bd834813475014ee98a538b7d4
fcdbe8ca93a938848cbb7d0985e3caea5d6a20e9
fcf5a9d1381e4de11f463c93164c0213286ddd00""".trim().split(Regex("\\s+")).toSet()
        private val singleton by lazy { fromResource(HistoricalSliceWitness::class.java.getResourceAsStream("/historical/t4-approved-git-objects.txt")) }
        fun load(): HistoricalSliceWitness = singleton
        fun fromResource(stream: InputStream?): HistoricalSliceWitness = fromBytes(requireNotNull(stream) { "Missing historical witness" }.use { it.readNBytes(4 * 1024 * 1024 + 1) })
        fun fromBytes(bytes: ByteArray, transportDigest: String = RESOURCE_SHA256): HistoricalSliceWitness {
            require(bytes.size in 1..4 * 1024 * 1024 && digest("SHA-256", bytes) == transportDigest) { "Historical witness integrity" }
            val lines = bytes.toString(US_ASCII).split('\n'); require(lines.first() == "weback-t4-history-v1" && lines.last().isEmpty() && lines.size == 2087)
            val objects = linkedMapOf<String, Obj>(); var previous = ""
            for (line in lines.subList(1, lines.lastIndex)) {
                val fields = line.split('\t'); require(fields.size == 3); val (oid, kind, encoded) = fields
                require(Regex("[0-9a-f]{40}").matches(oid) && oid > previous && kind in setOf("commit", "tree", "blob") && encoded.length <= 350000)
                val payload = Base64.getDecoder().decode(encoded)
                require(payload.size <= 262144 && Base64.getEncoder().encodeToString(payload) == encoded)
                val address = MessageDigest.getInstance("SHA-1").apply { update("$kind ${payload.size}\u0000".toByteArray(US_ASCII)) }.digest(payload)
                require(hex(address) == oid) { "Historical object preimage mismatch" }
                objects[oid] = Obj(kind, payload); previous = oid
            }
            val answer = HistoricalSliceWitness(objects)
            roots.forEach { (oid, tree) -> require(answer.tree(oid) == tree) { "Historical authority root changed" }; answer.inventory(oid) }
            require(objects.filterValues { it.kind == "blob" }.keys == requiredBlobs) { "Missing or extra historical source payload" }
            return answer
        }
        fun digest(algorithm: String, bytes: ByteArray): String = hex(MessageDigest.getInstance(algorithm).digest(bytes))
        private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
    }
}

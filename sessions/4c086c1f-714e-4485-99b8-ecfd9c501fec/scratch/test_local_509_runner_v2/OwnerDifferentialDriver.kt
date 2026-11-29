package com.weback.robot.owner.verify

import com.weback.robot.domain.map.HoslamFrame
import com.weback.robot.domain.map.LocalCodecError
import com.weback.robot.domain.map.RawHoslamFrame
import com.weback.robot.protocol.local.codec.HoslamDecodeResult
import com.weback.robot.protocol.local.codec.HoslamFeedResult
import com.weback.robot.protocol.local.codec.HoslamFinishResult
import com.weback.robot.protocol.local.codec.HoslamFrameDecoder
import com.weback.robot.protocol.local.codec.HoslamStreamFramer
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.random.Random
import kotlin.system.exitProcess

private data class DecodedFrameRecord(
    val frameIndex: Int,
    val frameStartOffset: Long,
    val kind: String,
    val totalLength: Int,
    val checksum: Long,
    val rawFrameSha256: String,
    val width: Int?,
    val height: Int?,
    val pixelCount: Int?,
    val paddingBytes: Int?,
    val rasterSha256: String?,
    val opaqueMetadataSha256: String?,
    val frameGeneration: Long?,
    val auxOpaquePayloadBytes: Int?,
    val trajOpaqueSlotCount: Int?,
    val trajOpaquePayloadBytes: Int?
)

private data class ChunkRunResult(
    val strategy: String,
    val chunkCount: Int,
    val passed: Boolean,
    val framesDelivered: Long,
    val bytesConsumed: Long,
    val durationMs: Long,
    val errorSummary: String?,
    val records: List<DecodedFrameRecord>
)

private fun sha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    val hex = "0123456789abcdef"
    val out = CharArray(digest.size * 2)
    for (i in digest.indices) {
        val v = digest[i].toInt() and 0xFF
        out[i * 2] = hex[v ushr 4]
        out[i * 2 + 1] = hex[v and 0x0F]
    }
    return String(out)
}

private fun escapeJson(value: String): String {
    val sb = StringBuilder(value.length + 8)
    for (ch in value) {
        when (ch) {
            '"' -> sb.append("\\\"")
            '\\' -> sb.append("\\\\")
            '\b' -> sb.append("\\b")
            '\u000C' -> sb.append("\\f")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '\t' -> sb.append("\\t")
            else -> {
                if (ch.code < 0x20) {
                    sb.append(String.format("\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
    }
    return sb.toString()
}

private fun formatError(error: LocalCodecError): Pair<String, Map<String, String>> {
    val fields = linkedMapOf<String, String>()
    fields["frame_start_offset"] = error.frameStartOffset.toString()
    val errorName = when (error) {
        is LocalCodecError.InvalidMagic -> "InvalidMagic"
        is LocalCodecError.InvalidLength -> {
            fields["declared_length"] = error.declaredLength.toString()
            "InvalidLength"
        }
        is LocalCodecError.FrameTooLarge -> {
            fields["declared_length"] = error.declaredLength.toString()
            "FrameTooLarge"
        }
        is LocalCodecError.TruncatedFrame -> {
            fields["bytes_read_in_frame"] = error.bytesReadInFrame.toString()
            "TruncatedFrame"
        }
        is LocalCodecError.InvalidChecksum -> "InvalidChecksum"
        is LocalCodecError.UnsupportedLayout -> {
            fields["kind"] = error.kind.name
            fields["reason_code"] = error.reasonCode
            "UnsupportedLayout"
        }
        is LocalCodecError.InvalidDimensions -> {
            fields["width"] = error.width.toString()
            fields["height"] = error.height.toString()
            "InvalidDimensions"
        }
        is LocalCodecError.InvalidPadding -> "InvalidPadding"
    }
    return errorName to fields
}

private fun decodeRawFrameRecord(
    index: Int,
    raw: RawHoslamFrame,
    decoder: HoslamFrameDecoder
): Pair<DecodedFrameRecord?, String?> {
    val expectedGeneration = index.toLong() + 1L
    val decodeRes = decoder.decode(raw, frameGeneration = expectedGeneration)
    if (decodeRes is HoslamDecodeResult.Failed) {
        val (errName, errFields) = formatError(decodeRes.error)
        return null to "decoder_failed:$errName:$errFields"
    }
    val frame = (decodeRes as HoslamDecodeResult.Decoded).frame
    if (frame.frameStartOffset != raw.frameStartOffset) {
        return null to "offset_mismatch:raw=${raw.frameStartOffset}:decoded=${frame.frameStartOffset}"
    }
    if (frame.kind != raw.kind) {
        return null to "kind_mismatch:raw=${raw.kind}:decoded=${frame.kind}"
    }
    if (frame.totalLength != raw.totalLength) {
        return null to "length_mismatch:raw=${raw.totalLength}:decoded=${frame.totalLength}"
    }
    if (frame.checksum != raw.checksum) {
        return null to "checksum_mismatch:raw=${raw.checksum}:decoded=${frame.checksum}"
    }
    val rawSha = sha256Hex(raw.copyBytes())

    return when (frame) {
        is HoslamFrame.Map -> {
            val snap = frame.snapshot
            val pixels = snap.copyPixels()
            val independentRasterSha = sha256Hex(pixels)
            if (independentRasterSha != snap.rasterSha256) {
                return null to "raster_sha_self_mismatch:$independentRasterSha!=${snap.rasterSha256}"
            }
            if (snap.pixelCount != snap.width * snap.height || pixels.size != snap.pixelCount) {
                return null to "pixel_count_mismatch"
            }
            if (snap.frameGeneration != expectedGeneration) {
                return null to "frame_generation_mismatch"
            }
            val topLeft = snap.pixelAt(0, 0)
            val bottomRight = snap.pixelAt(snap.width - 1, snap.height - 1)
            val expectedTopLeft = pixels[0].toInt() and 0xFF
            val expectedBottomRight = pixels[pixels.size - 1].toInt() and 0xFF
            if (topLeft != expectedTopLeft || bottomRight != expectedBottomRight) {
                return null to "pixelAt_unsigned_mismatch"
            }
            val snapStr = snap.toString()
            if (!snapStr.contains(snap.rasterSha256) || !snapStr.contains("width=${snap.width}") || !snapStr.contains("height=${snap.height}")) {
                return null to "snapshot_toString_missing_summary"
            }
            val padBytes = frame.totalLength - 4 - (36 + snap.pixelCount)
            if (padBytes !in 0..3) {
                return null to "invalid_computed_padding:$padBytes"
            }
            val metaSha = sha256Hex(snap.copyOpaqueMetadata())
            DecodedFrameRecord(
                frameIndex = index,
                frameStartOffset = frame.frameStartOffset,
                kind = frame.kind.name,
                totalLength = frame.totalLength,
                checksum = frame.checksum,
                rawFrameSha256 = rawSha,
                width = snap.width,
                height = snap.height,
                pixelCount = snap.pixelCount,
                paddingBytes = padBytes,
                rasterSha256 = snap.rasterSha256,
                opaqueMetadataSha256 = metaSha,
                frameGeneration = snap.frameGeneration,
                auxOpaquePayloadBytes = null,
                trajOpaqueSlotCount = null,
                trajOpaquePayloadBytes = null
            ) to null
        }
        is HoslamFrame.Aux -> {
            DecodedFrameRecord(
                frameIndex = index,
                frameStartOffset = frame.frameStartOffset,
                kind = frame.kind.name,
                totalLength = frame.totalLength,
                checksum = frame.checksum,
                rawFrameSha256 = rawSha,
                width = null,
                height = null,
                pixelCount = null,
                paddingBytes = null,
                rasterSha256 = null,
                opaqueMetadataSha256 = null,
                frameGeneration = null,
                auxOpaquePayloadBytes = frame.opaquePayloadByteCount,
                trajOpaqueSlotCount = null,
                trajOpaquePayloadBytes = null
            ) to null
        }
        is HoslamFrame.Trajectory -> {
            DecodedFrameRecord(
                frameIndex = index,
                frameStartOffset = frame.frameStartOffset,
                kind = frame.kind.name,
                totalLength = frame.totalLength,
                checksum = frame.checksum,
                rawFrameSha256 = rawSha,
                width = null,
                height = null,
                pixelCount = null,
                paddingBytes = null,
                rasterSha256 = null,
                opaqueMetadataSha256 = null,
                frameGeneration = null,
                auxOpaquePayloadBytes = null,
                trajOpaqueSlotCount = frame.opaqueSlotCount,
                trajOpaquePayloadBytes = frame.opaquePayloadByteCount
            ) to null
        }
    }
}

private fun executeChunkedRun(
    strategy: String,
    framer: HoslamStreamFramer,
    decoder: HoslamFrameDecoder,
    totalInputBytes: Long,
    feedLoop: ((ByteArray, Int, Int) -> Boolean) -> Int
): ChunkRunResult {
    val startNs = System.nanoTime()
    val rawFrames = mutableListOf<RawHoslamFrame>()
    var failureMsg: String? = null

    val chunkCount = feedLoop { buf, off, len ->
        when (val res = framer.feed(buf, off, len)) {
            is HoslamFeedResult.Frames -> {
                rawFrames.addAll(res.frames)
                true
            }
            is HoslamFeedResult.Failed -> {
                val (errName, errFields) = formatError(res.error)
                failureMsg = "framer_feed_failed:$errName:$errFields"
                false
            }
        }
    }

    var framesDelivered = -1L
    var bytesConsumed = -1L

    if (failureMsg == null) {
        val fin1 = framer.finish()
        val fin2 = framer.finish()
        if (fin1 != fin2) {
            failureMsg = "finish_not_idempotent"
        } else {
            when (fin1) {
                is HoslamFinishResult.Failed -> {
                    val (errName, errFields) = formatError(fin1.error)
                    failureMsg = "framer_finish_failed:$errName:$errFields"
                }
                is HoslamFinishResult.EndOfStream -> {
                    framesDelivered = fin1.framesDelivered
                    bytesConsumed = fin1.bytesConsumed
                    if (bytesConsumed != totalInputBytes) {
                        failureMsg = "bytes_consumed_mismatch:$bytesConsumed!=$totalInputBytes"
                    } else if (framesDelivered != rawFrames.size.toLong()) {
                        failureMsg = "frames_delivered_mismatch:$framesDelivered!=${rawFrames.size}"
                    }
                }
            }
        }
    }

    val decoded = mutableListOf<DecodedFrameRecord>()
    if (failureMsg == null) {
        for (i in rawFrames.indices) {
            val (rec, err) = decodeRawFrameRecord(i, rawFrames[i], decoder)
            if (err != null) {
                failureMsg = "frame[$i]:$err"
                break
            }
            if (rec != null) decoded.add(rec)
        }
    }

    val durationMs = (System.nanoTime() - startNs) / 1_000_000L
    return ChunkRunResult(
        strategy = strategy,
        chunkCount = chunkCount,
        passed = failureMsg == null,
        framesDelivered = framesDelivered,
        bytesConsumed = bytesConsumed,
        durationMs = durationMs,
        errorSummary = failureMsg,
        records = decoded
    )
}

private fun runFixedSliceStrategy(
    strategy: String,
    chunkSize: Int,
    bytes: ByteArray,
    framer: HoslamStreamFramer,
    decoder: HoslamFrameDecoder
): ChunkRunResult = executeChunkedRun(strategy, framer, decoder, bytes.size.toLong()) { emit ->
    var chunks = 0
    if (emit(ByteArray(0), 0, 0)) chunks++
    var pos = 0
    while (pos < bytes.size) {
        val len = minOf(chunkSize, bytes.size - pos)
        if (!emit(bytes, pos, len)) {
            chunks++
            return@executeChunkedRun chunks
        }
        chunks++
        pos += len
    }
    if (emit(ByteArray(0), 0, 0)) chunks++
    chunks
}

private fun runReusableMutatedStrategy(
    strategy: String,
    scratchSize: Int,
    bytes: ByteArray,
    framer: HoslamStreamFramer,
    decoder: HoslamFrameDecoder
): ChunkRunResult = executeChunkedRun(strategy, framer, decoder, bytes.size.toLong()) { emit ->
    val scratch = ByteArray(scratchSize)
    var chunks = 0
    var pos = 0
    while (pos < bytes.size) {
        val len = minOf(scratchSize, bytes.size - pos)
        System.arraycopy(bytes, pos, scratch, 0, len)
        val ok = emit(scratch, 0, len)
        scratch.fill(0x5A)
        chunks++
        if (!ok) return@executeChunkedRun chunks
        pos += len
    }
    chunks
}

private fun runSeededPrngStrategy(
    strategy: String,
    seed: Long,
    maxChunk: Int,
    bytes: ByteArray,
    framer: HoslamStreamFramer,
    decoder: HoslamFrameDecoder
): ChunkRunResult = executeChunkedRun(strategy, framer, decoder, bytes.size.toLong()) { emit ->
    val prng = Random(seed)
    val padPrefix = 8
    val padSuffix = 8
    val padded = ByteArray(padPrefix + maxChunk + padSuffix) { 0xEE.toByte() }
    var chunks = 0
    var pos = 0
    while (pos < bytes.size) {
        val size = prng.nextInt(0, maxChunk + 1)
        val len = minOf(size, bytes.size - pos)
        if (len > 0) {
            System.arraycopy(bytes, pos, padded, padPrefix, len)
        }
        val ok = emit(padded, padPrefix, len)
        if (len > 0) {
            padded.fill(0xEE.toByte(), padPrefix, padPrefix + len)
        }
        chunks++
        if (!ok) return@executeChunkedRun chunks
        pos += len
    }
    chunks
}

private fun runValidMode(inputPath: File, outPath: File) {
    val bytes = Files.readAllBytes(inputPath.toPath())
    val streamSha = sha256Hex(bytes)
    val totalBytes = bytes.size.toLong()
    val decoder = HoslamFrameDecoder()

    val baselineFramer = HoslamStreamFramer()
    val baseline = executeChunkedRun("single_coalesced", baselineFramer, decoder, totalBytes) { emit ->
        emit(bytes, 0, bytes.size)
        1
    }

    val strategyRuns = mutableListOf<ChunkRunResult>()
    strategyRuns.add(baseline)

    val reusedFramer = HoslamStreamFramer()
    val otherStrategies: List<() -> ChunkRunResult> = listOf(
        { runFixedSliceStrategy("fixed_1_byte", 1, bytes, reusedFramer, decoder) },
        { runFixedSliceStrategy("fixed_7_byte", 7, bytes, reusedFramer, decoder) },
        { runFixedSliceStrategy("fixed_12_byte", 12, bytes, reusedFramer, decoder) },
        { runReusableMutatedStrategy("reusable_mutated_17_byte", 17, bytes, reusedFramer, decoder) },
        { runSeededPrngStrategy("seeded_prng_1337_small", 1337L, 64, bytes, reusedFramer, decoder) },
        { runSeededPrngStrategy("seeded_prng_509_mixed", 0x509_2026L, 8192, bytes, reusedFramer, decoder) }
    )

    for (runner in otherStrategies) {
        reusedFramer.reset()
        val run = runner()
        val matched = baseline.passed && run.passed && run.records == baseline.records
        val finalRun = if (!matched && run.passed) {
            run.copy(passed = false, errorSummary = "chunking_records_mismatch_vs_single_coalesced")
        } else {
            run
        }
        strategyRuns.add(finalRun)
    }

    // Exhaustive all-split-points check on small streams (e.g., synthetic valid_mixed.bin)
    if (bytes.size in 2..4096) {
        val startNs = System.nanoTime()
        var allSplitsPassed = baseline.passed
        var splitErr: String? = if (!baseline.passed) baseline.errorSummary else null
        var splitCount = 0
        for (splitAt in 1 until bytes.size) {
            reusedFramer.reset()
            val run = executeChunkedRun("split_$splitAt", reusedFramer, decoder, totalBytes) { emit ->
                var c = 0
                if (emit(bytes, 0, splitAt)) {
                    c++
                    if (emit(bytes, splitAt, bytes.size - splitAt)) c++
                } else {
                    c++
                }
                c
            }
            splitCount++
            if (!run.passed || run.records != baseline.records) {
                allSplitsPassed = false
                splitErr = "split_mismatch_at_$splitAt:${run.errorSummary}"
                break
            }
        }
        val durationMs = (System.nanoTime() - startNs) / 1_000_000L
        strategyRuns.add(
            ChunkRunResult(
                strategy = "all_two_split_points",
                chunkCount = splitCount,
                passed = allSplitsPassed,
                framesDelivered = if (allSplitsPassed) baseline.framesDelivered else -1L,
                bytesConsumed = if (allSplitsPassed) baseline.bytesConsumed else -1L,
                durationMs = durationMs,
                errorSummary = splitErr,
                records = emptyList()
            )
        )
    }

    val records = baseline.records
    val counts = linkedMapOf("MAP" to 0, "AUX" to 0, "TRAJECTORY" to 0)
    val dimensions = linkedMapOf<String, Int>()
    val paddingHist = linkedMapOf<String, Int>()
    val uniqueRasters = linkedSetOf<String>()
    var firstRasterSha: String? = null
    var finalRasterSha: String? = null
    var firstMapChecksum: Long? = null
    var lastMapChecksum: Long? = null

    for (rec in records) {
        counts[rec.kind] = (counts[rec.kind] ?: 0) + 1
        if (rec.kind == "MAP") {
            val dimKey = "${rec.width}x${rec.height}"
            dimensions[dimKey] = (dimensions[dimKey] ?: 0) + 1
            val padKey = rec.paddingBytes.toString()
            paddingHist[padKey] = (paddingHist[padKey] ?: 0) + 1
            val rSha = rec.rasterSha256!!
            uniqueRasters.add(rSha)
            if (firstRasterSha == null) {
                firstRasterSha = rSha
                firstMapChecksum = rec.checksum
            }
            finalRasterSha = rSha
            lastMapChecksum = rec.checksum
        }
    }

    val firstStreamChecksum = records.firstOrNull()?.checksum
    val lastStreamChecksum = records.lastOrNull()?.checksum
    val hasMapFrames = (counts["MAP"] ?: 0) > 0
    val allFrameChecksumsValid = baseline.passed && strategyRuns.all { it.passed } && records.isNotEmpty()
    val allPassed = hasMapFrames && baseline.passed && strategyRuns.all { it.passed }
    val errorSummary = when {
        !baseline.passed -> baseline.errorSummary
        !hasMapFrames -> "no_map_frames"
        !allPassed -> strategyRuns.firstOrNull { !it.passed }?.errorSummary ?: "chunking_failed"
        else -> null
    }

    val sb = StringBuilder()
    sb.append("{\n")
    sb.append("  \"status\": \"").append(if (allPassed) "PASS" else "FAIL").append("\",\n")
    sb.append("  \"error\": ").append(errorSummary?.let { "\"${escapeJson(it)}\"" } ?: "null").append(",\n")
    sb.append("  \"stream_sha256\": \"").append(streamSha).append("\",\n")
    sb.append("  \"bytes_consumed\": ").append(totalBytes).append(",\n")
    sb.append("  \"frames_delivered\": ").append(records.size).append(",\n")
    sb.append("  \"all_frame_checksums_valid\": ").append(allFrameChecksumsValid).append(",\n")
    sb.append("  \"counts\": {")
    sb.append("\"MAP\": ").append(counts["MAP"]).append(", ")
    sb.append("\"AUX\": ").append(counts["AUX"]).append(", ")
    sb.append("\"TRAJECTORY\": ").append(counts["TRAJECTORY"]).append("},\n")

    sb.append("  \"dimensions\": {")
    sb.append(dimensions.entries.joinToString(", ") { "\"${escapeJson(it.key)}\": ${it.value}" })
    sb.append("},\n")

    sb.append("  \"padding\": {")
    sb.append(paddingHist.entries.joinToString(", ") { "\"${escapeJson(it.key)}\": ${it.value}" })
    sb.append("},\n")

    sb.append("  \"unique_rasters\": ").append(uniqueRasters.size).append(",\n")
    sb.append("  \"first_raster_sha256\": ").append(firstRasterSha?.let { "\"$it\"" } ?: "null").append(",\n")
    sb.append("  \"final_raster_sha256\": ").append(finalRasterSha?.let { "\"$it\"" } ?: "null").append(",\n")
    sb.append("  \"first_map_checksum\": ").append(firstMapChecksum?.toString() ?: "null").append(",\n")
    sb.append("  \"last_map_checksum\": ").append(lastMapChecksum?.toString() ?: "null").append(",\n")
    sb.append("  \"first_stream_checksum\": ").append(firstStreamChecksum?.toString() ?: "null").append(",\n")
    sb.append("  \"last_stream_checksum\": ").append(lastStreamChecksum?.toString() ?: "null").append(",\n")

    sb.append("  \"chunking_strategies\": [\n")
    for (idx in strategyRuns.indices) {
        val sr = strategyRuns[idx]
        sb.append("    {")
        sb.append("\"strategy\": \"").append(escapeJson(sr.strategy)).append("\", ")
        sb.append("\"chunk_count\": ").append(sr.chunkCount).append(", ")
        sb.append("\"passed\": ").append(sr.passed).append(", ")
        sb.append("\"frames_delivered\": ").append(sr.framesDelivered).append(", ")
        sb.append("\"bytes_consumed\": ").append(sr.bytesConsumed).append(", ")
        sb.append("\"duration_ms\": ").append(sr.durationMs).append(", ")
        sb.append("\"error\": ").append(sr.errorSummary?.let { "\"${escapeJson(it)}\"" } ?: "null")
        sb.append("}")
        if (idx + 1 < strategyRuns.size) sb.append(",")
        sb.append("\n")
    }
    sb.append("  ],\n")

    sb.append("  \"frames\": [\n")
    for (idx in records.indices) {
        val r = records[idx]
        sb.append("    {")
        sb.append("\"frame_index\": ").append(r.frameIndex).append(", ")
        sb.append("\"frame_start_offset\": ").append(r.frameStartOffset).append(", ")
        sb.append("\"kind\": \"").append(r.kind).append("\", ")
        sb.append("\"total_length\": ").append(r.totalLength).append(", ")
        sb.append("\"checksum\": ").append(r.checksum).append(", ")
        sb.append("\"raw_frame_sha256\": \"").append(r.rawFrameSha256).append("\", ")
        sb.append("\"width\": ").append(r.width?.toString() ?: "null").append(", ")
        sb.append("\"height\": ").append(r.height?.toString() ?: "null").append(", ")
        sb.append("\"pixel_count\": ").append(r.pixelCount?.toString() ?: "null").append(", ")
        sb.append("\"padding_bytes\": ").append(r.paddingBytes?.toString() ?: "null").append(", ")
        sb.append("\"raster_sha256\": ").append(r.rasterSha256?.let { "\"$it\"" } ?: "null").append(", ")
        sb.append("\"opaque_metadata_sha256\": ").append(r.opaqueMetadataSha256?.let { "\"$it\"" } ?: "null").append(", ")
        sb.append("\"frame_generation\": ").append(r.frameGeneration?.toString() ?: "null").append(", ")
        sb.append("\"aux_opaque_payload_bytes\": ").append(r.auxOpaquePayloadBytes?.toString() ?: "null").append(", ")
        sb.append("\"traj_opaque_slot_count\": ").append(r.trajOpaqueSlotCount?.toString() ?: "null").append(", ")
        sb.append("\"traj_opaque_payload_bytes\": ").append(r.trajOpaquePayloadBytes?.toString() ?: "null")
        sb.append("}")
        if (idx + 1 < records.size) sb.append(",")
        sb.append("\n")
    }
    sb.append("  ]\n")
    sb.append("}\n")

    outPath.writeText(sb.toString(), Charsets.UTF_8)
    if (!allPassed) {
        exitProcess(1)
    }
}

private fun runNegativeMode(inputPath: File, outPath: File) {
    val bytes = Files.readAllBytes(inputPath.toPath())
    val streamSha = sha256Hex(bytes)
    val framer = HoslamStreamFramer()
    val decoder = HoslamFrameDecoder()

    var stage = "none"
    var errorType: String? = null
    var details: Map<String, String> = emptyMap()

    when (val feedRes = framer.feed(bytes)) {
        is HoslamFeedResult.Failed -> {
            stage = "framer_feed"
            val (t, d) = formatError(feedRes.error)
            errorType = t
            details = d
        }
        is HoslamFeedResult.Frames -> {
            when (val finRes = framer.finish()) {
                is HoslamFinishResult.Failed -> {
                    stage = "framer_finish"
                    val (t, d) = formatError(finRes.error)
                    errorType = t
                    details = d
                }
                is HoslamFinishResult.EndOfStream -> {
                    for (raw in feedRes.frames) {
                        val decRes = decoder.decode(raw)
                        if (decRes is HoslamDecodeResult.Failed) {
                            stage = "decoder_decode"
                            val (t, d) = formatError(decRes.error)
                            errorType = t
                            details = d
                            break
                        }
                    }
                }
            }
        }
    }

    val sb = StringBuilder()
    sb.append("{\n")
    sb.append("  \"status\": \"").append(if (errorType != null) "FAILED_AS_EXPECTED" else "UNEXPECTED_PASS").append("\",\n")
    sb.append("  \"stream_sha256\": \"").append(streamSha).append("\",\n")
    sb.append("  \"bytes_total\": ").append(bytes.size).append(",\n")
    sb.append("  \"stage\": \"").append(stage).append("\",\n")
    sb.append("  \"error_type\": ").append(errorType?.let { "\"${escapeJson(it)}\"" } ?: "null").append(",\n")
    sb.append("  \"details\": {")
    sb.append(details.entries.joinToString(", ") { "\"${escapeJson(it.key)}\": \"${escapeJson(it.value)}\"" })
    sb.append("}\n")
    sb.append("}\n")
    outPath.writeText(sb.toString(), Charsets.UTF_8)
}

fun main(args: Array<String>) {
    var inputPath: String? = null
    var outPath: String? = null
    var mode = "valid"

    var i = 0
    while (i < args.size) {
        when (args[i]) {
            "--input" -> {
                i++
                inputPath = args.getOrNull(i)
            }
            "--out" -> {
                i++
                outPath = args.getOrNull(i)
            }
            "--mode" -> {
                i++
                mode = args.getOrNull(i) ?: "valid"
            }
            else -> {
                System.err.println("Unknown argument: ${args[i]}")
                exitProcess(2)
            }
        }
        i++
    }

    if (inputPath == null || outPath == null) {
        System.err.println("Usage: OwnerDifferentialDriver --input <path> --out <path> [--mode valid|negative]")
        exitProcess(2)
    }

    val inFile = File(inputPath)
    val outFile = File(outPath)
    when (mode) {
        "valid" -> runValidMode(inFile, outFile)
        "negative" -> runNegativeMode(inFile, outFile)
        else -> {
            System.err.println("Invalid mode: $mode")
            exitProcess(2)
        }
    }
}

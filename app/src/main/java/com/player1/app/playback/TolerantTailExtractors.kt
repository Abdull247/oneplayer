package com.player1.app.playback

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SniffFailure
import androidx.media3.extractor.text.SubtitleParser

/** The last part of a file is a "tail" for [isInFileTail]: at least this many bytes, or [TAIL_FRACTION_DENOMINATOR]-th of the file. */
const val MIN_TAIL_BYTES = 1L shl 20
const val TAIL_FRACTION_DENOMINATOR = 50L

/** Successful reads before the tail rule applies: header, tracks and Cues are parsed by then (a broken Cues stays an error). */
const val MIN_READS_BEFORE_TAIL_RULE = 20

/** True when [position] lies in the last part of a file of known [length] (unknown or non-positive length: never). */
fun isInFileTail(position: Long, length: Long): Boolean =
    length > 0 && position >= 0 && length - position <= maxOf(MIN_TAIL_BYTES, length / TAIL_FRACTION_DENOMINATOR)

/** Whether a parse failure at [position] is junk after the last valid data (read as the end of the file) rather than an error. */
fun isTrailingJunk(successfulReads: Int, position: Long, length: Long): Boolean =
    successfulReads >= MIN_READS_BEFORE_TAIL_RULE && isInFileTail(position, length)

/**
 * Some MKV files carry junk after their last cluster. Parsed as the end of the file, playback runs to the last real
 * frame and ends normally; otherwise the loader error surfaces while the player is still far from the end
 * (the loader reads ahead) and the last seconds are lost. Local files only, network sources keep their errors.
 */
@UnstableApi
class TolerantTailExtractorsFactory(private val delegate: ExtractorsFactory) : ExtractorsFactory {
    override fun setSubtitleParserFactory(subtitleParserFactory: SubtitleParser.Factory): ExtractorsFactory = apply {
        delegate.setSubtitleParserFactory(subtitleParserFactory)
    }

    override fun createExtractors(): Array<Extractor> = delegate.createExtractors()

    override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> {
        val extractors = delegate.createExtractors(uri, responseHeaders)
        val scheme = uri.scheme
        if (scheme != null && scheme != "file" && scheme != "content") return extractors
        return Array(extractors.size) { TolerantTailExtractor(extractors[it]) }
    }
}

@UnstableApi
private class TolerantTailExtractor(private val delegate: Extractor) : Extractor {
    private var successfulReads = 0

    override fun sniff(input: ExtractorInput): Boolean = delegate.sniff(input)

    override fun getSniffFailureDetails(): List<SniffFailure> = delegate.sniffFailureDetails

    override fun init(output: ExtractorOutput) = delegate.init(output)

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        try {
            val result = delegate.read(input, seekPosition)
            successfulReads++
            return result
        } catch (e: RuntimeException) {
            if (isTrailingJunk(successfulReads, input.position, input.length)) return Extractor.RESULT_END_OF_INPUT
            throw e
        } catch (e: java.io.IOException) {
            // Includes ParserException; a real read failure (disk, network) is not the end of the file
            if (e is androidx.media3.common.ParserException &&
                isTrailingJunk(successfulReads, input.position, input.length)
            ) return Extractor.RESULT_END_OF_INPUT
            throw e
        }
    }

    override fun seek(position: Long, timeUs: Long) = delegate.seek(position, timeUs)

    override fun release() = delegate.release()

    override fun getUnderlyingImplementation(): Extractor = delegate.underlyingImplementation
}

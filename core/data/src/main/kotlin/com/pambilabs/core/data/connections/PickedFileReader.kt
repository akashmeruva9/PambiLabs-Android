package com.pambilabs.core.data.connections

/** Reads a document the user picked with the system picker. Nothing is copied to the app's storage. */
internal interface PickedFileReader {
    /** The document's display name, type and size; null when it cannot be opened. */
    suspend fun describe(uri: String): PickedFile?

    /** The document's bytes, or [ReadResult.TooLarge] once more than [maxBytes] were read. */
    suspend fun read(
        uri: String,
        maxBytes: Long,
    ): ReadResult
}

internal sealed interface ReadResult {
    class Bytes(
        val bytes: ByteArray,
    ) : ReadResult

    data object TooLarge : ReadResult

    data object Unreadable : ReadResult
}

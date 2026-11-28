package com.pambilabs.core.data.connections

import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.ConnectionChangesBody
import com.pambilabs.core.data.network.ConnectionDto
import com.pambilabs.core.data.network.ConnectionsApi
import com.pambilabs.core.data.network.SavedFileDto
import com.pambilabs.core.data.network.SavedSecretDto
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeParseException
import java.util.Locale
import javax.inject.Inject

internal class BackendConnectionsRepository
    @Inject
    constructor(
        private val api: ConnectionsApi,
        private val reader: PickedFileReader,
    ) : ConnectionsRepository {
        override suspend fun connections(): ConnectionsResult<List<Connection>> =
            api.connections().toResult { list -> list.map { it.toConnection() } }

        override suspend fun setEnabled(
            site: String,
            enabled: Boolean,
        ): ConnectionsResult<Connection> = api.setConnectionEnabled(site, enabled).toResult { it.toConnection() }

        override suspend fun startConnect(
            site: String,
            idempotencyKey: String,
        ): ConnectionsResult<String> =
            when (val r = api.startConnect(site, idempotencyKey)) {
                is ApiResult.Ok -> {
                    val url = r.value.authUrl
                    // Only an https page is opened; anything else is treated as a broken answer.
                    if (url != null && url.startsWith("https://")) {
                        ConnectionsResult.Success(url)
                    } else {
                        ConnectionsResult.Failure(ConnectionsError.Unknown)
                    }
                }

                is ApiResult.Failure -> {
                    ConnectionsResult.Failure(
                        when (r.status) {
                            CONFLICT -> ConnectionsError.AlreadyConnected
                            NOT_FOUND -> ConnectionsError.Unavailable
                            else -> errorFor(r.status)
                        },
                    )
                }

                ApiResult.Offline -> {
                    ConnectionsResult.Failure(ConnectionsError.Network)
                }

                ApiResult.SignedOut -> {
                    ConnectionsResult.Failure(ConnectionsError.SignedOut)
                }
            }

        override suspend fun setBillWatch(
            site: String,
            on: Boolean,
        ): ConnectionsResult<Connection> =
            api.updateConnection(site, ConnectionChangesBody(billWatch = on)).toResult { it.toConnection() }

        override suspend fun forgetLogin(site: String): ConnectionsResult<Unit> = api.forgetLogin(site).toResult { }

        override suspend fun saveLogin(
            site: String,
            username: String,
            password: String,
        ): ConnectionsResult<Unit> = api.saveLogin(site, username.trim(), password).toResult { }

        override suspend fun secrets(): ConnectionsResult<List<SavedSecret>> =
            api.secrets().toResult { list -> list.map { it.toSecret() } }

        override suspend fun addSecret(
            idempotencyKey: String,
            name: String,
            username: String,
            password: String,
        ): ConnectionsResult<SavedSecret> =
            api.addSecret(idempotencyKey, name.trim(), username.trim(), password).toResult { it.toSecret() }

        override suspend fun deleteSecret(id: String): ConnectionsResult<Unit> = api.deleteSecret(id).toResult { }

        override suspend fun files(): ConnectionsResult<List<SavedFile>> =
            api.files().toResult { list -> list.map { it.toFile() } }

        override suspend fun describeFile(uri: String): ConnectionsResult<PickedFile> {
            val picked = reader.describe(uri) ?: return ConnectionsResult.Failure(ConnectionsError.FileUnreadable)
            val type = picked.mimeType.lowercase(Locale.ROOT).ifEmpty { typeFromName(picked.name) }
            val size = picked.sizeBytes
            return when {
                type !in ConnectionLimits.FILE_TYPES -> {
                    ConnectionsResult.Failure(ConnectionsError.UnsupportedType)
                }

                size == 0L -> {
                    ConnectionsResult.Failure(ConnectionsError.EmptyFile)
                }

                size != null && size > ConnectionLimits.MAX_FILE_BYTES -> {
                    ConnectionsResult.Failure(
                        ConnectionsError.TooLarge,
                    )
                }

                else -> {
                    ConnectionsResult.Success(picked.copy(name = shortName(picked.name, type), mimeType = type))
                }
            }
        }

        override suspend fun uploadFile(
            idempotencyKey: String,
            file: PickedFile,
            label: String,
        ): ConnectionsResult<SavedFile> =
            when (val read = reader.read(file.uri, ConnectionLimits.MAX_FILE_BYTES)) {
                ReadResult.TooLarge -> {
                    ConnectionsResult.Failure(ConnectionsError.TooLarge)
                }

                ReadResult.Unreadable -> {
                    ConnectionsResult.Failure(ConnectionsError.FileUnreadable)
                }

                is ReadResult.Bytes -> {
                    if (read.bytes.isEmpty()) {
                        ConnectionsResult.Failure(ConnectionsError.EmptyFile)
                    } else {
                        // The bytes live only for this call; nothing is written to the phone.
                        api
                            .uploadFile(idempotencyKey, file.name, label.trim(), file.mimeType, read.bytes)
                            .toResult { it.toFile() }
                    }
                }
            }

        override suspend fun deleteFile(id: String): ConnectionsResult<Unit> = api.deleteFile(id).toResult { }

        private fun <T, R> ApiResult<T>.toResult(transform: (T) -> R): ConnectionsResult<R> =
            when (this) {
                is ApiResult.Ok -> ConnectionsResult.Success(transform(value))
                is ApiResult.Failure -> ConnectionsResult.Failure(errorFor(status))
                ApiResult.Offline -> ConnectionsResult.Failure(ConnectionsError.Network)
                ApiResult.SignedOut -> ConnectionsResult.Failure(ConnectionsError.SignedOut)
            }

        internal companion object {
            /** The statuses docs/app-api.md gives for these endpoints. The detail sentence is never shown or parsed. */
            @Suppress("MagicNumber")
            fun errorFor(status: Int): ConnectionsError =
                when (status) {
                    400 -> ConnectionsError.Invalid
                    404 -> ConnectionsError.NotFound
                    409 -> ConnectionsError.Full
                    413 -> ConnectionsError.TooLarge
                    415 -> ConnectionsError.UnsupportedType
                    422 -> ConnectionsError.NeverStored
                    else -> ConnectionsError.Unknown
                }

            /** The backend sends ISO 8601 times, with "Z" or an offset; a time without one is taken as UTC. */
            fun parseTime(text: String?): Instant? {
                if (text.isNullOrBlank()) return null
                return try {
                    OffsetDateTime.parse(text).toInstant()
                } catch (_: DateTimeParseException) {
                    try {
                        LocalDateTime.parse(text).toInstant(ZoneOffset.UTC)
                    } catch (_: DateTimeParseException) {
                        null
                    }
                }
            }

            fun kindOf(value: String): ConnectionKind =
                when (value) {
                    "groceries" -> ConnectionKind.Groceries
                    "restaurant_food" -> ConnectionKind.RestaurantFood
                    "medicines" -> ConnectionKind.Medicines
                    "shopping" -> ConnectionKind.Shopping
                    "bus" -> ConnectionKind.Bus
                    "flight" -> ConnectionKind.Flight
                    "train" -> ConnectionKind.Train
                    "stay" -> ConnectionKind.Stay
                    "ride" -> ConnectionKind.Ride
                    "tickets" -> ConnectionKind.Tickets
                    "mail" -> ConnectionKind.Mail
                    else -> ConnectionKind.Other
                }

            fun howOf(value: String?): ConnectionHow =
                when (value) {
                    "web" -> ConnectionHow.Web
                    "app_only" -> ConnectionHow.AppOnly
                    "api" -> ConnectionHow.Api
                    else -> ConnectionHow.Unknown
                }

            fun typeFromName(name: String): String =
                when (name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
                    "pdf" -> "application/pdf"
                    "jpg", "jpeg" -> "image/jpeg"
                    "png" -> "image/png"
                    "webp" -> "image/webp"
                    else -> ""
                }

            /** A name the backend accepts (at most 120 characters), keeping the extension. */
            fun shortName(
                name: String,
                type: String,
            ): String {
                val ext =
                    when (type) {
                        "application/pdf" -> "pdf"
                        "image/jpeg" -> "jpg"
                        "image/png" -> "png"
                        else -> "webp"
                    }
                val trimmed = name.trim().ifEmpty { "document.$ext" }
                if (trimmed.length <= ConnectionLimits.MAX_FILE_NAME) return trimmed
                val dot = trimmed.lastIndexOf('.')
                val suffix = if (dot > 0 && trimmed.length - dot <= MAX_EXTENSION) trimmed.substring(dot) else ""
                return trimmed.take(ConnectionLimits.MAX_FILE_NAME - suffix.length) + suffix
            }

            private const val MAX_EXTENSION = 8
            private const val CONFLICT = 409
            private const val NOT_FOUND = 404
        }
    }

private fun ConnectionDto.toConnection(): Connection {
    val login = login
    return Connection(
        site = site.orEmpty(),
        name = name.orEmpty().ifEmpty { site.orEmpty() },
        kinds = kinds.orEmpty().map(BackendConnectionsRepository::kindOf).distinct(),
        how = BackendConnectionsRepository.howOf(how),
        officialComingSoon = official == "coming_soon",
        enabled = enabled ?: true,
        sessionSaved = login?.session == true,
        sessionExpiresAt =
            if (login?.session ==
                true
            ) {
                BackendConnectionsRepository.parseTime(login.expiresAt)
            } else {
                null
            },
        passwordSaved = login?.password == true,
        mail =
            mail?.let { m ->
                MailAccess(
                    connected = m.connected == true,
                    emailHint = m.emailHint?.takeIf { it.isNotBlank() },
                    billWatch = m.billWatch == true,
                    // For a mail account the date is when the provider's consent lapses, session or not.
                    reconnectBy =
                        if (m.connected == true) BackendConnectionsRepository.parseTime(login?.expiresAt) else null,
                )
            },
    )
}

private fun SavedSecretDto.toSecret(): SavedSecret =
    SavedSecret(
        id = id,
        name = name ?: label.orEmpty(),
        usernameMasked = usernameMasked?.ifBlank { null },
        note = hint.orEmpty(),
        createdAt = BackendConnectionsRepository.parseTime(createdAt),
    )

private fun SavedFileDto.toFile(): SavedFile =
    SavedFile(
        id = id,
        label = label.orEmpty(),
        name = name.orEmpty(),
        mimeType = type.orEmpty(),
        sizeBytes = size ?: 0L,
        createdAt = BackendConnectionsRepository.parseTime(createdAt),
    )

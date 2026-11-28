package com.pambilabs.core.data.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * INTERIM hand-written client for the "Connections: what Pambi may use" part of docs/app-api.md. Secret values
 * and files are sent, never read back: the backend has no way to return them.
 */
internal interface ConnectionsApi {
    suspend fun connections(): ApiResult<List<ConnectionDto>>

    suspend fun setConnectionEnabled(
        site: String,
        enabled: Boolean,
    ): ApiResult<ConnectionDto>

    /** Starts the provider's sign-in for an `api` connection (Gmail). Empty JSON body. */
    suspend fun startConnect(
        site: String,
        idempotencyKey: String,
    ): ApiResult<ConnectStartDto>

    /** Changes only the fields that are not null. */
    suspend fun updateConnection(
        site: String,
        changes: ConnectionChangesBody,
    ): ApiResult<ConnectionDto>

    suspend fun forgetLogin(site: String): ApiResult<Unit>

    suspend fun saveLogin(
        site: String,
        username: String,
        password: String,
    ): ApiResult<Unit>

    suspend fun secrets(): ApiResult<List<SavedSecretDto>>

    /** A saved password: its name, an optional username (empty for none), and the password. */
    suspend fun addSecret(
        idempotencyKey: String,
        name: String,
        username: String,
        password: String,
    ): ApiResult<SavedSecretDto>

    suspend fun deleteSecret(id: String): ApiResult<Unit>

    suspend fun files(): ApiResult<List<SavedFileDto>>

    /** Sends the file itself as the body. [name] and [label] go in percent-encoded headers. */
    suspend fun uploadFile(
        idempotencyKey: String,
        name: String,
        label: String,
        mimeType: String,
        bytes: ByteArray,
    ): ApiResult<SavedFileDto>

    suspend fun deleteFile(id: String): ApiResult<Unit>
}

// Every field but an id is optional and nullable, so a newer or partial answer never fails to parse, and enum-like
// values ("how", "official", "kinds") stay strings: the mapping to the app's types handles unknown ones.

@Serializable
internal data class ConnectionsDto(
    val connections: List<ConnectionDto> = emptyList(),
)

@Serializable
internal data class ConnectionDto(
    val site: String? = null,
    val name: String? = null,
    val kinds: List<String>? = null,
    val how: String? = null,
    val official: String? = null,
    val enabled: Boolean? = null,
    val login: ConnectionLoginDto? = null,
    /** Only on a mail account (Gmail). */
    val mail: ConnectionMailDto? = null,
)

@Serializable
internal data class ConnectionMailDto(
    val connected: Boolean? = null,
    @SerialName("email_hint") val emailHint: String? = null,
    @SerialName("bill_watch") val billWatch: Boolean? = null,
)

@Serializable
internal data class ConnectStartDto(
    @SerialName("auth_url") val authUrl: String? = null,
)

/** A null field is left out of the body (the shared Json does not encode defaults), so it is not changed. */
@Serializable
internal data class ConnectionChangesBody(
    val enabled: Boolean? = null,
    @SerialName("bill_watch") val billWatch: Boolean? = null,
)

@Serializable
internal data class ConnectionLoginDto(
    val session: Boolean? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    val password: Boolean? = null,
)

@Serializable
internal data class EnabledBody(
    val enabled: Boolean,
)

@Serializable
internal data class LoginBody(
    val username: String,
    val password: String,
)

@Serializable
internal data class SecretsDto(
    val secrets: List<SavedSecretDto> = emptyList(),
)

@Serializable
internal data class SavedSecretDto(
    val id: String,
    val name: String? = null,
    /** Older backends send only the name, as `label`. */
    val label: String? = null,
    /** For display only, like "ak•••@gmail.com"; the full username never comes back. Null when none is saved. */
    @SerialName("username_masked") val usernameMasked: String? = null,
    val hint: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
internal data class NewSecretBody(
    val name: String,
    /** Left out when the user gave none. */
    val username: String? = null,
    val password: String,
)

@Serializable
internal data class FilesDto(
    val files: List<SavedFileDto> = emptyList(),
)

@Serializable
internal data class SavedFileDto(
    val id: String,
    val label: String? = null,
    val name: String? = null,
    val type: String? = null,
    val size: Long? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

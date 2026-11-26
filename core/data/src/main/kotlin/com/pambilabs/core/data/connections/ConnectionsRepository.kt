package com.pambilabs.core.data.connections

/** Everything Pambi may use for the user: apps and sites, saved logins, saved details and files. */
interface ConnectionsRepository {
    /** Every app and site Pambi knows, connected ones first, in the backend's order. */
    suspend fun connections(): ConnectionsResult<List<Connection>>

    suspend fun setEnabled(
        site: String,
        enabled: Boolean,
    ): ConnectionsResult<Connection>

    /** Forgets the saved session, the saved password and Pambi's notes for the site. */
    suspend fun forgetLogin(site: String): ConnectionsResult<Unit>

    /** Write-only: the password is never read back. */
    suspend fun saveLogin(
        site: String,
        username: String,
        password: String,
    ): ConnectionsResult<Unit>

    suspend fun secrets(): ConnectionsResult<List<SavedSecret>>

    /** [idempotencyKey] stays the same when the same attempt is retried after no answer. */
    suspend fun addSecret(
        idempotencyKey: String,
        label: String,
        value: String,
        hint: String,
    ): ConnectionsResult<SavedSecret>

    suspend fun deleteSecret(id: String): ConnectionsResult<Unit>

    suspend fun files(): ConnectionsResult<List<SavedFile>>

    /** The name, type and size of a picked document, checked against the backend's limits. Reads no contents. */
    suspend fun describeFile(uri: String): ConnectionsResult<PickedFile>

    /** Reads the picked document into memory, uploads it and lets go of it. No copy is kept on the phone. */
    suspend fun uploadFile(
        idempotencyKey: String,
        file: PickedFile,
        label: String,
    ): ConnectionsResult<SavedFile>

    suspend fun deleteFile(id: String): ConnectionsResult<Unit>
}

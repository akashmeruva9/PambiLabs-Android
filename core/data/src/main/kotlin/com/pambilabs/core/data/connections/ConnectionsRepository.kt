package com.pambilabs.core.data.connections

/** Everything Pambi may use for the user: apps and sites, saved logins, saved details and files. */
interface ConnectionsRepository {
    /** Every app and site Pambi knows, connected ones first, in the backend's order. */
    suspend fun connections(): ConnectionsResult<List<Connection>>

    suspend fun setEnabled(
        site: String,
        enabled: Boolean,
    ): ConnectionsResult<Connection>

    /**
     * Starts connecting an account through its provider's sign-in (Gmail). Returns the provider's page to open in
     * a browser tab; the result comes back as an App Link (see [ConnectionLinks]).
     * [ConnectionsError.AlreadyConnected] and [ConnectionsError.Unavailable] say why it could not start.
     */
    suspend fun startConnect(
        site: String,
        idempotencyKey: String,
    ): ConnectionsResult<String>

    /** Turns the daily check of new mail for bills on or off. */
    suspend fun setBillWatch(
        site: String,
        on: Boolean,
    ): ConnectionsResult<Connection>

    /**
     * Forgets the saved session, the saved password and Pambi's notes for the site. For a mail account it revokes
     * Pambi's access at the provider and deletes every bill and fact Pambi took from the mail.
     */
    suspend fun forgetLogin(site: String): ConnectionsResult<Unit>

    /** Write-only: the password is never read back. */
    suspend fun saveLogin(
        site: String,
        username: String,
        password: String,
    ): ConnectionsResult<Unit>

    suspend fun secrets(): ConnectionsResult<List<SavedSecret>>

    /**
     * Saves a password: a [name], an optional [username] (email or phone too; empty for none) and the [password].
     * Write-only: the password never comes back and the username only masked. [idempotencyKey] stays the same when
     * the same attempt is retried after no answer.
     */
    suspend fun addSecret(
        idempotencyKey: String,
        name: String,
        username: String,
        password: String,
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

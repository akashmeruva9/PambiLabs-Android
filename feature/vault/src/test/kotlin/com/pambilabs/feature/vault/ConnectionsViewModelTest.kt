package com.pambilabs.feature.vault

import com.pambilabs.core.data.connections.Connection
import com.pambilabs.core.data.connections.ConnectionHow
import com.pambilabs.core.data.connections.ConnectionKind
import com.pambilabs.core.data.connections.ConnectionLinks
import com.pambilabs.core.data.connections.ConnectionsError
import com.pambilabs.core.data.connections.ConnectionsRepository
import com.pambilabs.core.data.connections.ConnectionsResult
import com.pambilabs.core.data.connections.LinkOutcome
import com.pambilabs.core.data.connections.LinkResult
import com.pambilabs.core.data.connections.MailAccess
import com.pambilabs.core.data.connections.PickedFile
import com.pambilabs.core.data.connections.SavedFile
import com.pambilabs.core.data.connections.SavedSecret
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionsViewModelTest {
    private val zepto =
        Connection(
            site = "zepto.com",
            name = "Zepto",
            kinds = listOf(ConnectionKind.Groceries),
            how = ConnectionHow.Web,
            officialComingSoon = true,
            enabled = true,
            sessionSaved = true,
            sessionExpiresAt = null,
            passwordSaved = false,
        )
    private val ownly = zepto.copy(site = "", name = "Ownly", how = ConnectionHow.AppOnly, sessionSaved = false)
    private val gmail =
        Connection(
            site = "gmail.com",
            name = "Gmail",
            kinds = listOf(ConnectionKind.Mail),
            how = ConnectionHow.Api,
            officialComingSoon = false,
            enabled = true,
            sessionSaved = false,
            sessionExpiresAt = null,
            passwordSaved = false,
            mail = MailAccess(connected = false, emailHint = null, billWatch = false, reconnectBy = null),
        )
    private val gmailOn = gmail.copy(mail = MailAccess(true, "a•••@gmail.com", true, null))
    private val links = ConnectionLinks()
    private val pan = SavedSecret("s1", "IRCTC", "ak•••@gmail.com", "", null)
    private val resume = SavedFile("f1", "Resume", "cv.pdf", "application/pdf", 2048, null)
    private val picked = PickedFile("content://doc/1", "My CV.pdf", "application/pdf", 2048)

    private val repository =
        mockk<ConnectionsRepository>(relaxed = true) {
            coEvery { connections() } returns ConnectionsResult.Success(listOf(zepto, ownly))
            coEvery { secrets() } returns ConnectionsResult.Success(listOf(pan))
            coEvery { files() } returns ConnectionsResult.Success(listOf(resume))
        }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun loaded(): ConnectionsViewModel = ConnectionsViewModel(repository, links).also { it.refresh() }

    @Test
    fun `nothing is read until the screen is unlocked`() {
        val vm = ConnectionsViewModel(repository, links)

        assertFalse(vm.uiState.value.connections.loaded)
        coVerify(exactly = 0) { repository.connections() }
    }

    @Test
    fun `refreshing reads all three lists in the backend's order`() {
        val state = loaded().uiState.value

        assertEquals(listOf(zepto, ownly), state.connections.items)
        assertEquals(listOf(pan), state.secrets.items)
        assertEquals(listOf(resume), state.files.items)
        assertTrue(state.files.loaded)
    }

    @Test
    fun `a list that cannot be read says why and can be tried again on its own`() {
        coEvery { repository.files() } returns ConnectionsResult.Failure(ConnectionsError.Network)
        val vm = loaded()
        assertEquals(ConnectionsError.Network, vm.uiState.value.files.error)
        assertEquals(listOf(pan), vm.uiState.value.secrets.items)

        coEvery { repository.files() } returns ConnectionsResult.Success(listOf(resume))
        vm.retryFiles()

        assertNull(vm.uiState.value.files.error)
        assertEquals(listOf(resume), vm.uiState.value.files.items)
    }

    @Test
    fun `switching a site off shows the backend's answer`() {
        coEvery { repository.setEnabled("zepto.com", false) } returns
            ConnectionsResult.Success(zepto.copy(enabled = false))
        val vm = loaded()

        vm.onEnabledChanged(zepto, false)

        assertFalse(
            vm.uiState.value.connections.items[0]
                .enabled,
        )
        assertTrue(
            vm.uiState.value.busySites
                .isEmpty(),
        )
    }

    @Test
    fun `a switch the backend refused goes back and says why`() {
        coEvery { repository.setEnabled("zepto.com", false) } returns
            ConnectionsResult.Failure(ConnectionsError.Network)
        val vm = loaded()

        vm.onEnabledChanged(zepto, false)

        assertTrue(
            vm.uiState.value.connections.items[0]
                .enabled,
        )
        assertEquals(ConnectionsError.Network, vm.uiState.value.message)
        vm.onMessageShown()
        assertNull(vm.uiState.value.message)
    }

    @Test
    fun `an app-only place cannot be switched or given a login`() {
        val vm = loaded()

        vm.onEnabledChanged(ownly, false)
        vm.onAddLoginClicked(ownly)

        coVerify(exactly = 0) { repository.setEnabled(any(), any()) }
        assertNull(vm.uiState.value.loginForm)
    }

    @Test
    fun `forgetting a login asks first, then forgets and reads the list again`() {
        val vm = loaded()

        vm.onForgetLoginClicked(zepto)
        assertEquals(PendingRemoval.Login(zepto), vm.uiState.value.confirming)
        coVerify(exactly = 0) { repository.forgetLogin(any()) }

        vm.onRemoveConfirmed()

        coVerify { repository.forgetLogin("zepto.com") }
        coVerify(exactly = 2) { repository.connections() }
        assertNull(vm.uiState.value.confirming)
    }

    @Test
    fun `there is nothing to forget for a site with no session or password`() {
        val vm = loaded()

        vm.onForgetLoginClicked(zepto.copy(sessionSaved = false))

        assertNull(vm.uiState.value.confirming)
    }

    @Test
    fun `cancelling the confirmation removes nothing`() {
        val vm = loaded()

        vm.onRemoveSecretClicked(pan)
        vm.onRemoveDismissed()

        assertNull(vm.uiState.value.confirming)
        coVerify(exactly = 0) { repository.deleteSecret(any()) }
    }

    @Test
    fun `a login is saved for the site and the form closes`() {
        coEvery { repository.saveLogin(any(), any(), any()) } returns ConnectionsResult.Success(Unit)
        val vm = loaded()

        vm.onAddLoginClicked(zepto)
        assertFalse(
            vm.uiState.value.loginForm!!
                .canSave,
        ) // Non-null: just opened.
        vm.onLoginUsernameChanged("asha@example.com")
        vm.onLoginPasswordChanged("secret pass")
        vm.onLoginSave()

        coVerify { repository.saveLogin("zepto.com", "asha@example.com", "secret pass") }
        assertNull(vm.uiState.value.loginForm)
    }

    @Test
    fun `a saved password the backend refuses keeps the form open with the reason and a fresh attempt key`() {
        coEvery { repository.addSecret(any(), any(), any(), any()) } returns
            ConnectionsResult.Failure(ConnectionsError.NeverStored)
        val vm = loaded()
        vm.onAddSecretClicked()
        vm.onSecretNameChanged("Bank")
        vm.onSecretUsernameChanged("4111 1111 1111 1111")
        vm.onSecretPasswordChanged("pass")
        val firstKey =
            vm.uiState.value.secretForm!!
                .attemptKey // Non-null: just opened.

        vm.onSecretSave()

        val form = vm.uiState.value.secretForm!! // Non-null: a failure keeps it open.
        assertEquals(ConnectionsError.NeverStored, form.error)
        assertFalse(form.isSaving)
        assertNotEquals(firstKey, form.attemptKey)
    }

    @Test
    fun `a saved password that got no answer is retried with the same key, so it is never saved twice`() {
        coEvery { repository.addSecret(any(), any(), any(), any()) } returns
            ConnectionsResult.Failure(ConnectionsError.Network)
        val vm = loaded()
        vm.onAddSecretClicked()
        vm.onSecretNameChanged("IRCTC")
        vm.onSecretPasswordChanged("Tr@in2026")
        val key =
            vm.uiState.value.secretForm!!
                .attemptKey // Non-null: just opened.

        vm.onSecretSave()

        assertEquals(
            key,
            vm.uiState.value.secretForm!!
                .attemptKey,
        ) // Non-null: a failure keeps it open.
    }

    @Test
    fun `a saved password sends its name, username and password, closes the form and reads the list again`() {
        coEvery { repository.addSecret(any(), "IRCTC", "akash@gmail.com", "Tr@in2026") } returns
            ConnectionsResult.Success(pan)
        val vm = loaded()
        vm.onAddSecretClicked()
        vm.onSecretNameChanged("IRCTC")
        vm.onSecretUsernameChanged("akash@gmail.com")
        vm.onSecretPasswordChanged("Tr@in2026")

        vm.onSecretSave()

        assertNull(vm.uiState.value.secretForm)
        coVerify(exactly = 2) { repository.secrets() }
    }

    @Test
    fun `the username is optional`() {
        coEvery { repository.addSecret(any(), "FF number", "", "6E123") } returns ConnectionsResult.Success(pan)
        val vm = loaded()
        vm.onAddSecretClicked()
        vm.onSecretNameChanged("FF number")
        vm.onSecretPasswordChanged("6E123")

        assertTrue(vm.checkSecretForm())
        vm.onSecretSave()

        assertNull(vm.uiState.value.secretForm)
    }

    @Test
    fun `a missing name or password is shown before anything is sent, and clears as the user types`() {
        val vm = loaded()
        vm.onAddSecretClicked()
        vm.onSecretUsernameChanged("akash@gmail.com")

        assertFalse(vm.checkSecretForm())
        vm.onSecretSave()

        assertEquals(
            setOf(SecretFormProblem.NoName, SecretFormProblem.NoPassword),
            vm.uiState.value.secretForm!!
                .problems, // Non-null: still open.
        )
        vm.onSecretNameChanged("SBI")
        assertEquals(
            setOf(SecretFormProblem.NoPassword),
            vm.uiState.value.secretForm!!
                .problems, // Non-null: still open.
        )
        coVerify(exactly = 0) { repository.addSecret(any(), any(), any(), any()) }
    }

    @Test
    fun `the password can be shown while typing and is hidden again on save`() {
        coEvery { repository.addSecret(any(), any(), any(), any()) } returns
            ConnectionsResult.Failure(ConnectionsError.Network)
        val vm = loaded()
        vm.onAddSecretClicked()
        vm.onSecretNameChanged("SBI")
        vm.onSecretPasswordChanged("pw")
        vm.onSecretShowPasswordToggled()
        assertTrue(
            vm.uiState.value.secretForm!!
                .showPassword, // Non-null: just opened.
        )

        vm.onSecretSave()

        assertFalse(
            vm.uiState.value.secretForm!!
                .showPassword, // Non-null: a failure keeps it open.
        )
    }

    @Test
    fun `fields are cut to the backend's limits`() {
        val vm = loaded()
        vm.onAddSecretClicked()
        vm.onSecretNameChanged("n".repeat(100))
        vm.onSecretUsernameChanged("u".repeat(300))
        vm.onSecretPasswordChanged("p".repeat(600))

        val form = vm.uiState.value.secretForm!! // Non-null: just opened.
        assertEquals(40, form.name.length)
        assertEquals(256, form.username.length)
        assertEquals(512, form.password.length)
    }

    @Test
    fun `a removed detail that was already gone just refreshes the list`() {
        coEvery { repository.deleteSecret("s1") } returns ConnectionsResult.Failure(ConnectionsError.NotFound)
        val vm = loaded()

        vm.onRemoveSecretClicked(pan)
        vm.onRemoveConfirmed()

        assertNull(vm.uiState.value.message)
        coVerify(exactly = 2) { repository.secrets() }
    }

    @Test
    fun `a picked file asks for a label, prefilled from its name`() {
        coEvery { repository.describeFile("content://doc/1") } returns ConnectionsResult.Success(picked)
        val vm = loaded()

        vm.onFilePicked("content://doc/1")

        assertEquals(
            "My CV",
            vm.uiState.value.fileForm
                ?.label,
        )
        assertFalse(vm.uiState.value.isCheckingFile)
    }

    @Test
    fun `a picked file of the wrong type says so without asking for a label`() {
        coEvery { repository.describeFile(any()) } returns ConnectionsResult.Failure(ConnectionsError.UnsupportedType)
        val vm = loaded()

        vm.onFilePicked("content://doc/2")

        assertNull(vm.uiState.value.fileForm)
        assertEquals(ConnectionsError.UnsupportedType, vm.uiState.value.message)
    }

    @Test
    fun `a file is uploaded with its label, and a full store is reported in the form`() {
        coEvery { repository.describeFile(any()) } returns ConnectionsResult.Success(picked)
        coEvery { repository.uploadFile(any(), picked, "Resume") } returns
            ConnectionsResult.Failure(ConnectionsError.Full)
        val vm = loaded()
        vm.onFilePicked("content://doc/1")
        vm.onFileLabelChanged("Resume")

        vm.onFileSave()

        assertEquals(
            ConnectionsError.Full,
            vm.uiState.value.fileForm
                ?.error,
        )

        coEvery { repository.uploadFile(any(), picked, "Resume") } returns ConnectionsResult.Success(resume)
        vm.onFileSave()

        assertNull(vm.uiState.value.fileForm)
        coVerify(exactly = 2) { repository.files() }
    }

    @Test
    fun `locking drops anything typed and closes every sheet`() {
        val vm = loaded()
        vm.onAddLoginClicked(zepto)
        vm.onLoginPasswordChanged("typed")
        vm.onAddSecretClicked()
        vm.onSecretUsernameChanged("typed")
        vm.onSecretPasswordChanged("typed too")

        vm.onLocked()

        assertNull(vm.uiState.value.loginForm)
        assertNull(vm.uiState.value.secretForm)
        assertNull(vm.uiState.value.confirming)
    }

    // --- Gmail ---

    @Test
    fun `connecting gmail hands the sign-in page to the screen once`() {
        coEvery { repository.startConnect("gmail.com", any()) } returns
            ConnectionsResult.Success("https://accounts.google.com/x")
        val vm = loaded()

        vm.onConnectMail(gmail)

        assertEquals("https://accounts.google.com/x", vm.uiState.value.authUrl)
        assertFalse("gmail.com" in vm.uiState.value.busySites)
        vm.onAuthPageOpened()
        assertNull(vm.uiState.value.authUrl)
    }

    @Test
    fun `a connect retried after no answer reuses its key, and a new attempt after an answer gets a new one`() {
        val keys = mutableListOf<String>()
        coEvery { repository.startConnect("gmail.com", capture(keys)) } returnsMany
            listOf(
                ConnectionsResult.Failure(ConnectionsError.Network),
                ConnectionsResult.Success("https://accounts.google.com/x"),
                ConnectionsResult.Success("https://accounts.google.com/y"),
            )
        val vm = loaded()

        vm.onConnectMail(gmail)
        assertEquals(ConnectionsError.Network, vm.uiState.value.message)
        vm.onConnectMail(gmail)
        vm.onConnectMail(gmail)

        assertEquals(keys[0], keys[1])
        assertNotEquals(keys[1], keys[2])
    }

    @Test
    fun `already connected is not an error, the list is read again`() {
        coEvery { repository.startConnect("gmail.com", any()) } returns
            ConnectionsResult.Failure(ConnectionsError.AlreadyConnected)
        val vm = loaded()

        vm.onConnectMail(gmail)

        assertNull(vm.uiState.value.message)
        assertNull(vm.uiState.value.authUrl)
        coVerify(exactly = 2) { repository.connections() }
    }

    @Test
    fun `gmail switched off on the server says so`() {
        coEvery { repository.startConnect("gmail.com", any()) } returns
            ConnectionsResult.Failure(ConnectionsError.Unavailable)
        val vm = loaded()

        vm.onConnectMail(gmail)

        assertEquals(ConnectionsError.Unavailable, vm.uiState.value.message)
    }

    @Test
    fun `no browser for the sign-in page says what to do`() {
        coEvery { repository.startConnect("gmail.com", any()) } returns
            ConnectionsResult.Success("https://accounts.google.com/x")
        val vm = loaded()
        vm.onConnectMail(gmail)

        vm.onAuthPageFailed()

        assertNull(vm.uiState.value.authUrl)
        assertEquals(ConnectionsError.NoBrowser, vm.uiState.value.message)
    }

    @Test
    fun `a web site's connect call is ignored`() {
        val vm = loaded()

        vm.onConnectMail(zepto)

        coVerify(exactly = 0) { repository.startConnect(any(), any()) }
    }

    @Test
    fun `the sign-in coming back opens gmail's details, says how it went and reads the list`() {
        coEvery { repository.connections() } returns ConnectionsResult.Success(listOf(gmailOn, zepto))
        val vm = loaded()

        links.post(LinkResult("gmail.com", LinkOutcome.Connected))

        val state = vm.uiState.value
        assertEquals(ConnectionsNotice.MailConnected, state.notice)
        assertEquals("gmail.com", state.openSite)
        assertEquals(gmailOn, state.connections.items.first())
        assertNull(links.result.value)
        vm.onNoticeShown()
        vm.onOpenSiteHandled()
        assertNull(vm.uiState.value.notice)
        assertNull(vm.uiState.value.openSite)
    }

    @Test
    fun `a refused sign-in says so`() {
        val vm = loaded()

        links.post(LinkResult("gmail.com", LinkOutcome.Denied))

        assertEquals(ConnectionsNotice.MailDenied, vm.uiState.value.notice)
    }

    @Test
    fun `bill watch moves at once, and goes back when the backend refuses`() {
        coEvery { repository.connections() } returns ConnectionsResult.Success(listOf(gmailOn))
        coEvery { repository.setBillWatch("gmail.com", false) } returns
            ConnectionsResult.Failure(ConnectionsError.Network)
        val vm = loaded()

        vm.onBillWatchChanged(gmailOn, false)

        assertEquals(
            true,
            vm.uiState.value.connections.items
                .single()
                .mail
                ?.billWatch,
        )
        assertEquals(ConnectionsError.Network, vm.uiState.value.message)
        assertTrue(
            vm.uiState.value.busySites
                .isEmpty(),
        )
    }

    @Test
    fun `bill watch takes the backend's answer`() {
        coEvery { repository.connections() } returns ConnectionsResult.Success(listOf(gmailOn))
        val off = gmailOn.copy(mail = gmailOn.mail?.copy(billWatch = false))
        coEvery { repository.setBillWatch("gmail.com", false) } returns ConnectionsResult.Success(off)
        val vm = loaded()

        vm.onBillWatchChanged(gmailOn, false)

        assertEquals(
            off,
            vm.uiState.value.connections.items
                .single(),
        )
        coVerify { repository.setBillWatch("gmail.com", false) }
    }

    @Test
    fun `bill watch can't change while gmail is not connected`() {
        val vm = loaded()

        vm.onBillWatchChanged(gmail, true)

        coVerify(exactly = 0) { repository.setBillWatch(any(), any()) }
    }

    @Test
    fun `disconnecting gmail asks first, then revokes and says what was deleted`() {
        coEvery { repository.connections() } returns ConnectionsResult.Success(listOf(gmailOn))
        coEvery { repository.forgetLogin("gmail.com") } returns ConnectionsResult.Success(Unit)
        val vm = loaded()

        vm.onForgetLoginClicked(gmailOn)
        assertEquals(PendingRemoval.Mail(gmailOn), vm.uiState.value.confirming)
        coVerify(exactly = 0) { repository.forgetLogin(any()) }

        vm.onRemoveConfirmed()

        coVerify { repository.forgetLogin("gmail.com") }
        assertNull(vm.uiState.value.confirming)
        assertEquals(ConnectionsNotice.MailDisconnected, vm.uiState.value.notice)
    }

    @Test
    fun `a failed disconnect says why and claims nothing`() {
        coEvery { repository.connections() } returns ConnectionsResult.Success(listOf(gmailOn))
        coEvery { repository.forgetLogin("gmail.com") } returns ConnectionsResult.Failure(ConnectionsError.Network)
        val vm = loaded()

        vm.onForgetLoginClicked(gmailOn)
        vm.onRemoveConfirmed()

        assertEquals(ConnectionsError.Network, vm.uiState.value.message)
        assertNull(vm.uiState.value.notice)
    }

    @Test
    fun `cancelling the disconnect changes nothing`() {
        val vm = loaded()

        vm.onForgetLoginClicked(gmailOn)
        vm.onRemoveDismissed()

        assertNull(vm.uiState.value.confirming)
        coVerify(exactly = 0) { repository.forgetLogin(any()) }
    }
}

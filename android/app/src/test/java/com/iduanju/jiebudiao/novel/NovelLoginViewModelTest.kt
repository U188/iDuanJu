package com.iduanju.jiebudiao.novel

import com.iduanju.jiebudiao.core.novel.LegadoLogin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Guards the login-sheet lifecycle: closing the sheet resets transient form state (in particular
 * [NovelLoginViewModel.closeRequested], so a stale close signal cannot fire on the next open) and
 * cancels actions still running in viewModelScope.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NovelLoginViewModelTest {
    @Before fun setMain() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun resetMain() { Dispatchers.resetMain() }

    @Test
    fun resetOnCloseClearsCloseRequestAndTransientStateAndCancelsInFlight() = runBlocking {
        val vm = NovelLoginViewModel()
        vm.initOnce(isLoggedIn = true)
        vm.closeRequested = true
        vm.busy = true
        vm.message = "登录失败"
        vm.v2StateJson = """{"version":2}"""
        vm.fields = listOf(LegadoLogin.Field(name = "账号", type = "text"))
        vm.values["账号"] = "someone"
        vm.fieldErrors["账号"] = "不能为空"
        vm.formStarted = true

        val gate = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val job = vm.scope.launch {
            try {
                gate.await()
            } catch (e: CancellationException) {
                cancelled.complete(Unit)
                throw e
            }
        }

        vm.resetOnClose()

        withTimeout(5_000) { cancelled.await() }
        job.join()
        assertTrue("in-flight login action must be cancelled on close", job.isCancelled)
        assertFalse("closeRequested must be cleared so the next open does not close itself", vm.closeRequested)
        assertFalse(vm.busy)
        assertNull(vm.message)
        assertEquals("{}", vm.v2StateJson)
        assertTrue(vm.fields.isEmpty())
        assertTrue(vm.fieldErrors.isEmpty())
        assertFalse(vm.formStarted)
        // resetOnClose does not clear the entered values or the logged-in flag; pin that contract.
        assertEquals("someone", vm.values["账号"])
        assertTrue(vm.loggedIn)
    }

    @Test
    fun initOnceOnlyFirstCallWins() {
        val vm = NovelLoginViewModel()
        vm.initOnce(isLoggedIn = true)
        vm.initOnce(isLoggedIn = false)
        assertTrue(vm.loggedIn)
    }
}

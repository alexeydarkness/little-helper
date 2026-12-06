package ru.littlehelper.app.ui.auth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegisterUiStateTest {
    private fun birthday(age: Long) = java.time.LocalDate.now(java.time.ZoneOffset.UTC).minusYears(age)
        .format(RegisterUiState.birthDateFormat)

    @Test
    fun minorCanEnterAccountDetailsOnlyAfterApproval() {
        val state = RegisterUiState(birthDate = birthday(15), minimumUnassistedAge = 16, consentTicket = "pending")
        assertTrue(state.needsParentalConsent)
        assertFalse(state.canEnterAccountDetails)
        assertTrue(state.copy(consentApproved = true).canEnterAccountDetails)
    }

    @Test
    fun ageAtTheConfiguredThresholdCanContinueWithoutConsent() {
        val state = RegisterUiState(birthDate = birthday(16))
        assertFalse(state.canEnterAccountDetails)
        assertTrue(state.copy(minimumUnassistedAge = 16).canEnterAccountDetails)
    }
}

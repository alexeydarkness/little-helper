package ru.littlehelper.app.ui.auth

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AuthValidationTest {
    @Test
    fun newEmailRequiresValidLocalPartAndDomain() {
        assertNull(AuthValidation.email(" First.Last+tag@Example.ru "))
        assertNotNull(AuthValidation.email("first..last@example.ru"))
        assertNotNull(AuthValidation.email("name@example..ru"))
        assertNotNull(AuthValidation.email("name@-example.ru"))
        assertNull(AuthValidation.loginEmail("legacy@localhost"))
    }

    @Test
    fun phoneAcceptsOptionalValueAndUsualSeparatorsButRejectsCorruptInput() {
        assertNull(AuthValidation.phone(""))
        assertNull(AuthValidation.phone("+7 (900) 123-45-67"))
        assertNull(AuthValidation.phone("89001234567"))
        assertNotNull(AuthValidation.phone("+7 (900 123-45-67"))
        assertNotNull(AuthValidation.phone("9+001234567"))
        assertNotNull(AuthValidation.phone("9001234567abc"))
    }
}

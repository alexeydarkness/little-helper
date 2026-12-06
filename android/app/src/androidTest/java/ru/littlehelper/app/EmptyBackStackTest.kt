package ru.littlehelper.app

import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Rule
import org.junit.Test
import ru.littlehelper.app.data.AppRepository
import ru.littlehelper.app.navigation.AppNavHost
import ru.littlehelper.app.navigation.Routes
import ru.littlehelper.app.ui.theme.LittleHelperTheme

class EmptyBackStackTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun restoresLoginWhenTheLastScreenIsPopped() {
        AppRepository.get(InstrumentationRegistry.getInstrumentation().targetContext).logout()
        lateinit var controller: NavHostController
        compose.setContent {
            val navController = rememberNavController()
            SideEffect { controller = navController }
            LittleHelperTheme { AppNavHost(navController) }
        }

        compose.onNodeWithText("Войти").assertIsDisplayed()
        val initialEntry = compose.runOnIdle { controller.currentBackStackEntry }

        compose.runOnIdle { controller.popBackStack() }

        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(Routes.LOGIN, controller.currentDestination?.route)
            assertNotSame(initialEntry, controller.currentBackStackEntry)
        }
        compose.onNodeWithText("Войти").assertIsDisplayed()
    }
}

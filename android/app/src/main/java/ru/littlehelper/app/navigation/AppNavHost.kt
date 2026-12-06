package ru.littlehelper.app.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.yield
import ru.littlehelper.app.data.AppRepository
import ru.littlehelper.app.ui.auth.LoginScreen
import ru.littlehelper.app.ui.auth.RegisterScreen
import ru.littlehelper.app.ui.auth.ResetPasswordScreen
import ru.littlehelper.app.ui.auth.VerifyEmailScreen
import ru.littlehelper.app.ui.connections.ConnectionsScreen
import ru.littlehelper.app.ui.home.HomeScreen
import ru.littlehelper.app.ui.profile.ProfileScreen
import ru.littlehelper.app.ui.search.UserSearchScreen
import ru.littlehelper.app.ui.shop.ShopScreen

object Routes {
    const val ROOT = "little-helper"
    const val VERIFY_EMAIL = "verify-email?email={email}"
    const val LOGIN = "login"
    const val RESET_PASSWORD = "reset-password?email={email}"
    const val REGISTER = "register"
    const val HOME = "home"
    const val PROFILE = "profile"
    const val SEARCH = "search/{isTutor}"
    const val SHOP = "shop"
    const val CONNECTIONS = "connections/{isTutor}"
}

private fun verificationRoute(email: String) = "verify-email?email=${Uri.encode(email.trim())}"

@Composable
fun AppNavHost(navController: NavHostController = rememberNavController()) {
    val context = LocalContext.current
    val repository = remember { AppRepository.get(context) }
    val startDestination = remember { if (repository.hasSession()) Routes.HOME else Routes.LOGIN }

    val goHome = {
        navController.navigate(Routes.HOME) {
            popUpTo(Routes.ROOT)
            launchSingleTop = true
        }
    }
    val goLogin = {
        repository.logout()
        navController.navigate(Routes.LOGIN) {
            popUpTo(Routes.ROOT)
            launchSingleTop = true
        }
    }
    val recoverScreen = {
        if (repository.hasSession()) goHome() else goLogin()
    }
    val goBack = {
        if (navController.previousBackStackEntry == null || !navController.popBackStack()) {
            recoverScreen()
        }
    }

    NavHost(navController = navController, startDestination = startDestination, route = Routes.ROOT) {
        composable(Routes.LOGIN) {
            LoginScreen(
                onLoggedIn = goHome,
                onRegisterClick = { navController.navigate(Routes.REGISTER) },
                onVerifyEmail = { email -> navController.navigate(verificationRoute(email)) },
                onForgotPassword = { email -> navController.navigate("reset-password?email=${Uri.encode(email.trim())}") },
            )
        }
        composable(Routes.REGISTER) {
            RegisterScreen(
                onRegistered = goHome,
                onVerificationRequired = { email ->
                    navController.navigate(verificationRoute(email)) {
                        popUpTo(Routes.REGISTER) { inclusive = true }
                    }
                },
                onLoginClick = goBack,
            )
        }
        composable(
            Routes.VERIFY_EMAIL,
            arguments = listOf(navArgument("email") {
                type = NavType.StringType
                defaultValue = ""
            }),
        ) {
            VerifyEmailScreen(onVerified = goHome, onBack = goLogin)
        }
        composable(
            Routes.RESET_PASSWORD,
            arguments = listOf(navArgument("email") {
                type = NavType.StringType
                defaultValue = ""
            }),
        ) {
            ResetPasswordScreen(onBack = goBack, onCompleted = goLogin)
        }
        composable(Routes.HOME) {
            HomeScreen(
                onProfile = { navController.navigate(Routes.PROFILE) },
                onLogout = goLogin,
                onSearch = { isTutor -> navController.navigate("search/$isTutor") },
                onShop = { navController.navigate(Routes.SHOP) },
                onConnections = { isTutor -> navController.navigate("connections/$isTutor") },
            )
        }
        composable(Routes.PROFILE) {
            ProfileScreen(
                onBack = goBack,
                onSessionExpired = goLogin,
                onVerifyNewEmail = { email ->
                    goLogin()
                    navController.navigate(verificationRoute(email))
                },
            )
        }
        composable(Routes.SEARCH, arguments = listOf(navArgument("isTutor") { type = NavType.BoolType })) { entry ->
            UserSearchScreen(
                isTutor = entry.arguments?.getBoolean("isTutor") == true,
                onBack = goBack,
                onSessionExpired = goLogin,
            )
        }
        composable(Routes.SHOP) {
            ShopScreen(onBack = goBack, onSessionExpired = goLogin)
        }
        composable(Routes.CONNECTIONS, arguments = listOf(navArgument("isTutor") { type = NavType.BoolType })) { entry ->
            val isTutor = entry.arguments?.getBoolean("isTutor") == true
            ConnectionsScreen(
                isTutor = isTutor,
                onBack = goBack,
                onFind = { navController.navigate("search/$isTutor") },
                onSessionExpired = goLogin,
            )
        }
    }

    LaunchedEffect(navController, repository) {
        val navigator = navController.navigatorProvider.getNavigator(ComposeNavigator::class.java)
        navigator.backStack.collect { entries ->
            if (entries.isEmpty()) {
                // Let Navigation finish any in-progress synchronous pop-and-navigate operation.
                yield()
                if (navController.currentDestination == null) recoverScreen()
            }
        }
    }
}

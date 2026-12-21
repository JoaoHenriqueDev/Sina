package br.ia.sina.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.ia.sina.ui.elder.ElderHomeScreen
import br.ia.sina.ui.elder.PAID_STEPS
import br.ia.sina.ui.elder.PaidScreen
import br.ia.sina.ui.navigation.Routes
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PaidNavigationTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun botaoVermelhoAbreOPassoAPassoEVolta() {
        compose.setContent {
            val nav = rememberNavController()
            NavHost(nav, startDestination = Routes.ELDER_HOME) {
                composable(Routes.ELDER_HOME) {
                    ElderHomeScreen(
                        onOpenAlert = {}, onOpenSettings = {}, onLinkGuardian = {}, onEnableAccess = {},
                        onPaid = { nav.navigate(Routes.ELDER_PAID) }, onCheck = {},
                    )
                }
                composable(Routes.ELDER_PAID) { PaidScreen(onBack = { nav.popBackStack() }) }
            }
        }

        compose.onNodeWithText("Fiz um Pix e acho que foi golpe").performScrollTo().performClick()

        compose.onNodeWithText("Calma. Faça isto agora.").assertIsDisplayed()
        for ((title, _) in PAID_STEPS) compose.onNodeWithText(title).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Avisar minha família").performScrollTo().assertIsEnabled()

        compose.onNodeWithContentDescription("Voltar").performClick()
        compose.onNodeWithText("Fiz um Pix e acho que foi golpe").assertExists()
    }
}

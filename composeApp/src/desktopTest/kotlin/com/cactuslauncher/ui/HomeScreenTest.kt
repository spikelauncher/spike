package com.cactuslauncher.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.cactuslauncher.model.LauncherBuild
import com.cactuslauncher.theme.AppFontProvider
import com.cactuslauncher.ui.screens.HomeScreen
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals

class HomeScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun largeBuildListLoadsRowsOnDemandAndSupportsSearchAndSelection() {
        val builds = (1..120).map { LauncherBuild("build-$it", "Сборка $it", "1.21.5", "Fabric", "сегодня") }
        var selected: String? = null
        compose.setContent {
            AppFontProvider {
                Box(Modifier.requiredSize(1040.dp, 700.dp)) {
                    HomeScreen(builds, {}, emptyList(), { null }, {}, { selected = it.id })
                }
            }
        }

        compose.onNodeWithText("Сборка 120").assertDoesNotExist()
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToIndex(42)
        compose.onNodeWithText("Сборка 120").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals("build-120", selected) }

        list.performScrollToIndex(0)
        compose.onNode(hasSetTextAction()).performTextInput("Сборка 119")
        compose.onNode(hasText("Сборка 119") and !hasSetTextAction()).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals("build-119", selected) }
        compose.onNodeWithText("Сборка 120").assertDoesNotExist()
    }
}

package com.cactuslauncher.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.cactuslauncher.model.LauncherBuild
import com.cactuslauncher.theme.AppFontProvider
import com.cactuslauncher.ui.screens.BuildLogsScreen
import org.junit.Rule
import org.junit.Test

class BuildLogsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun liveLinesKeepTheirTextAndOnlyLogHeadersSetSeverity() {
        val lines = mutableStateListOf("Dependency error details")
        compose.setContent {
            AppFontProvider {
                Box(Modifier.requiredSize(1040.dp, 700.dp)) {
                    BuildLogsScreen(LauncherBuild("id", "Build", "1.21.1", "Fabric", "сегодня"), lines,
                        loading = false, error = null, diagnosis = null, diagnosisLoading = false,
                        recoveryBusy = false, recoveryMessage = null, onBack = {}, onTryRecovery = {}, onOpenFile = {})
                }
            }
        }

        compose.onNodeWithText("Dependency error details").assertIsDisplayed()
        compose.runOnIdle { lines.add("[12:30:45] [main/ERROR]: Multiplayer is disabled.") }
        compose.onNodeWithText("Multiplayer is disabled.").assertIsDisplayed()
        compose.onNodeWithText("Ошибки").performClick()
        compose.onNodeWithText("Multiplayer is disabled.").assertIsDisplayed()
        compose.onNodeWithText("Dependency error details").assertDoesNotExist()
    }
}

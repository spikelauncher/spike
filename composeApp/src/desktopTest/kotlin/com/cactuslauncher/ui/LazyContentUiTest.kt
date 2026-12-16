package com.cactuslauncher.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import com.cactuslauncher.model.InstalledResourcePack
import com.cactuslauncher.model.LauncherBuild
import com.cactuslauncher.model.NewsArticle
import com.cactuslauncher.model.NewsBlock
import com.cactuslauncher.theme.AppFontProvider
import com.cactuslauncher.ui.screens.BuildManageScreen
import com.cactuslauncher.ui.screens.NewsReader
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LazyContentUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun readerLoadsAnImageWhenItsSectionIsReached() {
        val banners = (1..12).map { "banner-$it" }
        val requested = mutableSetOf<String>()
        val article = NewsArticle("test", "News", "Article", "Summary", "", "", false, false,
            banners, listOf(NewsBlock("Article ending", "Text")), emptyList())
        compose.setContent {
            AppFontProvider {
                Box(Modifier.requiredSize(1040.dp, 700.dp)) {
                    NewsReader(article, { requested.add(it); null }, {})
                }
            }
        }
        compose.onNodeWithText("Article").assertIsDisplayed()
        compose.runOnIdle {
            assertTrue(banners.first() in requested)
            assertFalse(banners.last() in requested)
        }
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToIndex(banners.size)
        compose.runOnIdle { assertTrue(banners.last() in requested) }
        compose.onNodeWithText("Article ending").assertIsDisplayed()
    }

    @Test
    fun resourcePacksComposeAsTheListScrolls() {
        val packs = (1..100).map { InstalledResourcePack("pack-$it.zip", "Pack $it", "Description", false) }
        val build = LauncherBuild("build-id", "Test build", "1.21.5", "Fabric", "today", installed = true)
        compose.setContent {
            AppFontProvider {
                Box(Modifier.requiredSize(1040.dp, 700.dp)) {
                    BuildManageScreen(build, resourcePacks = packs, onBack = {}, onPlay = {}, onNewBuild = {})
                }
            }
        }
        compose.onNodeWithText("Ресурспаки").performClick()
        compose.onNodeWithText("Pack 1").assertIsDisplayed()
        compose.onNodeWithText("Pack 100").assertDoesNotExist()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(packs.lastIndex)
        compose.onNodeWithText("Pack 100").assertIsDisplayed()
    }
}

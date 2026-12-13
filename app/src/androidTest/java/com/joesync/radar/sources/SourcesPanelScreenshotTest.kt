package com.joesync.radar.sources

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.joesync.radar.ui.theme.JoeSyncRadarTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SourcesPanelScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun renderSourcesRegistryPreviewAndSaveScreenshot() {
        val sampleSources = listOf(
            RadarSource(
                id = "preview-reddit",
                name = "Reddit public discussions",
                actorId = "preview/reddit-actor",
                platform = "Reddit",
                purpose = "Find public requests for help and operational pain.",
                countries = listOf("US", "GB", "DE", "FR", "NL"),
                configurationStatus = "Valid",
                testStatus = "Not Tested",
                enabled = true,
                maxItemsPerRun = 50,
                pricingModel = "per_result",
                maxRunCostUsd = "0.25",
                manualCostApprovalRequired = true
            ),
            RadarSource(
                id = "preview-hackernews",
                name = "Hacker News",
                actorId = "preview/hn-actor",
                platform = "Hacker News",
                purpose = "Find founder discussions and startup problems.",
                countries = listOf("US", "GB"),
                configurationStatus = "Valid",
                testStatus = "Not Tested",
                enabled = true,
                maxItemsPerRun = 30,
                pricingModel = "compute_units",
                maxRunCostUsd = "0.10",
                manualCostApprovalRequired = true
            )
        )

        composeRule.setContent {
            JoeSyncRadarTheme(darkTheme = true) {
                Column {
                    Text(
                        text = "PREVIEW · SAMPLE DATA · NOT LIVE",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(16.dp)
                    )
                    SourcesPanel(
                        state = SourceRegistryUiState(sources = sampleSources),
                        onRefresh = {},
                        onInspectLiveSchemas = {},
                        onBack = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        val bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()
        val output = File(
            InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            "sources-preview.png"
        )
        FileOutputStream(output).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        assertTrue(output.exists() && output.length() > 0L)
    }
}

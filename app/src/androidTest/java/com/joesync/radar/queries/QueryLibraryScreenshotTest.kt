package com.joesync.radar.queries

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

class QueryLibraryScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun renderQueryLibraryPreviewAndSaveScreenshot() {
        val sampleState = QueryLibraryUiState(
            queries = listOf(
                SavedSearchQuery(
                    id = "preview-query-1",
                    name = "US — Remote virtual assistant roles",
                    category = "Job: Virtual Assistance",
                    platform = "LinkedIn",
                    searchPhrase = "remote virtual assistant hiring",
                    keywords = listOf("remote", "virtual assistant", "executive assistant"),
                    countryCode = "US",
                    countryName = "United States",
                    maxResults = 25,
                    priority = "high",
                    isActive = false,
                    approvalStatus = "pending",
                    actorId = "",
                    apifyActorId = "",
                    targetCountries = emptyList()
                )
            ),
            countries = listOf(
                QueryCountry("US", "United States"),
                QueryCountry("GB", "United Kingdom"),
                QueryCountry("DE", "Germany"),
                QueryCountry("FR", "France"),
                QueryCountry("NL", "Netherlands")
            ),
            sources = listOf(
                QuerySourceOption(
                    actorId = "preview/linkedin-jobs",
                    name = "LinkedIn Jobs",
                    platform = "LinkedIn",
                    purpose = "Public job opportunity discovery",
                    countries = listOf("US", "GB", "DE", "FR", "NL"),
                    testStatus = "Not Tested"
                )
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
                    QueryLibraryPanel(
                        state = sampleState,
                        onRefresh = {},
                        onBack = {},
                        onCreate = {},
                        onAssignSource = { _, _, _ -> },
                        onSetActive = { _, _ -> },
                        onDelete = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        val bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()
        val output = File(
            InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            "query-library-preview.png"
        )
        FileOutputStream(output).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        assertTrue(output.exists() && output.length() > 0L)
    }
}

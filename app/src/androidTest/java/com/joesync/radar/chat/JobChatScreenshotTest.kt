package com.joesync.radar.chat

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

class JobChatScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun renderChatFirstExperienceAndSaveScreenshot() {
        val sampleState = JobChatUiState(
            messages = listOf(
                ChatMessage(
                    id = "preview-welcome",
                    role = "assistant",
                    content = "Hi! Tell me what kind of work you're looking for and where you can work from."
                ),
                ChatMessage(
                    id = "preview-user",
                    role = "user",
                    content = "I'm looking for remote virtual assistant or data-entry work."
                ),
                ChatMessage(
                    id = "preview-assistant",
                    role = "assistant",
                    content = "Got it. Which countries are you eligible to work from?"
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
                    JobChatPanel(
                        state = sampleState,
                        onDraftChange = {},
                        onSend = {},
                        onSuggestedPrompt = {},
                        onToggleSource = { _, _ -> },
                        onApproveSources = {},
                        onExecuteApproved = {},
                        onCollectResults = {},
                        onSaveOpportunity = {},
                        onRejectOpportunity = {},
                        onUpdateOpportunityStage = { _, _ -> },
                        onOpenSavedJobs = {},
                        onOpenOverview = {},
                        onOpenSources = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        val bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()
        val output = File(
            InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            "chat-preview.png"
        )
        FileOutputStream(output).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        assertTrue(output.exists() && output.length() > 0L)
    }
}

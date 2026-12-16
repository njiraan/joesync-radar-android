package com.joesync.radar

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.joesync.radar.auth.AuthUiState
import com.joesync.radar.chat.ChatMessage
import com.joesync.radar.chat.JobChatUiState
import com.joesync.radar.saved.ApplicationDraftsUiState
import com.joesync.radar.saved.SavedJobsUiState
import com.joesync.radar.dashboard.RadarDashboardUiState
import com.joesync.radar.onboarding.WorkspaceOnboardingUiState
import com.joesync.radar.sources.SourceRegistryUiState
import com.joesync.radar.queries.QueryLibraryUiState
import com.joesync.radar.providers.ProviderSettingsUiState
import com.joesync.radar.profile.CandidateProfileUiState
import com.joesync.radar.cv.CvWorkspaceUiState
import com.joesync.radar.ui.theme.JoeSyncRadarTheme
import org.junit.Rule
import org.junit.Test

class NavigationAcceptanceTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun chatRemainsAvailableAcrossOverviewSourcesAndQueryLibraryNavigation() {
        val preservedMessage = "Keep this conversation while I review the sources."
        val chatState = JobChatUiState(
            messages = listOf(
                ChatMessage(
                    id = "persisted-preview-message",
                    role = "assistant",
                    content = preservedMessage
                )
            )
        )

        val restorationTester = StateRestorationTester(composeRule)
        restorationTester.setContent {
            var activePage by rememberSaveable { mutableStateOf("chat") }

            JoeSyncRadarTheme(darkTheme = true) {
                JoeSyncRadarRoot(
                    state = AuthUiState(initialized = true, signedIn = true),
                    dashboardState = RadarDashboardUiState(),
                    onboardingState = WorkspaceOnboardingUiState(isLoading = false, completed = true),
                    sourcesState = SourceRegistryUiState(),
                    chatState = chatState,
                    savedJobsState = SavedJobsUiState(),
                    applicationDraftsState = ApplicationDraftsUiState(),
                    queryLibraryState = QueryLibraryUiState(),
                    providerSettingsState = ProviderSettingsUiState(),
                    candidateProfileState = CandidateProfileUiState(),
                    cvWorkspaceState = CvWorkspaceUiState(),
                    selectedSavedJob = null,
                    activePage = activePage,
                    darkMode = true,
                    onToggleTheme = {},
                    onPasswordSignIn = { _, _ -> },
                    onEmailCodeSignIn = {},
                    onSignUp = { _, _ -> },
                    onOAuthSignIn = {},
                    onVerify = {},
                    onSelectSignUp = {},
                    onSignOut = {},
                    onRefreshDashboard = {},
                    onOpenDashboard = { activePage = "dashboard" },
                    onOpenQueryLibrary = { activePage = "queries" },
                    onOpenProviderSettings = {},
                    onRefreshProviderSettings = {},
                    onTestProviderKey = { _, _ -> },
                    onSaveProviderKey = { _, _, _ -> },
                    onDisableProvider = {},
                    onOpenCandidateProfile = { activePage = "profile" },
                    onRefreshCandidateProfile = {},
                    onUpdateCandidateProfile = {},
                    onUpdateExplicitPreferences = {},
                    onSaveCandidateProfile = {},
                    onResetLearnedPreferences = {},
                    onBackFromQueryLibrary = { activePage = "dashboard" },
                    onRefreshQueryLibrary = {},
                    onCreateQuery = {},
                    onAssignQuerySource = { _, _, _ -> },
                    onSetQueryActive = { _, _ -> },
                    onDeleteQuery = {},
                    onOpenChat = { activePage = "chat" },
                    onUpdateChatDraft = {},
                    onSendChat = {},
                    onSuggestedChatPrompt = {},
                    onToggleChatSource = { _, _ -> },
                    onApproveChatSources = {},
                    onExecuteApprovedSearch = {},
                    onCollectSearchResults = {},
                    onSaveOpportunity = {},
                    onRejectOpportunity = {},
                    onUpdateOpportunityStage = { _, _ -> },
                    onOpenSavedJobs = { activePage = "saved" },
                    onBackFromSavedJobs = { activePage = "chat" },
                    onRefreshSavedJobs = {},
                    onUpdateSavedJobStage = { _, _ -> },
                    onOpenApplicationDrafts = { activePage = "drafts" },
                    onBackFromApplicationDrafts = { activePage = "saved" },
                    onRefreshApplicationDrafts = {},
                    onSaveApplicationDraft = { _, _, _, _ -> },
                    onOpenSources = { activePage = "sources" },
                    onBackFromSources = { activePage = "dashboard" },
                    onRefreshSources = {},
                    onInspectLiveSchemas = {},
                    onUpdateOnboardingForm = {},
                    onSaveOnboarding = {},
                    onRetryOnboarding = {},
                    onNavigate = { activePage = it },
                    onCvTitleChange = {},
                    onCvLabelChange = {},
                    onCvNotesChange = {},
                    onCvJobTitleChange = {},
                    onCvCompanyChange = {},
                    onCvJobDescriptionChange = {},
                    onCvLetterSubjectChange = {},
                    onCvLetterBodyChange = {},
                    onCvSelectDocument = {},
                    onCvSelectVersion = {},
                    onCvEditorContentChange = {},
                    onCvSaveEditedVersion = {},
                    onCvImportSource = {},
                    onCvGenerate = {},
                    onCvSaveVersion = {},
                    onCvTailor = {},
                    onCvGenerateLetter = {},
                    onCvSaveLetter = {},
                    onCvLoad = {},
                    onUploadAvatar = {},
                    onUploadCvPortrait = {},
                    onCvExportPdf = {},
                    onCvExportDocx = {}
                )
            }
        }

        composeRule.onNodeWithText(preservedMessage).assertExists()

        // Discover must be a real opportunity feed, not a second instance of chat.
        composeRule.onNodeWithText("Discover").performClick()
        composeRule.onNodeWithText("No live listings yet").assertExists()
        composeRule.onNodeWithText("Ask JoeSync to search").performScrollTo().performClick()
        composeRule.onNodeWithText(preservedMessage).assertExists()

        composeRule.onNodeWithContentDescription("Open navigation menu").performClick()
        composeRule.onNodeWithText("Overview").performClick()
        composeRule.onNodeWithText("Your Radar").assertExists()

        composeRule.onNodeWithText("Discovery sources").performClick()
        composeRule.onNodeWithText("Discovery Sources").assertExists()

        // Simulate Android saving and restoring Compose state during activity recreation.
        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText("Discovery Sources").assertExists()

        composeRule.onNodeWithText("Back to dashboard").performClick()
        composeRule.onNodeWithText("Your Radar").assertExists()

        composeRule.onNodeWithText("Query Library").performClick()
        composeRule.onNodeWithText("Query Library").assertExists()
        composeRule.onNodeWithText("Back to dashboard").performClick()
        composeRule.onNodeWithText("Your Radar").assertExists()

        composeRule.onNodeWithText("My CVs").performClick()
        composeRule.onNodeWithText("Create a cover letter").performScrollTo().performClick()
        composeRule.onNodeWithText("Cover letter creator").assertExists()
        composeRule.onNodeWithText("Generate cover letter").assertExists()

        composeRule.onNodeWithText("Applications").performClick()
        composeRule.onNodeWithText("Applications").assertExists()

        composeRule.onNodeWithText("Back to assistant").performClick()
        composeRule.onNodeWithText(preservedMessage).assertExists()

        composeRule.onNodeWithText(preservedMessage).assertExists()
    }
}

package com.joesync.radar

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.clerk.api.Clerk
import com.clerk.api.sso.OAuthProvider
import com.joesync.radar.auth.AuthUiState
import com.joesync.radar.auth.AuthViewModel
import com.joesync.radar.chat.JobChatPanel
import com.joesync.radar.chat.JobDiscoveryPanel
import com.joesync.radar.chat.JobChatUiState
import com.joesync.radar.chat.JobChatViewModel
import com.joesync.radar.dashboard.DashboardPanel
import com.joesync.radar.dashboard.RadarDashboardUiState
import com.joesync.radar.dashboard.RadarDashboardViewModel
import com.joesync.radar.onboarding.WorkspaceOnboardingForm
import com.joesync.radar.onboarding.WorkspaceOnboardingPanel
import com.joesync.radar.onboarding.WorkspaceOnboardingUiState
import com.joesync.radar.onboarding.WorkspaceOnboardingViewModel
import com.joesync.radar.sources.SourceRegistryUiState
import com.joesync.radar.sources.SourceRegistryViewModel
import com.joesync.radar.sources.SourcesPanel
import com.joesync.radar.saved.SavedJobsPanel
import com.joesync.radar.saved.SavedJobsViewModel
import com.joesync.radar.saved.SavedJobsUiState
import com.joesync.radar.saved.ApplicationDraftsPanel
import com.joesync.radar.saved.ApplicationDraftsViewModel
import com.joesync.radar.saved.ApplicationDraftsUiState
import com.joesync.radar.queries.QueryLibraryPanel
import com.joesync.radar.queries.QueryLibraryUiState
import com.joesync.radar.queries.QueryLibraryViewModel
import com.joesync.radar.queries.NewSearchQuery
import com.joesync.radar.providers.ProviderSettingsPanel
import com.joesync.radar.providers.ProviderSettingsViewModel
import com.joesync.radar.providers.ProviderSettingsUiState
import com.joesync.radar.profile.CandidateProfile
import com.joesync.radar.profile.JobPreferences
import com.joesync.radar.profile.CandidateProfileUiState
import com.joesync.radar.profile.CandidateProfilePanel
import com.joesync.radar.profile.CandidateProfileViewModel
import com.joesync.radar.ui.theme.JoeSyncRadarTheme
import com.joesync.radar.cv.CvWorkspaceViewModel
import com.joesync.radar.cv.CvWorkspaceUiState
import com.joesync.radar.cv.CvWorkspacePanel
import com.joesync.radar.cv.CvExportFormat
import com.joesync.radar.settings.SettingsPanel
import com.joesync.radar.navigation.RadarBottomNavigation

class MainActivity : ComponentActivity() {
    private val authViewModel: AuthViewModel by viewModels()
    private val dashboardViewModel: RadarDashboardViewModel by viewModels()
    private val onboardingViewModel: WorkspaceOnboardingViewModel by viewModels()
    private val sourcesViewModel: SourceRegistryViewModel by viewModels()
    private val chatViewModel: JobChatViewModel by viewModels()
    private val savedJobsViewModel: SavedJobsViewModel by viewModels()
    private val applicationDraftsViewModel: ApplicationDraftsViewModel by viewModels()
    private val queryLibraryViewModel: QueryLibraryViewModel by viewModels()
    private val providerSettingsViewModel: ProviderSettingsViewModel by viewModels()
    private val candidateProfileViewModel: CandidateProfileViewModel by viewModels()
    private val cvWorkspaceViewModel: CvWorkspaceViewModel by viewModels()

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.data?.let { callbackUri ->
            lifecycleScope.launch {
                Clerk.auth.handle(callbackUri)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent?.data?.let { callbackUri ->
            lifecycleScope.launch {
                Clerk.auth.handle(callbackUri)
            }
        }
        enableEdgeToEdge()
    
        setContent {
            var darkMode by rememberSaveable { mutableStateOf(false) }
            val context = LocalContext.current
            val cvSourcePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                uri?.let { cvWorkspaceViewModel.importSource(context, it) }
            }
            val cvPdfExportPicker = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument(CvExportFormat.PDF.mimeType)
            ) { uri ->
                if (uri == null) cvWorkspaceViewModel.cancelPendingExport()
                else cvWorkspaceViewModel.savePendingExport(context, uri)
            }
            val cvDocxExportPicker = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument(CvExportFormat.DOCX.mimeType)
            ) { uri ->
                if (uri == null) cvWorkspaceViewModel.cancelPendingExport()
                else cvWorkspaceViewModel.savePendingExport(context, uri)
            }
            val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                uri?.let { candidateProfileViewModel.uploadProfileImage(context, it) }
            }
            val cvPortraitPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                uri?.let { candidateProfileViewModel.uploadCvPortrait(context, it) }
            }
            val state by authViewModel.uiState.collectAsStateWithLifecycle()
            val dashboardState by dashboardViewModel.uiState.collectAsStateWithLifecycle()
            val onboardingState by onboardingViewModel.uiState.collectAsStateWithLifecycle()
            val sourcesState by sourcesViewModel.uiState.collectAsStateWithLifecycle()
            val chatState by chatViewModel.uiState.collectAsStateWithLifecycle()
            val savedJobsState by savedJobsViewModel.uiState.collectAsStateWithLifecycle()
            val applicationDraftsState by applicationDraftsViewModel.uiState.collectAsStateWithLifecycle()
            val queryLibraryState by queryLibraryViewModel.uiState.collectAsStateWithLifecycle()
            val providerSettingsState by providerSettingsViewModel.uiState.collectAsStateWithLifecycle()
            val candidateProfileState by candidateProfileViewModel.uiState.collectAsStateWithLifecycle()
            val cvWorkspaceState by cvWorkspaceViewModel.uiState.collectAsStateWithLifecycle()
            LaunchedEffect(cvWorkspaceState.pendingExport?.fileName) {
                val pending = cvWorkspaceState.pendingExport ?: return@LaunchedEffect
                when (pending.format) {
                    CvExportFormat.PDF -> cvPdfExportPicker.launch(pending.fileName)
                    CvExportFormat.DOCX -> cvDocxExportPicker.launch(pending.fileName)
                }
            }
            var selectedSavedJob by remember { mutableStateOf<com.joesync.radar.chat.SavedJobOpportunity?>(null) }
            var activePage by rememberSaveable { mutableStateOf("chat") }
            var activeSessionUserId by remember { mutableStateOf<String?>(null) }
            val renderState = if (state.userId != null && state.userId != activeSessionUserId) {
                state.copy(initialized = false)
            } else {
                state
            }

            LaunchedEffect(state.userId) {
                // A direct A -> B account switch must be treated like a full session boundary.
                dashboardViewModel.clearSession()
                onboardingViewModel.clearSession()
                sourcesViewModel.clearSession()
                chatViewModel.clearSession()
                savedJobsViewModel.clearSession()
                applicationDraftsViewModel.clearSession()
                queryLibraryViewModel.clearSession()
                providerSettingsViewModel.clearSession()
                candidateProfileViewModel.clearSession()
                cvWorkspaceViewModel.clearSession()
                selectedSavedJob = null
                activePage = "chat"
                activeSessionUserId = state.userId

                if (state.userId != null) onboardingViewModel.load()
            }
            LaunchedEffect(state.userId, onboardingState.completed) {
                if (state.userId != null && onboardingState.completed) {
                    dashboardViewModel.refresh()
                }
            }

            LaunchedEffect(state.userId, onboardingState.completed) {
                if (state.userId != null && onboardingState.completed) {
                    chatViewModel.loadLatestConversation()
                }
            }
            LaunchedEffect(state.userId, activePage) {
                if (state.userId != null && activePage == "sources") sourcesViewModel.load()
                if (state.userId != null && activePage == "saved") savedJobsViewModel.load()
                if (state.userId != null && activePage == "drafts") selectedSavedJob?.let(applicationDraftsViewModel::load)
                if (state.userId != null && activePage == "queries") queryLibraryViewModel.load()
                if (state.userId != null && activePage == "profile") candidateProfileViewModel.load()
                if (state.userId != null && activePage == "providers") providerSettingsViewModel.load()
                if (state.userId != null && onboardingState.completed && (activePage == "cvs" || activePage.startsWith("cv_") || activePage == "documents" || activePage == "cover_letter")) cvWorkspaceViewModel.load()
            }

            JoeSyncRadarTheme(darkTheme = darkMode) {
                JoeSyncRadarRoot(
                    state = renderState,
                    dashboardState = dashboardState,
                    onboardingState = onboardingState,
                    sourcesState = sourcesState,
                    chatState = chatState,
                    savedJobsState = savedJobsState,
                    applicationDraftsState = applicationDraftsState,
                    queryLibraryState = queryLibraryState,
                    providerSettingsState = providerSettingsState,
                    candidateProfileState = candidateProfileState,
                    cvWorkspaceState = cvWorkspaceState,
                    selectedSavedJob = selectedSavedJob,
                    activePage = activePage,
                    darkMode = darkMode,
                    onToggleTheme = { darkMode = !darkMode },
                    onPasswordSignIn = authViewModel::signInWithPassword,
                    onEmailCodeSignIn = authViewModel::signInWithEmailCode,
                    onSignUp = authViewModel::signUp,
                    onOAuthSignIn = authViewModel::signInWithOAuth,
                    onVerify = authViewModel::verifyEmail,
                    onSelectSignUp = authViewModel::selectSignUp,
                    onSignOut = authViewModel::signOut,
                    onRefreshDashboard = dashboardViewModel::refresh,
                    onOpenDashboard = { activePage = "dashboard" },
                    onOpenQueryLibrary = { activePage = "queries" },
                    onOpenProviderSettings = { activePage = "providers" },
                    onOpenCandidateProfile = { activePage = "profile" },
                    onRefreshCandidateProfile = candidateProfileViewModel::load,
                    onUpdateCandidateProfile = candidateProfileViewModel::updateProfile,
                    onUpdateExplicitPreferences = candidateProfileViewModel::updatePreferences,
                    onSaveCandidateProfile = candidateProfileViewModel::save,
                    onResetLearnedPreferences = candidateProfileViewModel::resetLearnedPreferences,
                    onRefreshProviderSettings = providerSettingsViewModel::load,
                    onTestProviderKey = providerSettingsViewModel::test,
                    onSaveProviderKey = providerSettingsViewModel::save,
                    onDisableProvider = providerSettingsViewModel::disable,
                    onBackFromQueryLibrary = { activePage = "dashboard" },
                    onRefreshQueryLibrary = queryLibraryViewModel::load,
                    onCreateQuery = queryLibraryViewModel::create,
                    onAssignQuerySource = queryLibraryViewModel::assignSource,
                    onSetQueryActive = queryLibraryViewModel::setActive,
                    onDeleteQuery = queryLibraryViewModel::delete,
                    onOpenChat = { activePage = "chat" },
                    onUpdateChatDraft = chatViewModel::updateDraft,
                    onSendChat = { chatViewModel.sendMessage() },
                    onSuggestedChatPrompt = { chatViewModel.sendMessage(it) },
                    onToggleChatSource = chatViewModel::toggleSourceSelection,
                    onApproveChatSources = chatViewModel::approveSelectedSources,
                    onExecuteApprovedSearch = chatViewModel::executeApprovedSearch,
                    onCollectSearchResults = chatViewModel::collectSearchResults,
                    onSaveOpportunity = chatViewModel::saveOpportunity,
                    onRejectOpportunity = chatViewModel::rejectOpportunity,
                    onUpdateOpportunityStage = chatViewModel::updateOpportunityStage,
                    onOpenSavedJobs = { activePage = "saved" },
                    onBackFromSavedJobs = { activePage = "chat" },
                    onRefreshSavedJobs = savedJobsViewModel::load,
                    onUpdateSavedJobStage = savedJobsViewModel::updateStage,
                    onOpenApplicationDrafts = { saved -> selectedSavedJob = saved; activePage = "drafts" },
                    onBackFromApplicationDrafts = { activePage = "saved" },
                    onRefreshApplicationDrafts = { selectedSavedJob?.let(applicationDraftsViewModel::load) },
                    onSaveApplicationDraft = { id, type, subject, body -> selectedSavedJob?.let { applicationDraftsViewModel.save(it, id, type, subject, body) } },
                    onOpenSources = { activePage = "sources" },
                    onBackFromSources = { activePage = "dashboard" },
                    onRefreshSources = sourcesViewModel::load,
                    onInspectLiveSchemas = sourcesViewModel::inspectLiveSchemas,
                    onUpdateOnboardingForm = onboardingViewModel::updateForm,
                    onSaveOnboarding = onboardingViewModel::save,
                    onRetryOnboarding = onboardingViewModel::load,
                    onNavigate = { route -> activePage = if (route == "applications") "saved" else route },
                    onCvTitleChange = cvWorkspaceViewModel::updateTitle,
                    onCvLabelChange = cvWorkspaceViewModel::updateVersionLabel,
                    onCvNotesChange = cvWorkspaceViewModel::updateNotes,
                    onCvJobTitleChange = cvWorkspaceViewModel::updateJobTitle,
                    onCvCompanyChange = cvWorkspaceViewModel::updateCompany,
                    onCvJobDescriptionChange = cvWorkspaceViewModel::updateJobDescription,
                    onCvLetterSubjectChange = cvWorkspaceViewModel::updateCoverLetterSubject,
                    onCvLetterBodyChange = cvWorkspaceViewModel::updateCoverLetterBody,
                    onCvSelectDocument = cvWorkspaceViewModel::selectDocument,
                    onCvSelectVersion = cvWorkspaceViewModel::selectVersion,
                    onCvEditorContentChange = cvWorkspaceViewModel::updateEditorContent,
                    onCvSaveEditedVersion = cvWorkspaceViewModel::saveEditedVersion,
                    onCvImportSource = { cvSourcePicker.launch(arrayOf(
                        "application/pdf",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                    )) },
                    onCvGenerate = cvWorkspaceViewModel::generateCv,
                    onCvSaveVersion = cvWorkspaceViewModel::saveGeneratedVersion,
                    onCvTailor = cvWorkspaceViewModel::tailorCv,
                    onCvGenerateLetter = cvWorkspaceViewModel::generateCoverLetter,
                    onCvSaveLetter = cvWorkspaceViewModel::saveCoverLetter,
                    onCvExportPdf = { cvWorkspaceViewModel.prepareExport(CvExportFormat.PDF) },
                    onCvExportDocx = { cvWorkspaceViewModel.prepareExport(CvExportFormat.DOCX) },
                    onCvLoad = cvWorkspaceViewModel::load,
                    onUploadAvatar = { avatarPicker.launch("image/*") },
                    onUploadCvPortrait = { cvPortraitPicker.launch("image/*") }
                )
            }
        }
    }
}

@Composable
internal fun JoeSyncRadarRoot(
    state: AuthUiState,
    dashboardState: RadarDashboardUiState,
    onboardingState: WorkspaceOnboardingUiState,
    sourcesState: SourceRegistryUiState,
    chatState: JobChatUiState,
    savedJobsState: SavedJobsUiState,
    applicationDraftsState: ApplicationDraftsUiState,
    queryLibraryState: QueryLibraryUiState,
    providerSettingsState: ProviderSettingsUiState,
    candidateProfileState: CandidateProfileUiState,
    cvWorkspaceState: CvWorkspaceUiState,
    selectedSavedJob: com.joesync.radar.chat.SavedJobOpportunity?,
    activePage: String,
    darkMode: Boolean,
    onToggleTheme: () -> Unit,
    onPasswordSignIn: (String, String) -> Unit,
    onEmailCodeSignIn: (String) -> Unit,
    onSignUp: (String, String) -> Unit,
    onOAuthSignIn: (OAuthProvider) -> Unit,
    onVerify: (String) -> Unit,
    onSelectSignUp: (Boolean) -> Unit,
    onSignOut: () -> Unit,
    onRefreshDashboard: () -> Unit,
    onOpenDashboard: () -> Unit,
    onOpenQueryLibrary: () -> Unit,
    onOpenProviderSettings: () -> Unit,
    onRefreshProviderSettings: () -> Unit,
    onTestProviderKey: (String, String) -> Unit,
    onSaveProviderKey: (String, String, String) -> Unit,
    onDisableProvider: (String) -> Unit,
    onOpenCandidateProfile: () -> Unit,
    onRefreshCandidateProfile: () -> Unit,
    onUpdateCandidateProfile: (CandidateProfile) -> Unit,
    onUpdateExplicitPreferences: (JobPreferences) -> Unit,
    onSaveCandidateProfile: () -> Unit,
    onResetLearnedPreferences: () -> Unit,
    onBackFromQueryLibrary: () -> Unit,
    onRefreshQueryLibrary: () -> Unit,
    onCreateQuery: (NewSearchQuery) -> Unit,
    onAssignQuerySource: (String, String, String) -> Unit,
    onSetQueryActive: (String, Boolean) -> Unit,
    onDeleteQuery: (String) -> Unit,
    onOpenChat: () -> Unit,
    onUpdateChatDraft: (String) -> Unit,
    onSendChat: () -> Unit,
    onSuggestedChatPrompt: (String) -> Unit,
    onToggleChatSource: (String, Boolean) -> Unit,
    onApproveChatSources: () -> Unit,
    onExecuteApprovedSearch: () -> Unit,
    onCollectSearchResults: () -> Unit,
    onSaveOpportunity: (com.joesync.radar.chat.JobOpportunity) -> Unit,
    onRejectOpportunity: (com.joesync.radar.chat.JobOpportunity) -> Unit,
    onUpdateOpportunityStage: (com.joesync.radar.chat.JobOpportunity, String) -> Unit,
    onOpenSavedJobs: () -> Unit,
    onBackFromSavedJobs: () -> Unit,
    onRefreshSavedJobs: () -> Unit,
    onUpdateSavedJobStage: (com.joesync.radar.chat.SavedJobOpportunity, String) -> Unit,
    onOpenApplicationDrafts: (com.joesync.radar.chat.SavedJobOpportunity) -> Unit,
    onBackFromApplicationDrafts: () -> Unit,
    onRefreshApplicationDrafts: () -> Unit,
    onSaveApplicationDraft: (String?, String, String, String) -> Unit,
    onOpenSources: () -> Unit,
    onBackFromSources: () -> Unit,
    onRefreshSources: () -> Unit,
    onInspectLiveSchemas: () -> Unit,
    onUpdateOnboardingForm: (WorkspaceOnboardingForm) -> Unit,
    onSaveOnboarding: () -> Unit,
    onRetryOnboarding: () -> Unit,
    onNavigate: (String) -> Unit,
    onCvTitleChange: (String) -> Unit,
    onCvLabelChange: (String) -> Unit,
    onCvNotesChange: (String) -> Unit,
    onCvJobTitleChange: (String) -> Unit,
    onCvCompanyChange: (String) -> Unit,
    onCvJobDescriptionChange: (String) -> Unit,
    onCvLetterSubjectChange: (String) -> Unit,
    onCvLetterBodyChange: (String) -> Unit,
    onCvSelectDocument: (String) -> Unit,
    onCvSelectVersion: (String) -> Unit,
    onCvEditorContentChange: (String) -> Unit,
    onCvSaveEditedVersion: () -> Unit,
    onCvImportSource: () -> Unit,
    onCvGenerate: () -> Unit,
    onCvSaveVersion: () -> Unit,
    onCvTailor: () -> Unit,
    onCvGenerateLetter: () -> Unit,
    onCvSaveLetter: () -> Unit,
    onCvExportPdf: () -> Unit,
    onCvExportDocx: () -> Unit,
    onCvLoad: () -> Unit,
    onUploadAvatar: () -> Unit,
    onUploadCvPortrait: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (state.signedIn && onboardingState.completed) {
                    RadarBottomNavigation(
                        selectedRoute = when {
                            activePage.startsWith("cv_") || activePage == "cover_letter" || activePage == "documents" -> "cvs"
                            activePage == "settings" || activePage == "providers" -> "profile"
                            else -> activePage
                        },
                        onNavigate = onNavigate
                    )
                }
            }
        ) { scaffoldPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(scaffoldPadding)
                .safeDrawingPadding()
                .then(
                    if (state.signedIn && activePage in listOf("chat", "discover")) {
                        Modifier
                    } else {
                        Modifier.verticalScroll(rememberScrollState())
                    }
                )
                .padding(
                    horizontal = if (state.signedIn && activePage in listOf("chat", "discover")) 0.dp else 24.dp,
                    vertical = if (state.signedIn && activePage in listOf("chat", "discover")) 0.dp else 20.dp
                ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!(state.signedIn && activePage in listOf("chat", "discover"))) {
                TextButton(onClick = onToggleTheme, modifier = Modifier.align(Alignment.End)) {
                    Text(if (darkMode) "Switch to light mode" else "Switch to dark mode")
                }
                Spacer(Modifier.height(28.dp))
                BrandHeader()
                Spacer(Modifier.height(32.dp))
            }
            when {
                !state.initialized -> LoadingPanel()
                state.signedIn && onboardingState.completed && activePage == "chat" -> JobChatPanel(
                    state = chatState,
                    onDraftChange = onUpdateChatDraft,
                    onSend = onSendChat,
                    onSuggestedPrompt = onSuggestedChatPrompt,
                    onToggleSource = onToggleChatSource,
                    onApproveSources = onApproveChatSources,
                    onExecuteApproved = onExecuteApprovedSearch,
                    onCollectResults = onCollectSearchResults,
                    onSaveOpportunity = onSaveOpportunity,
                    onRejectOpportunity = onRejectOpportunity,
                    onUpdateOpportunityStage = onUpdateOpportunityStage,
                    onOpenSavedJobs = onOpenSavedJobs,
                    onOpenOverview = onOpenDashboard,
                    onOpenSources = onOpenSources
                )
                state.signedIn && onboardingState.completed && activePage == "discover" -> JobDiscoveryPanel(
                    state = chatState,
                    onOpenAssistant = onOpenChat,
                    onSaveOpportunity = onSaveOpportunity,
                    onRejectOpportunity = onRejectOpportunity,
                    onUpdateOpportunityStage = onUpdateOpportunityStage
                )
                state.signedIn && onboardingState.completed && (activePage == "cvs" || activePage.startsWith("cv_") || activePage == "documents" || activePage == "cover_letter") -> CvWorkspacePanel(
                    page = activePage,
                    state = cvWorkspaceState,
                    onBack = { onNavigate("cvs") },
                    onNavigate = onNavigate,
                    onLoad = onCvLoad,
                    onTitleChange = onCvTitleChange,
                    onLabelChange = onCvLabelChange,
                    onNotesChange = onCvNotesChange,
                    onJobTitleChange = onCvJobTitleChange,
                    onCompanyChange = onCvCompanyChange,
                    onJobDescriptionChange = onCvJobDescriptionChange,
                    onLetterSubjectChange = onCvLetterSubjectChange,
                    onLetterBodyChange = onCvLetterBodyChange,
                    onSelectDocument = onCvSelectDocument,
                    onSelectVersion = onCvSelectVersion,
                    onEditorContentChange = onCvEditorContentChange,
                    onSaveEditedVersion = onCvSaveEditedVersion,
                    onImportSource = onCvImportSource,
                    onGenerateCv = onCvGenerate,
                    onSaveVersion = onCvSaveVersion,
                    onTailorCv = onCvTailor,
                    onGenerateLetter = onCvGenerateLetter,
                    onSaveLetter = onCvSaveLetter,
                    onExportPdf = onCvExportPdf,
                    onExportDocx = onCvExportDocx
                )
                state.signedIn && onboardingState.completed && activePage == "saved" -> SavedJobsPanel(
                    state = savedJobsState,
                    onBack = onBackFromSavedJobs,
                    onRefresh = onRefreshSavedJobs,
                    onUpdateStage = onUpdateSavedJobStage,
                    onManageDrafts = onOpenApplicationDrafts
                )
                state.signedIn && onboardingState.completed && activePage == "drafts" && selectedSavedJob != null -> ApplicationDraftsPanel(
                    saved = selectedSavedJob,
                    state = applicationDraftsState,
                    onBack = onBackFromApplicationDrafts,
                    onRefresh = onRefreshApplicationDrafts,
                    onSave = onSaveApplicationDraft
                )
                state.signedIn && onboardingState.completed && activePage == "queries" -> QueryLibraryPanel(
                    state = queryLibraryState,
                    onRefresh = onRefreshQueryLibrary,
                    onBack = onBackFromQueryLibrary,
                    onCreate = onCreateQuery,
                    onAssignSource = onAssignQuerySource,
                    onSetActive = onSetQueryActive,
                    onDelete = onDeleteQuery
                )
                state.signedIn && onboardingState.completed && activePage == "profile" -> CandidateProfilePanel(
                    state = candidateProfileState,
                    onBack = onOpenDashboard,
                    onRefresh = onRefreshCandidateProfile,
                    onProfileChange = onUpdateCandidateProfile,
                    onPreferencesChange = onUpdateExplicitPreferences,
                    onSave = onSaveCandidateProfile,
                    onResetLearning = onResetLearnedPreferences,
                    onOpenSettings = { onNavigate("settings") },
                    onUploadAvatar = onUploadAvatar,
                    onUploadCvPortrait = onUploadCvPortrait
                )
                state.signedIn && onboardingState.completed && activePage == "settings" -> SettingsPanel(
                    darkMode = darkMode,
                    onToggleTheme = onToggleTheme,
                    onOpenProviders = onOpenProviderSettings,
                    onSignOut = onSignOut,
                    onBack = { onNavigate("profile") }
                )
                state.signedIn && onboardingState.completed && activePage == "providers" -> ProviderSettingsPanel(
                    state = providerSettingsState,
                    onRefresh = onRefreshProviderSettings,
                    onTest = onTestProviderKey,
                    onSave = onSaveProviderKey,
                    onDisable = onDisableProvider,
                    onBack = onOpenDashboard
                )
                state.signedIn && onboardingState.completed && activePage == "sources" -> SourcesPanel(
                    state = sourcesState,
                    onRefresh = onRefreshSources,
                    onInspectLiveSchemas = onInspectLiveSchemas,
                    onBack = onBackFromSources
                )
                state.signedIn && !onboardingState.completed -> WorkspaceOnboardingPanel(
                    state = onboardingState,
                    onFormChange = onUpdateOnboardingForm,
                    onSave = onSaveOnboarding,
                    onRetry = onRetryOnboarding,
                    onSignOut = onSignOut
                )
                state.signedIn -> DashboardPanel(
                    state = dashboardState,
                    onRefresh = onRefreshDashboard,
                    onSignOut = onSignOut,
                    onOpenChat = onOpenChat,
                    onOpenSources = onOpenSources,
                    onOpenQueries = onOpenQueryLibrary,
                    onOpenProviderSettings = onOpenProviderSettings,
                    onOpenCandidateProfile = onOpenCandidateProfile
                )
                else -> AuthPanel(
                    state = state,
                    onPasswordSignIn = onPasswordSignIn,
                    onEmailCodeSignIn = onEmailCodeSignIn,
                    onSignUp = onSignUp,
                    onOAuthSignIn = onOAuthSignIn,
                    onVerify = onVerify,
                    onSelectSignUp = onSelectSignUp
                )
            }
            if (!(state.signedIn && activePage == "chat")) {
                Spacer(Modifier.height(24.dp))
                Text(
                    text = "OPPORTUNITY INTELLIGENCE",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        }
    }
}

@Composable
private fun BrandHeader() {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = "JOESYNC",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Radar",
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = "Discover. Qualify. Pursue.",
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun LoadingPanel() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun AuthPanel(
    state: AuthUiState,
    onPasswordSignIn: (String, String) -> Unit,
    onEmailCodeSignIn: (String) -> Unit,
    onSignUp: (String, String) -> Unit,
    onOAuthSignIn: (OAuthProvider) -> Unit,
    onVerify: (String) -> Unit,
    onSelectSignUp: (Boolean) -> Unit
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var useEmailCode by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = if (state.verificationPending) "Check your email" else if (state.isSignUp) "Create your account" else "Welcome back",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = when {
                state.verificationPending -> "Enter the one-time code we sent to $email."
                state.isSignUp -> "Create your account with your email and a secure password."
                useEmailCode || !state.passwordEnabled -> "Sign in securely with an email verification code."
                else -> "Sign in with your email and password."
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (state.verificationPending) {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Email verification code") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
            Button(
                onClick = { onVerify(code) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.submitting
            ) {
                Text(if (state.submitting) "Verifying…" else "Verify code")
            }
        } else {
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Email address") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
            )

            if (state.isSignUp || (state.passwordEnabled && !useEmailCode)) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (passwordVisible) "Hide password" else "Show password"
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    supportingText = if (state.isSignUp) {
                        { Text("Use at least 15 characters.") }
                    } else {
                        null
                    }
                )
            }

            Button(
                onClick = {
                    when {
                        state.isSignUp -> onSignUp(email, password)
                        useEmailCode || !state.passwordEnabled -> onEmailCodeSignIn(email)
                        else -> onPasswordSignIn(email, password)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.submitting,
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    when {
                        state.submitting -> "Please wait…"
                        state.isSignUp -> "Create account"
                        useEmailCode || !state.passwordEnabled -> "Send sign-in code"
                        else -> "Sign in"
                    }
                )
            }

            if (!state.isSignUp && state.passwordEnabled) {
                TextButton(
                    onClick = { useEmailCode = !useEmailCode },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    enabled = !state.submitting
                ) {
                    Text(if (useEmailCode) "Use password instead" else "Use email code instead")
                }
            }

            if (state.googleEnabled || state.githubEnabled) {
                Text(
                    text = "OR CONTINUE WITH",
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (state.googleEnabled) {
                Button(
                    onClick = { onOAuthSignIn(OAuthProvider.GOOGLE) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.submitting,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Continue with Google")
                }
            }
            if (state.githubEnabled) {
                Button(
                    onClick = { onOAuthSignIn(OAuthProvider.GITHUB) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.submitting,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Continue with GitHub")
                }
            }

            TextButton(
                onClick = {
                    useEmailCode = false
                    onSelectSignUp(!state.isSignUp)
                },
                modifier = Modifier.align(Alignment.CenterHorizontally),
                enabled = !state.submitting
            ) {
                Text(if (state.isSignUp) "Already have an account? Sign in" else "New to JoeSync Radar? Create an account")
            }
        }

        state.message?.let {
            Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
        }
        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        Text(
            text = "Your account is secured by Clerk.",
            modifier = Modifier.align(Alignment.CenterHorizontally),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

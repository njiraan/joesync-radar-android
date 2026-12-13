# JoeSync Radar — Product Experience

## Product promise

JoeSync Radar is a conversational AI job-search and application assistant. It helps a person find, assess, organize and pursue work without manually repeating the same search across job boards and social platforms.

It is not a job board and it is not an automatic application bot. The user remains in control of saving opportunities, approving any paid discovery, sending applications and recording outcomes.

## Primary experience

The signed-in home screen is the AI conversation. The assistant should be the main entry point, not a secondary dashboard widget.

A user can describe a broad goal in natural language, for example:

> I want remote virtual assistant, data entry, customer support or automation work. I can use n8n and AI tools. I am based in Nigeria.

The assistant should:
1. Reuse the user's candidate profile and explicit preferences.
2. Ask only for missing details that materially affect the search.
3. Turn the conversation into a structured search plan.
4. Check source readiness without starting paid runs.
5. Present a clear source and cost preview.
6. Require explicit, separate approval before paid actor execution.
7. Collect, normalize, deduplicate and qualify the resulting opportunities.
8. Explain job quality and candidate fit separately.
9. Let the user save or reject opportunities.
10. Draft tailored applications and outreach for the user's review.
11. Let the user send messages and submit applications manually.
12. Track each saved opportunity through the user's application stages.

## Help beyond finding the listing

Every opportunity should support contextual, conversational assistance. The user can say:
- **“Save this.”** Save the selected persisted opportunity to Saved Jobs.
- **“Explain the requirements.”** Explain the listing's responsibilities, qualifications, experience, tools, location/country eligibility and application instructions, distinguishing explicit facts from inference and identifying missing evidence.
- **“Help tailor my CV.”** Compare the selected job with the user's existing CV/profile and suggest truthful, role-specific edits. Preserve the original CV and require review/approval before replacing or exporting a revised copy.
- **“Draft an application.”** Generate an editable, job-specific application email or cover letter using only verified candidate information. Save versioned drafts against the correct saved opportunity.
- **“Track this as applied.”** After the user confirms they actually submitted the application, update the saved opportunity's stage and application timestamp.

The assistant must resolve “this” against the current opportunity context. If more than one opportunity is plausible, ask which one before changing records. It must not claim an action succeeded until the backend confirms it.

Drafting is assistance; sending or submitting stays under the user's control. Never automatically send an email, contact a recruiter, submit a form, or apply to a job. Creating or approving a draft does not mean the application was submitted.

CV integrity is mandatory: do not invent experience, employers, qualifications, dates, metrics, responsibilities, tools or certifications. If no CV is available, ask the user to upload/select one rather than fabricating content.

These actions should work from the conversation and the opportunity detail/Saved Jobs context, not require users to navigate through a separate AI assistant.

## Discovery sources

The initial source strategy includes:
- X: public job announcements, hiring posts and direct opportunity links.
- LinkedIn: professional vacancies and recruiter posts.
- Reddit: public hiring and freelance opportunity posts.
- Facebook: public posts and accessible public groups.
- Instagram: public recruitment posts.
- Indeed and Glassdoor: conventional employment listings.
- Upwork: freelance projects.
- PANIX Remote: remote roles.

The source registry remains the authority for which sources are enabled, validated, tested and usable. Do not imply a source is live or working solely because it appears in this list. Preserve the original post or listing URL.

Social content must be filtered for actual opportunities. General career advice, educational content, self-promotion and unrelated discussions are not jobs.

## Opportunity evaluation

Keep two independent evaluations:
- Job quality and legitimacy: whether the opportunity appears real, current, sufficiently detailed and safe to pursue.
- Candidate fit: how well the role matches the user's skills, experience, location eligibility, availability, preferences and constraints.

A high fit score must never compensate for a suspicious or unverified opportunity. Display evidence and uncertainty rather than presenting AI scores as guarantees.

For remote work, verify applicant-country eligibility from explicit source evidence. "Remote" alone does not prove that an employer accepts applicants from the user's country.

## User-controlled application pipeline

The intended lifecycle is:
- Discovered
- Saved
- Ready to apply
- Applied / Contacted
- Response received
- Interview
- Offer
- Hired
- Rejected / Closed

The user may move an opportunity through the pipeline and add notes or outcomes. The assistant can prepare drafts and suggest next steps but must not send applications or employer messages automatically. The assistant records an opportunity as applied only after the user explicitly confirms that submission actually occurred.

## Learning and preference controls

Learn from user actions such as saved, rejected, applied, interview and hired outcomes. Keep explicit preferences authoritative and learned preferences as soft ranking signals unless the user explicitly excludes something.

The user must be able to inspect, correct and reset learned preferences. Never silently overwrite the candidate's stated profile with inferred preferences.

## Main navigation

- Chat: conversational job-search assistant; default landing screen.
- Saved Jobs: opportunities the user chose to keep.
- Applications: manually managed application pipeline.
- Profile: candidate details, skills, CV and search preferences.
- Settings: integrations, AI provider configuration, privacy and learning controls.

The overview and discovery-source registry are supporting workspace tools, not the primary experience. Search instructions are created from the conversation; users do not maintain a separate query library.

## Current integration contract

The existing Supabase functions are:
- `job-assistant`: stores chat messages, uses the candidate and intelligence profiles, returns a structured search plan, and creates a `job_search_sessions` record when ready.
- `job-discovery`: read-only preparation and source readiness preview for a search session. It does not start paid actor runs.
- `job-execution`: validates sources, creates a time-limited cost approval, executes only after a separate explicit request, and collects/normalizes results.

The Android app authenticates with Clerk and calls Supabase using the active Clerk session JWT. Service-role keys, Apify credentials and AI provider secrets remain server-side.

## Delivery roadmap

The project uses seven permanent delivery phases. The canonical phase definitions, current checkpoint and acceptance criteria live in [MASTER-ROADMAP.md](MASTER-ROADMAP.md). Subtasks use decimal numbering (for example, 4.2); implementation tasks do not create or renumber phases.

1. Foundation and identity.
2. Android application shell and CI.
3. Authenticated backend integration.
4. Job discovery engine.
5. AI intelligence and opportunity qualification.
6. Opportunities and application management.
7. End-to-end acceptance and release.

A phase is complete only when its acceptance criteria pass. Fix failures within the current phase, do not renumber the roadmap, and do not merge to `main` until acceptance passes and the product owner approves.

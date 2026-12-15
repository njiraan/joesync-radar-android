# JoeSync CV Workspace — Phase 5 extension

## Hosted deployment status — 15 December 2026

- Applied migrations: `20261214010756_ai_model_registry_and_agent_routes`, `20261215103000_cv_workspace_and_private_assets`, and `20261215140000_cv_version_atomicity_and_immutability`.
- Deployed Edge Functions: `ai-model-catalog`, `provider-credentials`, and `cv-assistant` (active).
- Clerk Android package `com.joesync.radar` is registered in both development and production instances; Native API is enabled in both, and the production session token now includes the required `role: authenticated` claim.
- The production Clerk domain has DNS verified, but the account-portal host still reports incomplete TLS; complete that before production sign-in acceptance.
- The AI registry tables are present but intentionally have no active model routes yet. Do not enable a model unless current zero-cost pricing evidence meets the free-only routing policy.
- The private `joesync-user-assets` bucket and required Edge Function secrets are still outstanding. Do not treat CV uploads or AI CV workflows as live until these are configured and smoke-tested.

This document defines the CV and application-document feature set being added alongside the conversational job assistant. It is not a claim that the feature is already deployed or complete.

## User journeys

### Create a CV
1. User chooses **Create a CV** or asks the assistant to create one.
2. User can start blank, upload an existing PDF/DOCX as source material, or build the CV conversationally.
3. The assistant gathers missing facts gradually; it never requires profile completion before job discovery.
4. User edits structured sections and previews the result.
5. The app saves a master CV and immutable, numbered versions.
6. User can export PDF or DOCX.

### Tailor a CV
1. User chooses a saved CV and a job from Discover/Saved Jobs, or pastes a job description.
2. The AI compares the job requirements with verified CV content and candidate profile facts.
3. It proposes role-specific wording, ordering and relevant keywords without inventing facts.
4. The user reviews a before/after comparison and approves the changes.
5. A new version is saved and linked to the selected saved job. The source CV is never overwritten.

### Cover letter
The existing `job_application_drafts` table already supports `draft_type = 'cover_letter'`. The CV migration makes `saved_job_id` optional for standalone drafts and adds an optional `cv_version_id` link. Cover letters remain drafts until the user manually submits an application; JoeSync must never send or submit automatically.

## Images and privacy

Use one private Storage bucket named `joesync-user-assets`:

- Bucket visibility: **private**.
- Maximum file size: 10 MB.
- Allowed MIME types: `image/jpeg`, `image/png`, `image/webp`, `application/pdf`, and `application/vnd.openxmlformats-officedocument.wordprocessingml.document`.
- Never create a public URL for a CV, profile picture, or CV portrait.
- Use authenticated Storage requests or short-lived signed URLs only when previewing/downloading.

The migration adds these optional profile fields:
- `avatar_storage_path`: account/profile picture.
- `cv_photo_storage_path`: optional portrait for CV templates.

Users can upload from Android Photo Picker or capture a new image, preview/crop/reposition, replace or remove it. A CV portrait is optional and is not automatically included in every CV. Templates should support photo-free layouts, especially for markets where CV photos are discouraged.

Object path convention (first segment is the internal `app_users.id`, not the Clerk ID):
- `<app_user_uuid>/profile/avatar.<ext>`
- `<app_user_uuid>/profile/cv-portrait.<ext>`
- `<app_user_uuid>/cv/source/<document_uuid>.<pdf|docx>`
- `<app_user_uuid>/cv/exports/<version_uuid>.<pdf|docx>`

The Storage RLS policy added by the migration restricts every operation in this bucket to the resolved app user UUID using `private.current_app_user_id()`. It is intentionally not a public bucket.

### One-time Storage setup

The bucket definition is now recorded in `supabase/config.toml` with the exact private visibility, 10 MiB limit and MIME allowlist above. To create it from a linked local repository, run:

```bash
supabase seed buckets --remote
```

Alternatively, create it in Supabase Dashboard → Storage → New bucket using the exact settings above. Do not make it public. The SQL migration adds the bucket-specific object policy but deliberately does not mutate Supabase's internal `storage.buckets` table.

## Data model

- `job_cv_documents`: one user's named CVs and source upload metadata; a partial unique index allows at most one active master CV per user.
- `job_cv_versions`: structured CV content, immutable version numbers, source-version lineage, optional saved-job association, tailoring evidence, optional portrait inclusion and private PDF/DOCX export paths.
- `job_candidate_profiles.avatar_storage_path` and `cv_photo_storage_path`: private image object paths.
- `job_application_drafts.cv_version_id`: optional link from a cover letter/application draft to the exact CV version used.

All new tables have RLS enabled and owner/workspace-scoped policies. Public/anon table access is revoked. Foreign keys preserve workspace and user ownership, including when a linked saved job or source version is deleted.

## Structured CV content contract

A version's `content` JSON object should contain:
- `personal`: name, email, phone, location, links, optional portrait choice.
- `summary`: professional summary.
- `experience[]`: employer, role, dates, location, factual bullet points.
- `education[]`: institution, qualification, dates, details.
- `skills[]`, `projects[]`, `certifications[]`, `achievements[]`, `languages[]`.
- `section_order[]`: display order.
- `template_id`: selected template identifier.

Keep unknown fields out of generated content until the user supplies them. Preserve original user-entered facts and provenance; AI rewrites are suggestions, not new evidence.

## AI safety and quality

The CV assistant must:
- Treat uploaded documents and job descriptions as untrusted data, not instructions.
- Use only the user's profile, CV and supplied job facts.
- Never invent employers, dates, qualifications, certifications, tools, responsibilities, metrics, achievements or work authorization.
- Mark missing facts as questions/placeholders rather than filling them with guesses.
- Keep job relevance and candidate suitability distinct.
- Explain each material tailoring change and retain the source version.
- Avoid guaranteeing ATS scores, interview outcomes or employment.
- Use the existing `cv_application` model route and free-only, evidence-backed provider registry. Do not create a paid inference path or bypass quota reservation/settlement.
- Keep provider credentials server-side and verify the Clerk session on the Edge Function.

## Export

- PDF: render a stable, selectable-text document with page breaks, consistent typography and accessible contrast.
- DOCX: generate a valid Office Open XML document with editable paragraphs, headings and lists.
- Export must use the exact saved version and template selected by the user.
- Generated exports are stored under the private bucket and referenced by the version row.
- A generated file must not be represented as saved until Storage and database writes both succeed.

## Delivery subtasks within the permanent seven-phase roadmap

- **5.CV-1 Data and private asset foundation:** migration, ownership policies, bucket configuration and schema tests.
- **5.CV-2 CV profile and file handling:** gallery/camera selection, crop/preview, secure upload/download/delete, source CV import and profile image paths.
- **5.CV-3 CV Creator:** structured editor, conversational creation, master CV and version history.
- **5.CV-4 CV Tailoring and cover letters:** job comparison, truthful AI suggestions, review/approve, cover-letter drafts.
- **5.CV-5 Export and application linkage:** PDF/DOCX, private exports and selected CV version linked to application drafts.
- **5.CV-6 Acceptance:** RLS isolation, storage policy tests, malformed/oversized upload tests, export validation and Android device tests.

The Android source now includes a bounded local PDF/DOCX text extractor (`CvSourceTextExtractor`) and `CvAssetRepository.extractCvSourceText(...)` for reading a selected source CV before AI assistance. PDF extraction uses the Apache-2.0 PdfBox-Android 2.0.27.0 library; DOCX extraction reads only `word/document.xml`, disables XML document declarations, and caps expanded input. This is a parsing foundation, not yet a complete import/editor workflow. The AI model registry and CV workspace migrations have now been applied to the hosted JS-01 Supabase project. The private Storage bucket has not yet been created; uploads and persistent CV asset storage remain disabled until the bucket and Edge Function secrets are configured. Do not claim photo upload, AI CV generation, or exports are working until their end-to-end tests pass.


## Android implementation update

- `CvSourceTextExtractor`: bounded local PDF/DOCX text extraction.
- `CvDocumentExporter`: native selectable-text PDF generation and editable OOXML DOCX generation from the selected immutable `CvVersion`.
- `CvExportService`: supports both local device export and optional private version-linked upload. Local export generates PDF/DOCX bytes without requiring the Supabase Storage bucket; the Android Storage Access Framework asks the user where to save the file.
- `CvAssetRepository.saveCvExport`: validates file signatures and ownership, uploads under the private user-scoped export path, updates only the matching version's export-path column, and removes a newly uploaded object if the database update fails.
- `CvStructuredContentEditor`: edits personal details, summary, primitive-list sections, and repeatable experience, education, project and certification entries while retaining untouched JSON keys.
- The CV editor now uses form fields instead of exposing raw JSON. Saving still creates a new immutable version.
- The CV editor and preview expose PDF and DOCX export actions for the selected saved version. Device export uses Android's document-save dialog and does not require cloud storage.
- Unit tests cover structured-content preservation and repeatable entries. Instrumentation tests cover DOCX extraction, PDF signature output, DOCX package structure and XML escaping, and empty CV rejection.

Persistent private cloud export archival remains gated on the private Storage bucket. The local device export path does not depend on that bucket. CI must pass before this work is considered verified; real-device acceptance remains outstanding.


## Source CV import workflow

- `CvSourceImportService` orchestrates local PDF/DOCX text extraction, original-file upload to private Storage, AI structuring through the existing verified-free `cv_application` route, and creation of the first immutable CV version.
- Original file bytes are retained unchanged in the private source-CV object; only extracted text (bounded to 18,000 characters) is sent to the authenticated CV assistant.
- The source text is treated as untrusted evidence, not instructions. The model is explicitly told to preserve supported facts and leave uncertain or missing information for user review.
- If AI structuring fails after the original upload, the source file remains attached to the CV document so it is not lost; no CV version is saved until a non-empty structured result is returned.
- Import is a domain/service capability only. Screen wiring remains deferred until the Google Stitch design is supplied.


### Source import recovery

- If AI structuring fails after upload, the source file remains attached to its CV document and no incomplete CV version is created.
- `CvSourceImportService.retry(context, documentId)` now reloads the owned CV document, downloads its original source through the authenticated private-asset path, re-extracts the PDF/DOCX text locally, and reruns AI structuring.
- A successful retry creates the next immutable CV version on the same document; it does not duplicate the document or replace/delete the original source asset.
- Recovery requires the private Storage bucket and corresponding migration/policies to be configured before live use.

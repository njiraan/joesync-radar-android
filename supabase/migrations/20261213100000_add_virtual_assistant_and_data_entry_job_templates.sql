-- Expand remote job discovery beyond specialist engineering roles.
-- These templates target paid remote roles open to applicants based in Nigeria.
-- They remain manual templates; this migration does not start any Apify runs.

insert into public.search_queries (
  query_code, name, category, platform, keywords, frequency, max_results,
  priority, is_active, query_config, country_code, query_name, search_phrase,
  target_countries, apify_actor_id, is_ai_suggested, approval_status, notes,
  service_category, workspace_id
) values
(
  'JS01-5335FE80-TEMPLATE-JOB-08',
  'Virtual Assistant & Administrative Support Jobs',
  'Job Opportunities',
  'Upwork / Job Boards',
  array[
    'virtual assistant','remote virtual assistant','administrative assistant',
    'executive assistant','operations assistant','general assistant',
    'calendar management','email management','customer support assistant',
    'research assistant'
  ],
  'manual', 20, 'high', true,
  '{"work_arrangement":["remote"],"applicant_country":"NG","require_explicit_eligibility":true,"exclude_on_site":true}'::jsonb,
  null,
  'Virtual Assistant & Administrative Support Jobs',
  'Find paid, fully remote virtual assistant and administrative support jobs open to applicants living in Nigeria. Include general virtual assistant, executive assistant, operations assistant, inbox and calendar management, online research and administrative support. Require explicit Nigeria, Africa, EMEA or worldwide applicant eligibility; remote alone is not proof of eligibility.',
  array[]::text[], null, false, 'approved',
  'Broad remote support roles. Use automation and AI tools as a productivity advantage, not as a requirement for the role.',
  'Virtual Assistant & Administrative Support', null
),
(
  'JS01-5335FE80-TEMPLATE-JOB-09',
  'Data Entry & Data Operations Jobs',
  'Job Opportunities',
  'Upwork / Job Boards',
  array[
    'data entry','remote data entry','data entry specialist','data processing',
    'spreadsheet data entry','Excel data entry','Google Sheets',
    'web research','data collection','CRM data entry','database assistant'
  ],
  'manual', 20, 'high', true,
  '{"work_arrangement":["remote"],"applicant_country":"NG","require_explicit_eligibility":true,"exclude_on_site":true}'::jsonb,
  null,
  'Data Entry & Data Operations Jobs',
  'Find paid, fully remote data entry and data operations jobs open to applicants living in Nigeria. Include spreadsheet updates, data processing, web research, data collection, CRM updates and database administration support. Require explicit Nigeria, Africa, EMEA or worldwide applicant eligibility; remote alone is not proof of eligibility.',
  array[]::text[], null, false, 'approved',
  'Include legitimate entry-level and general operations roles; do not restrict results to automation engineering.',
  'Data Entry & Data Operations', null
)
on conflict (query_code) do update set
  name = excluded.name,
  category = excluded.category,
  platform = excluded.platform,
  keywords = excluded.keywords,
  frequency = excluded.frequency,
  max_results = excluded.max_results,
  priority = excluded.priority,
  is_active = excluded.is_active,
  query_config = excluded.query_config,
  query_name = excluded.query_name,
  search_phrase = excluded.search_phrase,
  target_countries = excluded.target_countries,
  is_ai_suggested = excluded.is_ai_suggested,
  approval_status = excluded.approval_status,
  notes = excluded.notes,
  service_category = excluded.service_category,
  updated_at = now();

# Android child safety API contract

The backend is authoritative for account status, adult account eligibility, optional manual ID review, report eligibility, report review, and media access. Android checks form usability only; it does not grant access or decide whether a report is valid.

## Session and registration

- Authenticated requests use the `ah_session` cookie.
- A `401` authentication response revokes the local authenticated session. Android clears the cookie and account-scoped state and returns to sign-in.
- A `403` feature or entitlement response does not by itself revoke the session.
- Registration presents the adults-only disclosure, age confirmation and policy links, then uses the existing registration consent field. The API does not currently persist a distinct Child Safety Standards policy-version acceptance record.
- Backend adult account eligibility, consent, email verification and optional manual ID review remain authoritative.

## Member reports

`POST /api/v1/reports` accepts a reported `userId`, a supported `reason`, optional factual `details` (at most 1,000 characters), and optionally one context field: `conversationId` or `groupId`. It can also include `contentType` (`PROFILE`, `PROFILE_PHOTO`, `CHAT`, `CHAT_MESSAGE`, `STATUS`, `GALLERY_PHOTO`) and `contentId` for an exact item. The backend validates that the item belongs to the reported member and is accessible to the reporter.

Supported reasons:

- `Fake Profile`
- `Inappropriate content`
- `Scam or commercial`
- `Identity-based hate`
- `Underage` (legacy)
- `Suspected underage member`
- `Child sexual abuse or exploitation (CSAE)`
- `Child sexual abuse material (CSAM)`
- `Grooming or sexual solicitation of a minor`

The client does not upload evidence. Child-safety reasons open or link a restricted investigation and immediately suspend a regular member account, revoke active sessions, and return `automaticSuspension` and `subjectSuspended`. The admin team then reviews the report and decides the case outcome. Child-safety guidance tells reporters not to download, screenshot, copy, forward or attach suspected abusive material, and to contact local emergency services or police for immediate danger. The app displays success only after the API accepts the report.

Direct-chat reports include `conversationId`; group reports target a selected member and include `groupId`. Pulse currently has no report-context field, so its report action sends a member-level report. Spotlight opens the existing profile report flow.

## Protected media

Authenticated images use the backend media route and authenticated request headers. Coil memory and disk caches are disabled for these requests, including profile photographs used in Pulse. A failed or restricted image is represented by a neutral “Media unavailable” placeholder. Restricted video playback is stopped by the existing media handling. A previously cached URL is not an authorization grant: the backend must authorize every media delivery request.

## Public policy links

- Child Safety Standards: `https://aftrhrs.co.za/child-safety`
- Child Safety reporting: `https://aftrhrs.co.za/contact?topic=child-safety`
- Community Guidelines: `https://aftrhrs.co.za/community-guidelines`
- Privacy Policy: `https://aftrhrs.co.za/privacy`

Android validates the expected HTTPS host before opening these links.

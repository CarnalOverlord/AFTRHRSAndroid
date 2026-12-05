# AFTRHRS Android Child Safety Acceptance

Use a debug build and synthetic accounts only. Do not submit fabricated reports against production members or perform destructive enforcement against real accounts. The administrator Child Safety Centre is not part of the member app.

## Manual acceptance

1. Open **Me → Safety & Support → Child Safety Standards** and confirm the public page opens.
2. Open **Report a Child Safety Concern** and confirm the site contact form loads.
3. Confirm `topic=child-safety` is preselected on the contact page.
4. Open **Me → About AFTRHRS → Child Safety Standards**.
5. Sign out and open the standards and concern form from the login screen.
6. Start registration; verify the adults-only disclosure, age confirmation, Terms, Privacy, Community Guidelines and Child Safety Standards links.
7. Verify invalid, future and under-18 dates cannot proceed; verify the backend still enforces its existing registration, consent, age assurance, liveness, email verification and optional badge checks.
8. Open a synthetic member profile and use **Block or report → Report**.
9. Confirm the four dedicated child-safety categories appear once each, alongside legacy **Underage** and existing ordinary reasons.
10. Select a child-safety category and confirm the priority, no-copy/no-attach and immediate-danger guidance appears.
11. Submit a report for a synthetic member in an authorized non-production backend and confirm success only after the API accepts it.
12. Confirm the synthetic report appears in the administrator Child Safety Centre.
13. Use the direct conversation flag to report its other member; confirm `conversationId` is included.
14. Use the group menu to choose a specific accepted member and report them; confirm `groupId` is included and the selected sender is the target.
15. From an existing conversation, close any gallery or Quickie viewer and use the conversation report action without reopening or retaining media.
16. Open Pulse, choose a synthetic member, and use the report flag in Pulse details; confirm the report targets the member and contains no unsupported Pulse ID context.
17. Open a Spotlight result and confirm its profile reporting action remains available.
18. Confirm reporting is available to a Free member.
19. Against synthetic accounts, test account suspension and session revocation; confirm the app returns to sign-in and offers public support access.
20. Confirm ordinary feature/entitlement `403` responses do not sign the account out.
21. Simulate media `404`/restriction responses with harmless fixtures; confirm protected image caching is disabled, a neutral placeholder is shown, and restricted video playback stops.
22. Verify a revoked or expired Quickie cannot be retried in a loop or restored from a local media cache.
23. Confirm profile, discovery, likes, direct chat, group chat, Vaults, Quickies, Pulse, Spotlight, Bucket List, liveness, optional ID verification, notifications, billing, privacy and blocking still work.

## Reporting context limits

Pulse does not expose a Pulse-specific report context in the backend contract, so the Pulse report action submits a member-level report. Spotlight opens the reported member's existing profile flow. Group and direct chat reports include their supported conversation or group context.

The current `private-galleries/{id}/view` response returns only gallery ID, title and photos, so the member app cannot reliably identify an owner from that response alone. Report the sender through the originating direct or group conversation; do not infer a target from the media URL.

## Backend contract limitation

The deployed API persists the existing `consent` field only. Android includes the Child Safety Standards in the registration disclosure and links, but there is no separate server-backed Child Safety Standards acceptance field or policy-version record. The app does not claim that the disclosure creates a distinct legal-consent record.

## Google Play preparation

Release notes draft:

> Improved safety and reporting tools, including dedicated Child Safety Standards, enhanced reporting categories, clearer safety guidance and improvements to account and media access enforcement.

Before submission, manually update the Google Play Child Safety Standards declaration, provide `https://aftrhrs.co.za/child-safety`, confirm the designated child-safety contact, verify the public standards and reporting form, upload the validated Android App Bundle and submit the release for review. Google Play approval is not guaranteed. Do not submit without explicit release authorization.

## External release dependency

The repository's current version code is not evidence of the highest code already uploaded to Google Play. Check Play Console before choosing the final release version code. Do not reuse a code that is already uploaded.

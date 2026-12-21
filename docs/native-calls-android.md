# AFTRHRS Android native calls

Android shares the production API and Socket.IO call protocol with iOS. No backend or TURN configuration changes are needed. Both endpoints must be entitled Premium members with an accepted direct conversation; backend approval, blocks, privacy, and session status are authoritative. Media uses time-limited TURN credentials and relay-only ICE. Incoming FCM is an invitation hint, not authorization.

## Release and device checks

- Build a debug or release APK with the existing Firebase google-services.json supplied by the Android build environment. The CI compile deliberately skips the Google Services generation task because no Firebase project credentials are tracked.
- Make sure Android's notification channel is enabled and on Android 14+ check Settings > Privacy & safety > Incoming calls. Play Console may require a full-screen intent and foreground-service type declaration. When full-screen access is unavailable, use the incoming CallStyle notification.
- Test voice and video in both directions between Android and iOS and between two Android devices, on Wi-Fi and mobile data. Test lock-screen and background delivery, a killed (not force-stopped) app, declined, expired and answered-elsewhere invitations, logout, blocked users and disabled messaging, free members, and TURN failure. Confirm microphone permission is only used following an explicit answer or outgoing call; video must be explicitly enabled while unlocked. Check no caller identity appears on the lock screen, mute, speaker, background audio, and camera stop on leaving call UI.
- Android force-stop, notification restrictions, device-specific battery management, and disabled full-screen access may prevent automatic ringing or the full-screen presentation. The app cannot override these settings.

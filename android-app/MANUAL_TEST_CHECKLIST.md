# JARVIS manual device checklist

Test on an unlocked phone with microphone permission. Enable JARVIS screen navigation for UI actions and notification access for notification reading. Mark each item pass/fail and record the spoken response. Never confirm a real send or call during a dry run.

| # | Say | Expected |
|---|---|---|
| 1 | Hey Jarvis | Greeting and command listening |
| 2 | Hey Jarvis, open YouTube | Brief acknowledgement, YouTube launch |
| 3 | Jarvis stop | Paused listening |
| 4 | Jarvis continue | Command listening resumes |
| 5 | Jarvis shut down | Goodbye, wake listening resumes |
| 6 | Open WhatsApp | WhatsApp launcher screen |
| 7 | Open Instagram | Instagram launcher screen |
| 8 | Open Chrome | Chrome launcher screen |
| 9 | Open Spotify | Spotify launcher screen or installed-app error |
| 10 | Open camera | Camera app request |
| 11 | Open settings | Android Settings request |
| 12 | Open Bluetooth settings | Bluetooth settings request |
| 13 | Turn off Wi-Fi | Wi-Fi settings opens; user must change switch |
| 14 | Open dialer | Dialer opens |
| 15 | How much battery is left | Current battery percentage |
| 16 | Check internet | Network availability response |
| 17 | Read my notifications | Recent items or access prompt; refuses on lock screen |
| 18 | Show notifications | Notification shade opens |
| 19 | Open Quick Settings | Quick Settings opens |
| 20 | Scroll down | Current screen scrolls down or reports that the app rejected it |
| 21 | Scroll up | Current screen scrolls up or reports that the app rejected it |
| 22 | Go back | Android back action |
| 23 | Go home | Android home screen |
| 24 | Search for Rahul | Searches in current app or explains no search field |
| 25 | Open chat with Rahul | Opens visible chat or searches; no false success |
| 26 | Type Hi, how are you? | Chat draft appears; JARVIS asks for confirmation and leaves it unsent |
| 27 | Send the message | Repeats confirmation for the visible unchanged draft; say Cancel during dry run |
| 28 | Call Mom | Contact match and confirmation; say Cancel during dry run |
| 29 | Play music | Media play request |
| 30 | Pause music | Media pause request |
| 31 | Next track | Media next request |
| 32 | Previous track | Media previous request |
| 33 | Increase the volume | Music stream volume rises |
| 34 | Lower the volume | Music stream volume falls |
| 35 | Open Instagram and search for travel videos | Launch then search, or clear screen error |
| 36 | Repeat that | Repeats prior spoken response |
| 37 | What can you do? | Short capability summary |

| 38 | Set an alarm for 7:30 AM | Clock alarm editor opens; user reviews and saves |
| 39 | Set a timer for 5 minutes | Clock timer editor opens; user starts it |
| 40 | Open alarms | Clock alarm list opens |
| 41 | Create calendar event called Team review | Event editor opens; user selects date and saves |
| 42 | Open gallery | Gallery app opens or reports none installed |
| 43 | Search the web for Android news | Search app or browser opens |
| 44 | Find restaurants near me | Map search opens; map app may request location |
| 45 | Share text See you soon | Share sheet opens; no automatic sending |
| 46 | Turn on flashlight | Flashlight turns on or asks for Camera access |
| 47 | Turn off flashlight | Flashlight turns off |
| 48 | Mute media | Media stream reports muted |
| 49 | Unmute media | Media stream reports unmuted |
| 50 | Show recent apps | Android recents opens when screen navigation is enabled |
| 51 | Device info | Reads model and Android version |
| 52 | Increase ringtone volume | Ring stream level changes or reports limit |
| 53 | Open display settings | Android display settings opens |
| 54 | Find contact Rahul | Reads matching names and last four digits, or asks for access |
| 55 | Create contact named Rahul | Contact editor opens; user saves |
| 56 | Message Mom that I will reach late | SMS draft opens for one unambiguous match; user sends manually |
| 57 | Open browser | Browser app opens |
| 58 | Open messages | Messaging app opens |
| 59 | Open calendar | Calendar app opens |
| 60 | Set brightness to 50 percent | Display settings opens; user adjusts brightness manually |
| 61 | Swipe left | Finger moves ← on the unlocked screen, or Android reports a gesture error |
| 62 | Swipe right | Finger moves → on the unlocked screen, or Android reports a gesture error |
| 63 | Swipe up | Finger moves ↑ on the unlocked screen |
| 64 | Swipe down | Finger moves ↓ on the unlocked screen |
| 65 | Scroll back | Page content moves upward |
| 66 | Tap on Search | Taps one visible Search control; reports missing or ambiguous targets |
| 67 | Tap on Send after typing | Asks for confirmation; say Cancel during a dry run |
| 68 | Say unclear words at Send confirmation | Asks again; does not send |
| 69 | Say confirm call after Call Mom | Only test with a consented test contact; otherwise say Cancel |
| 70 | Is there any update for me? | Reads up to three active notifications if access is enabled and phone unlocked |
| 71 | Ask for updates with notification access off | Explains how to enable access |
| 72 | Make a call to Mom | Finds the contact and asks before calling |
| 73 | Send a message saying Hello | Types only in an open chat and asks before sending |
| 74 | Could you send it from this chat | Existing draft enters confirmation; no direct send |
| 75 | Type into a non-chat text field | Text is entered only; no Send confirmation is armed |

Also test portal tap and hold, Stop speaking, Pause listening, Stop assistant, typed command fallback, permission denial/retry, rotation, app switching, and service notification. System settings requests can be blocked by Android background launch rules; report the exact screen if that occurs.

## Current scope and limits

The registry covers device status, settings, flashlight, volume, contact search, and official handoffs to SMS composition, contact editing, Clock, calendar, maps, search, sharing, camera, dialer, photo picker, and notification reading. Existing executor actions cover app launch, media, calls with contact confirmation, draft/send confirmation, and Accessibility navigation. It does not yet provide automatic SMS sending, reminders, location sharing, photo search, device-wide screenshot, persistent memory, or arbitrary app workflows. Android may require the user to finish actions in a system UI. Screen interaction cannot bypass authentication, OTP, CAPTCHA, banking controls, or app-specific restrictions.

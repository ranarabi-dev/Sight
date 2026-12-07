# Sight — Accessible Campus Navigation & Peer Assistance

**Sight** is an Android application built with **Kotlin** and **Jetpack Compose** for the **University of Education (UE) Township Campus, Lahore**. It connects **visually impaired students** with verified **student volunteers** in real time while providing voice-guided campus navigation, live GPS tracking, and strict safety controls.

---

## Key Features

### Verified Campus Onboarding (Students & Volunteers)
- **Google Sign-In + `@ue.edu.pk` OTP Verification:** Sign in via Jetpack **Credential Manager** and verify official university identity with a 6-digit OTP sent through the Brevo Transactional Email API.
- **Academic & Safety Profile:** Requires an **11-character roll number**, custom **department** entry, emergency contact, and mandatory **Male / Female** gender selection.
- **Strict Same-Gender Matching:** Enforced across both the Android app and **Cloud Firestore Security Rules**—male volunteers can only view and accept requests from male students, and female volunteers can only view and accept requests from female students.

### For Visually Impaired Students
- **Hands-Free Voice Assistant & Hardware Trigger:**
  - Mandatory microphone access during onboarding for voice-driven interaction.
  - Built-in Text-to-Speech (`TextToSpeech`) announcements and speech recognition (`SpeechRecognizer`), plus a **Volume-Up hardware button trigger** to start or interact with voice requests quickly.
  - Supports voice destination selection, confirmation, and cancellation even after confirming a request.
- **Campus Landmark & Audio Navigation:**
  - Recognizes UE Township Campus landmarks (*Old Township Block*, *Admin Block*, *Education Department*, *Department of Science and Technology*, *ORIC*, *Administration Office*, *Auditorium*, *Library*, *Cafeteria*, *Mosque*, *Township College Block*).
  - Generates turn-by-turn audio walking directions and alerts when approaching or leaving campus bounds.
- **Live Volunteer Tracking & Post-Trip Rating:**
  - Tracks assigned volunteer arrival status and lets students submit 4-dimension ratings (*behaviour*, *cooperation*, *punctuality*, *helpfulness*).

### For Student Volunteers
- **Real-Time Live Map & Background Tracking:**
  - Live **OSMDroid** map view displaying the student's pickup location, campus destination, and real-time volunteer coordinates.
  - Uses a foreground location service (`LocationTrackingService` with `FOREGROUND_SERVICE_LOCATION`) and live status notifications while an active assistance request is in progress.

---

## Tech Stack

- **Language & UI:** Kotlin, Jetpack Compose (Material Design 3), Edge-to-Edge layout
- **Architecture:** MVVM (`SightViewModel` + `StateFlow` / `collectAsStateWithLifecycle`) with Repository pattern
- **Authentication & Backend:** Firebase Authentication (Google Sign-In via Android Credential Manager), Cloud Firestore (with zero-trust `firestore.rules`)
- **Email OTP Service:** Retrofit + OkHttp + Moshi calling Brevo SMTP API (`v3/smtp/email`)
- **Location & Maps:** Google Play Services Location (`FusedLocationProviderClient`), OSMDroid (`osmdroid-android`), Android Foreground Service
- **Accessibility & Audio:** Android `SpeechRecognizer`, `TextToSpeech`, Volume-Up `KeyEvent` bus
- **Testing:** JUnit4, Robolectric, Coroutines Test, Firebase Firestore Emulator rules tests (`firestore.test.js`)

---

## Project Structure

```text
├── app/
│   ├── src/main/
│   │   ├── java/com/example/
│   │   │   ├── MainActivity.kt                  # App root, Volume-Up voice trigger, auth & role routing
│   │   │   ├── auth/CredentialAuthHelper.kt     # Google Sign-In via Credential Manager
│   │   │   ├── data/model/CampusModels.kt       # Data models, UE landmarks, routing & matching logic
│   │   │   ├── data/remote/BrevoEmailService.kt # Brevo REST API client for 6-digit @ue.edu.pk OTP
│   │   │   ├── data/repository/                 # Auth, Profile, HelpRequest & Firestore error handling
│   │   │   ├── location/                        # GPS manager, Foreground tracking service, notifications
│   │   │   ├── ui/screens/                      # Splash/Auth/OTP, Student & Volunteer dashboards, Live Map, Account
│   │   │   ├── ui/theme/                        # Material 3 colors, shapes, typography
│   │   │   ├── ui/viewmodel/SightViewModel.kt   # Central state management
│   │   │   └── voice/VoiceEngine.kt             # TTS & SpeechRecognizer engine
│   │   └── res/                                 # Drawables, bundled fonts, adaptive launcher icons, strings
│   └── src/test/                                # Unit & Robolectric tests
├── firebase-blueprint.json                      # Firestore schema blueprint
├── firebase.json                                # Firebase & Firestore emulator configuration
├── firestore.rules                              # Server-side role, OTP, and same-gender matching rules
└── firestore.test.js                            # Node tests against local Firestore emulator
```

---

## Local Setup & Configuration

### Prerequisites
- Android Studio (with JDK 11+ and Android SDK API 36)
- A Firebase project with **Authentication (Google Sign-In)** and **Cloud Firestore** enabled
- A **Brevo** account & API v3 key (for `@ue.edu.pk` OTP emails)
- *(Optional)* Node.js & Firebase CLI to run local `firestore.rules` tests

### 1. Configure Secrets (Never Commit `.env`)
This project uses the **Secrets Gradle Plugin** (`.env` is already excluded in `.gitignore`).

Create a `.env` file in the project root based on `.env.example`:
```env
BREVO_API_KEY=your_actual_brevo_v3_api_key
```

### 2. Firebase Setup
- `google-services.json` is **not included** in this repository. Download your own from the Firebase console and place it inside `app/`. The project will not compile without it, because `default_web_client_id` is generated from this file (Google Sign-In must be enabled first).
- `firebase_applet_config.xml` is also **not included**, and the project will not compile without it. Create `app/src/main/res/values/firebase_applet_config.xml` with your Firestore database ID (keep `(default)` for the default database):
  ```xml
  <resources>
      <string name="firestore_database_id">(default)</string>
  </resources>
  ```
- `debug.keystore` is not included. Create one in the project root:
  ```bash
  keytool -genkeypair -v -keystore debug.keystore -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
  ```
- Add the keystore's SHA-1 fingerprint to your Android app in the Firebase console, then download `google-services.json` again:
  ```bash
  keytool -list -v -keystore debug.keystore -alias androiddebugkey -storepass android
  ```
- Deploy `firestore.rules` to your Firebase project before production use.

### 3. Build & Run Tests
```bash
# Compile debug build
./gradlew assembleDebug

# Run Android unit & Robolectric tests
./gradlew :app:testDebugUnitTest

# Run Firestore security rules tests (with Firebase Emulator running on 127.0.0.1:8085)
FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
```

---

## Security & Privacy Highlights
- **Zero hardcoded API keys:** All secrets are injected via `.env` / `BuildConfig` and excluded from Git.
- **Zero-trust Firestore Rules:** Every read/write verifies authentication, `@ue.edu.pk` OTP verification status, record ownership, and strict same-gender matching (`male` ↔ `male`, `female` ↔ `female`).
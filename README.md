# Orbit

**One Android app for a student's whole day: classes and deadlines, a voice assistant, meals and money.**

I built Orbit for myself while studying AI Engineering at Xiamen University Malaysia. It started as four separate apps (a study planner, a voice assistant called Jarvis, a calorie tracker and a budget tracker). Once I used all four every day, I merged them into one app with shared navigation, one theme and one settings screen.

> Screenshots coming soon.

## What it does

**Today screen**
- A short morning summary: today's classes, urgent deadlines, food and budget in one line each
- One "What to do now?" card that picks a single next task instead of showing a long to-do list
- Daily news digest with Google Search grounding

**Jarvis, the assistant**
- Chat by voice or text, powered by Gemini
- Knows my timetable, deadlines, budget, workouts and notes
- Turns requests into structured actions (log an expense, set a reminder, save a note, log a meal) and runs them only after I confirm
- Quiet mode that turns on automatically during classes or when the phone is silent
- An alarm that is hard to ignore: solve math problems or scan a barcode to turn it off, with follow-up "are you awake?" checks

**Study**
- Timetable with odd and even weeks, deadlines with priority and status, lecture list
- Focus timer, grades and exam preparation
- Timetable import from a screenshot, lecture audio to transcript and summary

**Food**
- Log a meal from a photo: Gemini estimates calories and macros
- Daily calorie ring, protein, fat and carbs, water, weekly weight check-in

**Budget**
- Weekly limit with "left for today" and "left for the week"
- Expenses logged automatically from banking and wallet notifications (Kaspi, Maybank, Touch 'n Go, Google Wallet, Samsung Pay), with duplicate filtering
- Two currencies (MYR and KZT), categories, history and weekly breakdown

**Everywhere**
- Home-screen widgets, app shortcuts, a Quick Settings tile
- Weekly report and daily local backup

## Tech stack

| Area | Tools |
|---|---|
| Language | Kotlin, Coroutines, Flow |
| UI | Jetpack Compose, Material 3, Glance widgets |
| Architecture | Single activity, MVVM with StateFlow, repositories, simple DI through app containers |
| Storage | Room (SQLite) with migrations that keep user data |
| Background work | WorkManager, AlarmManager exact alarms, foreground service, NotificationListenerService |
| AI | Gemini API over REST: text, image and audio input, JSON actions, text-to-speech |
| Security | API key in EncryptedSharedPreferences (Android Keystore), cloud backup disabled for personal data |
| Testing | JVM unit tests for payment parsing, quick capture, digest parsing and task picking |

About 22,000 lines of Kotlin. I built it with AI coding assistants as a pair programmer and did the design, integration and debugging on my own phone.

## Architecture

```mermaid
flowchart LR
    UI[Compose screens] --> VM[ViewModels<br/>StateFlow]
    VM --> Repo[Repositories]
    Repo --> Room[(Room databases)]
    Repo --> Gemini[Gemini API]
    Notif[Bank notifications<br/>NotificationListener] --> Parser[Payment parser] --> Repo
    Work[WorkManager / alarms] --> Repo
    Widgets[Glance widgets] --> Repo
```

## Privacy

All personal data stays on the phone. The only network calls go to the Gemini API, with a key the user enters in the app.

## Run it

1. Open the project in Android Studio.
2. Connect an Android phone (Android 8.0+, API 26) and press **Run**.
3. In the app, open settings and paste your own [Gemini API key](https://aistudio.google.com/apikey).

The interface is currently in Russian.

## Roadmap

- [ ] Screenshots and a short demo video
- [ ] English interface
- [ ] Onboarding for first launch
- [ ] More unit tests for the study and food modules

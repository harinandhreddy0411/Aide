# Aide

A personal Android app that runs my college day: timetable, attendance against the 75% rule, and task reminders. Built for one user on one phone (Pixel 8a), so it is opinionated and has no accounts or backend.

Native Android, Java + XML, Material 3. Package `com.aide.app`.

## Features

**Timetable**
- Weekly timetable with labs kept separate from theory classes
- Meals, advisory, tutorial and self-learning hours handled as their own slot types
- Holidays and Saturday workdays: Aide asks the evening before, not the same day
- Semester import from a single JSON file (subjects, slots, dates, holidays), so a new semester is one import instead of retyping everything
- Calendar sync, with a cleanup tool that removes only the events Aide created

**Attendance**
- After each class a notification asks: Present, Bunked or Cancelled
- "Taken by another faculty" is chosen in-app by picking the subject that actually taught
- Classes you never mark stay unmarked and don't count; an evening reminder lists what is still open
- Per-subject percentage, a progress bar and how many classes you can still skip (or must attend) to stay at 75%

**Tasks and reminders**
- Quick add in plain language, plus optional Gemini-powered planning, edits by text, and photo input (bring your own API key)
- Home-screen widgets for the next item and today's agenda

**Look**
- Instagram-inspired flat UI with story-style tray, light and dark mode, and a Follow-phone option

## Privacy

- Everything lives in a local SQLite database and SharedPreferences on the device
- The Gemini API key is stored encrypted with the Android Keystore
- Network is used only for Gemini requests, and only when you use those features

## Permissions

| Permission | Why |
|---|---|
| Notifications | Per-class attendance prompts, reminders |
| Calendar read/write | Timetable and task sync |
| Boot completed | Reschedule alarms after a restart |
| Internet | Gemini requests |
| Usage access (optional) | Screen-usage tracking |

## Build

Requirements: Android Studio, JDK 17, Android SDK 35.

```
git clone https://github.com/harinandhreddy0411/Aide.git
cd Aide
./gradlew assembleDebug
```

Or open the folder in Android Studio, sync Gradle and press Run.

| Setting | Value |
|---|---|
| minSdk | 26 |
| targetSdk | 34 |
| compileSdk | 35 |
| Android Gradle Plugin | 8.6.1 |
| Gradle | 8.7 |

## Semester import

Settings → Semester → pick a JSON file. The file defines the semester dates, subjects, weekly slots, meal slots and holiday/workday questions. Importing replaces the existing timetable, subjects and attendance marks, so use it at the start of a semester.

## Project layout

```
app/src/main/java/com/aide/app/
  Schedule.java        resolves a day into classes, holidays and banners
  Attendance.java      mark-based attendance maths
  Agenda.java          alarms and notifications
  Db.java              SQLite schema and queries
  SemesterImport.java  JSON semester loader
  CalSync.java         calendar sync and cleanup
  Gemini.java          Gemini API client
  *Activity.java, *Fragment.java   UI
```

## Status

Personal project in active development. Releases are built through a GitHub Actions pipeline.

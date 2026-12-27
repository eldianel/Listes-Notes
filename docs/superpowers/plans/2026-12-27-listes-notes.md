# Listes & Notes Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans.

**Goal:** Build the Android app described in the spec, ending in an installable signed APK.

**Architecture:** Pure Kotlin core (model, rich text, crypto, sync decisions) tested on the JVM; an in-memory store backed by one JSON file per note; Compose UI over one ViewModel, with a native EditText for memos.

**Tech Stack:** AGP 8.13, Kotlin 2.2, Compose, OkHttp, kotlinx.serialization, androidx.biometric, Robolectric.

**Spec:** `docs/superpowers/specs/2026-12-27-listes-notes-design.md`

## Global Constraints
- minSdk 26, targetSdk 36, package `com.eldianel.listesnotes`, all user-visible text in French.
- 21 colours; 28-character short titles; previews of 2 / 5 / 8 lines.
- Signing key never committed.

## Review Focus
- Editing a note while a sync runs: the edit is never lost.
- Both devices edit the same note: both versions remain.
- Interrupted upload leaves a truncated file on the NAS: the local copy repairs it.
- Wrong code: rejected, nothing altered.
- A damaged local file: other notes still load, the file is kept aside.

## Tasks
- [x] 1. `data/`: `Note`, `NoteContent`, `RichText.toggle/setColor/normalize`, `sortNotes`, `searchNotes` — `RichTextTest`, `NoteQueriesTest`
- [x] 2. `security/NoteCrypto`: `lock`, `unwrapWithCode`, `changeCode`, `seal`, `open` — `NoteCryptoTest`
- [x] 3. `data/NoteStore`: `put`, `delete`, `flush`, `applyRemote(note, expectedRev)` — `NoteStoreTest`
- [x] 4. `sync/`: `RemoteStore`, `WebDavClient`, `SyncEngine.sync()` — `SyncEngineTest`, `WebDavClientTest` (MockWebServer)
- [x] 5. `settings/`, `security/DeviceKeys` (Keystore, fingerprint)
- [x] 6. `ui/`: home, list editor, memo editor, settings, colours, info — `UiTest` (Robolectric, with screenshots)
- [x] 7. README (installation, NAS set-up), signed APK

# Creator Studio

**A free, open-source, offline-first Android editor for video, motion graphics, photos and audio.**
No subscription. No watermark. No upload. No export limits. Every feature is built in the open under
Apache-2.0.

> **Build status: 0.15.0 (early preview, active development).**
> The planning engine, project storage, media import pipeline, GPU preview, preview audio and MP4
> export are written. The editor is **not feature-complete yet**. See
> [What works today](#what-works-today) and [Roadmap](#roadmap). Android-only code paths are compiled
> into the debug APK but have **not been run on a physical device yet** (no device or emulator was
> available in the build environment). This file never marks untested work as verified.

> **Download:** every push to `main` publishes a rolling pre-release named **Latest debug build**
> on the [Releases page](../../releases) with a generated changelog and the debug APK. Tagged
> builds (`v*`) create a normal release.

---

## Why this project exists

Mobile video editors usually lock the useful tools behind a subscription, add a watermark, cap export
quality, or upload your media to a server. Creator Studio takes the opposite position:

- **Offline by design.** Projects and media live on the device. There is no account and no backend. The app uses the internet only when you add an AI provider and load its model list.
- **Free, full feature set.** The goal is the whole professional toolkit (the "A to Z" list below)
  with no paywall and no watermark.
- **Exact math instead of guesses.** Speed is stored as exact fractions (`2.652x` is `663/250`, not a
  float), time is integer microseconds, and the same mapping drives preview and export so they do not
  drift apart.
- **One source of truth.** The same render plan, time mapper and audio mixer feed both the on-screen
  preview and the encoded MP4.
- **Readable, testable engine.** The core is pure Kotlin with JVM unit tests; the Android layer is thin
  and uses only platform APIs plus AndroidX/Compose. No heavyweight media SDK.

This repository implements the specification in `Android_Creator_Studio_Master_Implementation_Prompt.txt`
(Edition 1.0). Section by section status is tracked in
[docs/IMPLEMENTATION_STATUS.md](docs/IMPLEMENTATION_STATUS.md), with per-feature rows in
[docs/FEATURE_MATRIX.csv](docs/FEATURE_MATRIX.csv), every design choice in
[docs/DECISIONS.md](docs/DECISIONS.md), and test evidence in [docs/TEST_REPORT.md](docs/TEST_REPORT.md).

---

## At a glance

| Item | Value |
| --- | --- |
| Current build | 0.15.0 (versionCode 16), debug APK only |
| Package | `studio.creator.app` |
| Platform | Android 8.0+ (API 26+), target/compile SDK 35 |
| Language / UI | Kotlin 2.0.21, Jetpack Compose (Material 3) |
| Modules | `:core:model` (pure engine), `:core:project` (storage), `:app` (Android UI + media) |
| Engine tests | 110 JVM unit tests, all passing (99 model + 11 project); CI also passes on GitHub Actions |
| Build check | `./gradlew :app:assembleDebug` passes |
| License | Apache License 2.0 |
| Third-party runtime deps | AndroidX, Kotlin coroutines, kotlinx.serialization only |

---

## For reviewers, interviewers and funders

This is a real engineering project, not a mock-up. The short version:

**What is proven in this repository**

- A pure-Kotlin editing engine with exact rational speed/time mapping (verified to 1 microsecond over
  one simulated hour at 1.005x), deterministic undo/redo, keyframe and easing evaluation, a render
  planner, an audio mix planner and an export planner with live size estimates.
- 110 passing JVM tests covering speed math, time mapping, timeline operations, keyframes, easing,
  import validation, waveform peaks, frame planning, centre-crop geometry, frame/sample schedules,
  text styles, audio extraction, clip mute, trim, snapping and markers,
  export validation, project JSON persistence, atomic saves, `.bak` recovery, autosave recovery,
  checksummed backups, asset storage, clip audio (gain, fades, split behaviour) and colour looks
  (7 presets plus brightness, contrast, saturation and warmth, with undo/redo).
- A complete Android implementation of the pipeline: content-URI import with private copy and
  SHA-256 duplicate detection, MediaExtractor/MediaMetadataRetriever probing, MediaCodec frame and
  waveform decode, OpenGL ES 3 compositing, MediaCodec H.264/H.265 + AAC-LC encoding, MediaMuxer
  muxing, MediaStore publishing, and AudioTrack preview playback.
- A reproducible CI workflow (`.github/workflows/ci.yml`) that runs the unit tests and builds the
  debug APK on GitHub Actions, and a release workflow (`.github/workflows/release.yml`) that
  publishes the changelog and APK to GitHub Releases on every push.

**What is not proven yet (stated plainly)**

- The Android runtime paths (pickers, decode, GPU compositor, encoder, muxer, audio playback) compile
  but have not been executed on a device or emulator. They carry the status
  **Implemented-untested** until a device run passes.
- There is no signed release APK or Play Store listing yet.
- The editor is not feature-complete; see the roadmap below.

**Engineering talking points**

- **Exact rational rates.** `Rational` keeps user input like `2.652` without rounding and integrates
  speed ramps with exact fraction arithmetic instead of accumulating float error.
- **Shared render graph.** `FramePlanner` + `FrameGeometry` compute layer order, opacity keyframes
  and centre-crop UVs once; the OpenGL preview and the encoder both consume the same plan.
- **Codec handshake done right.** `Mp4Exporter` waits for each encoder's real `INFO_OUTPUT_FORMAT_CHANGED`
  format, buffers samples in a small `MuxSink` until video (and optional audio) formats are known,
  then starts MediaMuxer with track 0 = video, track 1 = audio.
- **One audio path.** Preview and export decode to PCM with the same decoder, mix with the same
  `PcmMixer` and map speed/reverse/hold through the same `TimeMaps` lookup.
- **Memory discipline.** Preview source bitmaps are recycled right after GPU composition, the export
  image cache is access-ordered and byte-budgeted, decoded layers are capped at 4096 px, PCM readers
  are closed on partial-open failure, and GL/encoder/muxer resources are released in `finally` blocks.
  Work runs on dedicated background threads; the main thread only updates state.

---

## What works today

Status words: **JVM-tested** = logic verified by JVM unit tests; **compiled** = Android code is built
into the APK but not yet run on a device.

### Engine and project system (JVM-tested)

- One authoritative `Project` document with schema version, stable IDs and project-relative media
  paths. Every edit is a validated `EditorCommand` that returns a new immutable project or a readable
  error. Undo/redo stores full revisions (100 deep), so undo is deterministic.
- Project workspace: create from starter formats, list, search, rename, duplicate, move to trash,
  restore, empty trash. JSON files are saved atomically (`tmp` + rename) with a `.bak` backup; corrupt
  files fall back to the backup; an autosave slot is recovered after a crash; backup export/import
  uses a SHA-256 envelope.
- **Exact speed and time mapping.** Enter any positive decimal (`2.652`, `0.317`, `1.005`) or
  fraction (`53/20`). Zero freezes the frame (hold); reverse is an explicit mode; stretch-to-duration
  fits the source window into a target length; speed ramps use piecewise linear rates with exact
  integration. Splitting a clip keeps the source window seamless across the cut.
- **Keyframes and easing.** Per-property keyframe tracks with linear, hold and eased curves (sine,
  quad, cubic, back, elastic, bounce, cubic-bezier). Used for opacity in the render planner.
- **Export planning.** Resolution, H.264/H.265, video/audio bitrate, SMART bitrate suggestion,
  target-size bitrate calculation, live decimal-MB size estimate with container overhead, validated
  before encoding.

### Media, preview and export (compiled; device run pending)

- **Import** photos/videos with the system Photo Picker and audio with the document picker. Files are
  copied into a private project asset folder (no storage permission), hashed with SHA-256 (same file
  is never stored twice), probed for real duration, size, rotation, codecs, frame rate, sample rate
  and channels. Unsafe paths, empty files, files over 8 GB and low free space are rejected.
- **Thumbnails and waveforms** are decoded once per asset and cached on disk. 0.12.0 draws the
  cached media thumbnails as a film strip on video/photo clips and the waveform on audio clips and
  on the lower half of video clips (hidden while the clip is muted).
- **GPU preview.** OpenGL ES 3 compositor draws the frame buffer at up to 720 px on a background GL
  thread. When OpenGL cannot start, the editor falls back to the Compose canvas preview. Since
  0.13.0 the app also switches the GPU preview off automatically (safe preview) when the last run
  stopped while the GPU preview was drawing; Settings → Preview & diagnostics has a manual switch.
- **Crash log (0.13.0).** A crash on the phone is saved on the device and shown on the next launch
  (and in Settings → Preview & diagnostics) with a Copy log button: version, device, stack trace and
  the last import/preview steps. Nothing is uploaded. Media probing now reads metadata from
  MediaExtractor track formats first, and only uses MediaMetadataRetriever as a fallback for a
  missing duration, because it can stop the app with a native decoder error on some files.
- **Preview audio.** Play decodes needed audio to cached PCM and streams the 48 kHz stereo mix
  through `AudioTrack` from the same mixer as export. Volume, fades, speed, reverse and hold match the
  export. Playback stops on pause, seek, edit and timeline end. Speed does not preserve pitch yet.
- **Audio-only export (0.12.0).** The same Export panel has "Save audio only (M4A)": it encodes the
  sound of the whole timeline, or of the selected clip, to AAC-LC in an M4A file with no video track
  and saves it to `Music/Creator Studio` (MediaStore). The file uses the same mix as the MP4 export
  and is far smaller (about 1 MB per minute at 128 kbps).
- **MP4 export.** Export panel with Export MP4, live progress and Cancel. H.264 or H.265 video through
  MediaCodec surface input with exact rational presentation timestamps and an AAC-LC audio track from
  the PCM mix. Writes a temp file, then publishes to `Movies/Creator Studio` through MediaStore on
  Android 10+ (app Movies folder on older versions) with `IS_PENDING`, so a failed or cancelled
  export leaves no partial file.

### Editing UI (compiled; not viewed on a device)

- Home screen (0.6.0): "New project" card opens a canvas picker (5 sizes, including 4:5), quick
  tools for Photo editor, Audio studio and Motion graphics, recent projects with a Delete action that
  moves to trash, and a Settings button. An "AI tools" tile opens Script, Captions and Auto edit;
  an honest "Soon" tile marks Templates.
- Settings screen: storage summary and location text, project/trash counts, Empty trash,
  autosave and history notes, version and license.
- AI provider setup (0.7.0): category-wise provider presets (Gemini, OpenAI, Anthropic, Groq, Cerebras,
  OpenRouter, Together, Fireworks, Mistral, DeepSeek, xAI, Perplexity, local Ollama / LM Studio and a
  custom OpenAI-compatible server). Save several API keys per provider; keys are tried in order.
  "Models" loads the live model list from the provider, searches it, and lets you pick a model for
  Default / Script / Captions / Auto edit. A key that returns 401, 403, 408, 429 or 5xx is skipped
  and the next key is tried.
- AI Studio (0.10.0, from 0.8.0/0.9.0): the bottom-bar AI Studio tab has three modes. Script writes a script
  from a topic; Captions splits pasted text into short timed caption lines; Auto edit turns a brief
  into `start-end | text` beats and cuts video clips at the beat boundaries. Each mode shows the
  provider and model picked for it, uses the same next-key failover, and shows the reply with Copy
  and the keys tried. A result can be applied to a chosen project as timed text clips and (for auto
  edit) cuts. True speech-to-text from audio is not built yet; captions start from text.
- Editor with preview, transport controls (play/pause, frame step, timecode), multitrack timeline
  (ruler, scrubbing, drag to move with edge snapping, tap to select, zoom, add track or color clip,
  markers), undo/redo, and panels for Clip (trim, mute, extract audio, split/duplicate/delete),
  Speed, Audio, Look, Ratio, Text and Export.
- New in 0.15.0: **Editing experience pass**. The timeline is now a viewport canvas with free zoom
  from 0.1 to 300 dp per second (slider, −/＋, Fit and two-finger pinch), so a 35 minute video can
  be zoomed out to minutes or in to single seconds; the old width cap is gone. Selected clips show
  two white trim handles that can be dragged directly, clips can be dragged to move with edge
  snapping, empty lanes pan on drag and set the playhead on tap, and a time chip follows a drag.
  The bottom dock is now context-aware like modern editors: with no clip selected it shows Media,
  Audio, Text, Color, Ratio and Export; with a video selected it shows video tools (Split, Trim,
  Speed, Volume, Look, Extract, Mute, Copy, Delete); audio, photo, text and color clips get their
  own tool sets. Panels that do not apply to a newly selected clip close automatically. Volume and
  fades use sliders with a live dB / seconds readout and quick dB presets.
- New in 0.14.0: **Long-video timeline fix**: the timeline zoom is capped so a long video (for
  example 35 minutes) never makes the timeline box wider than Compose can lay out. This was the
  crash after import shown by the 0.13.0 crash log (stack trace in the Compose measure pass, 35
  minute 720p video on a vivo V2312). The ruler now picks tick and label steps from the zoom and
  draws only the visible part.
- New in 0.13.0: **Crash log and safe preview**: a dialog on the next launch shows the last crash
  with Copy log; Settings → Preview & diagnostics has a GPU preview switch and the crash log. The
  gallery picker launch is guarded and falls back to the system file browser if it fails.
- New in 0.12.0: **Text styles**: 8 style presets (Classic, Bold, Outline, Highlight, Neon, Caption,
  Title, Note), 4 fonts, bold/italic, size, colour swatches, top/middle/bottom position; the same
  style is drawn by the GPU compositor, the fallback preview and the export. A selected text clip can
  be edited in the Text panel as one undoable edit.
- New in 0.12.0: **Audio extraction and mute**: any video with sound gets "Extract audio", which
  puts its sound on a synced audio clip on the Audio track and mutes the video so the sound plays
  once; the new audio clip can be edited, split, moved, volume/fade changed, or saved alone as M4A.
  "Mute clip" switches the sound of an audio or video clip off without deleting it.
- New in 0.12.0: **Clip bar and Clip panel**: selecting a clip shows a context bar above the dock
  with Split, Trim, Speed, Volume, Mute, Extract audio, Look, Edit text, Duplicate and Delete, plus
  a Clip panel with start/end trim fields, actions and marker cleanup. A flag button on the timeline
  header adds a marker at the playhead.
- New in 0.4.0: **Clip audio panel** for volume (−60 to +24 dB) and linear fade-in/fade-out. Changes
  are one undoable edit and apply to both preview and export. Splitting a clip keeps the fade-in on
  the left part and the fade-out on the right part.
- New in 0.5.0: **Color look and filters panel** for photo and video clips: 7 presets (None, Vivid,
  Warm, Cool, Mono, Film, Fade) plus brightness, contrast, saturation and warmth sliders. The GPU
  shader applies the grade in both preview and export as one undoable edit; the original file is
  never changed. The Compose fallback preview does not show the grade.

---

## Architecture

```
┌────────────────────────────── app (Android) ──────────────────────────────┐
│  Compose UI  ──►  StudioViewModel  ──►  EditorCommand / UndoStack          │
│                       │                                                   │
│        ┌──────────────┼─────────────────┬──────────────────┐              │
│        ▼              ▼                 ▼                  ▼              │
│  media/ import,   render/ GLES3     audio/ PcmDecoder,   export/          │
│  probe, frames,   compositor,       PcmMixer (gain,      Mp4Exporter,     │
│  waveforms        text, preview     fades, speed),       MuxSink,         │
│                                     PreviewAudioPlayer   ExportDestination│
│        │              │                 │                  │              │
│        └──────────────┴───────┬─────────┴──────────────────┘              │
│                               ▼                                           │
│                  core:model (pure Kotlin engine)                          │
│   Project, Rational, TimeMaps, FramePlanner, FrameGeometry,               │
│   AudioPlanner, AudioMath, EncodeSchedule, ExportPlanner,                 │
│   Keyframes/Easing, TimelineOps, EditorCommand/UndoStack                  │
│                               ▼                                           │
│                  core:project (pure Kotlin storage)                       │
│   ProjectRepository: JSON codec, atomic save, .bak, autosave,             │
│   trash, asset directories, checksummed backup envelope                   │
└───────────────────────────────────────────────────────────────────────────┘
```

**Preview flow:** `FramePlanner.layersAt(project, time)` → decode visible image/video frames on a
background thread → `GlPreviewCompositor` renders the plan to a bitmap → Compose draws it. Source
bitmaps are recycled after composition.

**Export flow:** `EncodeSchedule` gives frame count and PTS → `FramePlanner` + `GlCompositor` draw
each frame into the encoder input surface → MediaCodec encodes video → `PcmMixer` mixes audio through
`TimeMaps` with gain and fades → MediaCodec encodes AAC-LC → `MuxSink` waits for both real output
formats, then MediaMuxer writes the MP4 → `ExportDestination` publishes it.

**Audio flow (shared by preview and export):** `AudioPlanner.mixClips` selects clips (track mute,
solo, disabled clips and silent assets are respected) → `PcmDecoder` decodes each needed asset to
raw PCM16 → `PcmMixer` resamples and mixes at 48 kHz stereo with linear interpolation, block-cached
file reads, clip gain and fade envelope.

### Repository layout

```
app/            Android app: Compose UI, view model, theme,
                media/ (importer, probe, frame + waveform decode, caches, frame reader),
                render/ (OpenGL ES 3 compositor, GPU preview, text rasterizer),
                audio/ (PCM decoder/mixer, preview audio player),
                export/ (MP4 exporter, MediaStore destination)
core/model/     Pure Kotlin engine (no Android imports), JVM unit tested
core/project/   Project persistence (no Android imports), JVM unit tested
gradle/         Version catalog and Gradle wrapper
docs/           Implementation status, decisions, feature matrix, test report
.github/        CI workflow (unit tests + debug APK artifact)
```

---

## Reliability, memory and responsiveness

The goal is no crashes, memory leaks, out-of-memory errors or ANRs. What the code does today:

- **Bounded memory.** Preview frames are downscaled to 720 px and freed after composition. Export
  decodes images/video at no more than 4096 px; the image cache is access-ordered and capped at 96 MB,
  recycling evicted bitmaps. PCM is streamed in 2048-frame blocks; whole audio files are never held
  in RAM.
- **Resource cleanup.** GL contexts and buffers, MediaCodec encoders/decoders, surfaces, muxer,
  extractors, retrievers, PCM readers and AudioTrack are released in `finally` blocks on success,
  error and cancellation. Partial PCM-reader opens close already-opened files.
- **No main-thread heavy work.** Import copy, probing, frame/waveform decode, PCM decode, mixing,
  composition and encoding run on background threads/executors; UI state is updated through a
  `StateFlow`.
- **Cancellation.** Export and preview jobs are coroutines; Cancel stops the job, deletes the temp
  file and leaves no partial output. Preview decodes check cancellation between steps.
- **Input validation.** Speed, trim, stretch, fade, volume, bitrate, target size, import size, free
  space and file type are validated with readable errors before any work starts.
- **Crash-safe storage.** Atomic writes plus `.bak` fallback plus autosave; corrupt or tampered
  backups are rejected.

**Still required to prove these claims:** a device soak test (long timeline, 4K/8K export, repeated
open/close, low storage, process kill during export), a LeakCanary/Android Studio Memory Profiler
pass and macrobenchmark/ANR traces. These need real hardware and are part of the next milestone. No
software project can honestly promise "zero bugs"; this one promises that every known gap is listed.

---

## Roadmap

Status values: `[x]` built (see status table for JVM-tested vs compiled), `[ ]` not started.

### Now (build 0.4.x)
- [x] Exact speed/time engine, timeline commands, undo/redo, persistence, backups
- [x] Media import, probing, thumbnails, waveforms
- [x] GPU preview compositor with fallback
- [x] Preview audio playback (volume, fades, speed/reverse/hold)
- [x] MP4 export (H.264/H.265 + AAC-LC) and MediaStore publishing
- [ ] First device run and fixes for every Android-only path
- [ ] Instrumented golden-frame compositor test, encoder round-trip test, A/V sync measurement

### Next: complete the editor core
- [ ] On-device trim handles and ripple / roll / slip / slide edits
- [ ] Snapping, markers, waveform-accurate audio trimming
- [ ] Pitch-preserving time stretch and pitch shift (WSOLA / phase vocoder)
- [ ] Speed-ramp graph editor UI and keyframe/graph editor UI (curve handles, motion paths)
- [ ] Transitions, effects, color correction, LUT, scopes
- [ ] Text styling: fonts, size, colour, outline, shadow, position, animation presets
- [ ] Photo editor: crop, rotate, filters, adjustments
- [ ] Export as a foreground service/job queue that survives app kill; interleaved muxing

### Later: the full "A to Z" toolkit
- [ ] Audio: pan, EQ, compressor, noise reduction, voice effects, beat detection, sound library
- [ ] Captions: manual editor and on-device speech recognition (offline model packs)
- [ ] Templates, `.cstudio` archive with bundled media, project interchange
- [ ] Asset store / catalogs with offline downloads
- [ ] Plugin SDK and registry
- [ ] AI workspace with local or user-supplied providers (never required, never uploaded by default)
- [ ] Localisation (English + Hindi first), accessibility pass, large-screen layouts
- [ ] Signed release build, reproducible APK, GitHub Releases, Play Store listing

The full specification-scoped backlog lives in [docs/IMPLEMENTATION_STATUS.md](docs/IMPLEMENTATION_STATUS.md).

---

## Build from source

Requirements: JDK 17, Android SDK Platform 35, Build-Tools 35.0.0. The Gradle wrapper is included.

```bash
# Point the build at your Android SDK
echo "sdk.dir=/path/to/Android/sdk" > local.properties

# Engine unit tests (57 tests)
./gradlew :core:model:test :core:project:test

# Debug APK -> app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleDebug
```

Install the debug APK with `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
Only a debug build is produced today; release signing keys are owned by the maintainer and are not
in this repository.

### Test coverage and limits

- **Covered on the JVM:** speed parsing and time mapping, timeline operations, undo/redo, keyframes
  and easing, export planning, frame/sample schedules, fade envelope and audio math, import model
  validation, waveform peaks, project persistence and backups, asset storage.
- **Not yet executed anywhere:** everything that calls Android APIs. Picker flows, media copy, probing,
  MediaCodec decode, OpenGL composition, encoder/muxer, MediaStore and AudioTrack playback must be run
  on a device before they can be called verified. See [docs/TEST_REPORT.md](docs/TEST_REPORT.md).

---

## Contributing

Contributions are welcome: bug reports, device test results, code and docs.

1. Open an issue that describes the problem or the feature, ideally with the spec section ID (for
   example `S06`, `R03`, `T04`).
2. Keep engine logic in `core:model` / `core:project` (pure Kotlin, unit tested) and keep Android
   code thin.
3. Add or update tests for logic changes, run the two commands above, and report what you tested on a
   real device.
4. Follow the existing style: readable names, validated commands, no fake progress, no hidden
   network calls, no placeholder UI that claims a feature exists when it does not.

Design changes should add an entry to [docs/DECISIONS.md](docs/DECISIONS.md).

---

## FAQ

**Is it free?** Yes. Apache-2.0, no subscription, no watermark, no export cap.

**Does it need internet?** Not for editing. The app uses the internet only when you load AI model lists from a provider you added in Settings → AI providers, or when you use an AI tool such as AI script.

**Is it ready for daily use?** No. It is an early preview. The engine is tested; the Android UI and
media pipeline still need their first device run, and many editor features are not built yet.

**Why are some features marked "compiled" instead of "done"?** Because the build environment has no
Android device or hardware-accelerated emulator. Code that compiles but has not run cannot be claimed
as working.

**Can I use it commercially?** Apache-2.0 allows commercial use. The name and logo are provisional and
should be checked before a public store release.

---

## License

Apache License 2.0. See [LICENSE](LICENSE).

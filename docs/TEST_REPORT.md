# Test report

Date: 23 December 2026 (build 0.15.0; also 0.14.0, 0.13.0, 0.12.0, 0.11.0, 0.10.0, 0.9.0, 0.8.0, 0.7.0, 0.6.0, 0.5.0, 0.4.0, 0.3.1, 0.3.0, 0.2.0 on 22 December 2026 and 0.1.0 on 21 December 2026). Environment: Linux x86_64, 2 vCPU, 4 GB RAM, no Android device or emulator.
Toolchain: JDK 17, Gradle 8.9, Android SDK Platform 35, Build-Tools 35.0.0, AGP 8.7.3, Kotlin 2.0.21.

## Commands run

```bash
./gradlew :core:model:test :core:project:test
./gradlew :app:assembleDebug
```

## Results

| Check | Result | Evidence |
| --- | --- | --- |
| `:core:model:test` | PASS, 99 tests, 0 failed, 0 skipped | `core/model/build/test-results/test/*.xml` (11 + 9 + 10 + 14 + 7 + 7 + 10 + 8 + 10 + 13) |
| `:core:project:test` | PASS, 11 tests, 0 failed, 0 skipped | `core/project/build/test-results/test/*.xml` (7 + 4) |
| `:app:assembleDebug` | PASS | `app/build/outputs/apk/debug/app-debug.apk` (10,285,729 bytes, SHA-256 `f7f6a4816d80881db5f961164b65d277948768584bd6fc155bae0fb10c81561e`, versionName 0.15.0, versionCode 16) |
| Install and launch on device | NOT RUN | No device or emulator with hardware acceleration in this environment. |
| UI interaction checks (Compose instrumentation) | NOT RUN | Requires device or emulator. |
| GitHub Actions CI (unit tests + debug APK) | PASS | Run 50995716621 on commit `ed93296` (build 0.4.0); the 0.5.0 commit is checked by the same workflow on push. |

## Changes in 0.15.0 checked by this run

The 0.14.0 build fit on the phone but the feedback was that editing is hard: the timeline could not
be zoomed freely on a long video, only text boxes could trim, and the tool dock was one long flat
row that did not follow the selected clip.

Changes in 0.15.0:

- New `ui/EditorTimeline.kt`: the timeline is drawn in a viewport-sized canvas and scrolled by a
  pixel offset, so the layout node is never wider than the screen. The 24,000 dp width cap from
  0.14.0 is removed. Zoom range is 0.1 to 300 dp per second with a log slider, − / ＋ buttons,
  a Fit button and two-finger pinch that zooms around the fingers. Only visible ruler ticks, clip
  tiles, waveform bars and labels are drawn (each capped), so long timelines stay cheap.
- The ruler shows 0.1 s / 0.2 s steps when zoomed in and minutes when zoomed out. The playhead
  follows playback and jumps into view.
- Direct manipulation: drag a selected clip's white handles to trim left/right with a live preview
  and a start–end time chip, drag a clip to move it with snapping on release, drag an empty lane
  to pan (the gesture yields to the track list scroll when vertical), tap an empty lane to
  deselect and move the playhead, drag the ruler to scrub. Trims commit through
  `StudioViewModel.trimClipTo` → `EditorCommand.TrimClip` (one undoable edit).
- `EditorScreen` context dock: tools depend on the selected clip. No selection: Media, Audio,
  Text, Color, Ratio, Export. Video: Split, Trim, Speed, Volume, Look, Extract (disabled when the
  video has no sound), Mute, Copy, Delete, Media, Ratio, Export. Audio: Split, Trim, Speed, Volume,
  Mute, Copy, Delete, Media, Ratio, Export. Photo: Split, Trim, Look, Copy, Delete. Text: Edit text,
  Split, Trim, Copy, Delete. Color: Split, Trim, Copy, Delete. A selection header shows the clip
  name, kind, duration and a Deselect button. `selectClip` closes a panel that does not apply to
  the new clip kind.
- `AudioPanel` now uses sliders: volume from −60 to +12 dB with a one-decimal readout and the
  existing quick dB chips, plus fade-in and fade-out sliders capped at half the clip (max 5 s).
  Apply still commits one undoable edit.
- Not verified on a device: no device or emulator is available here. The code compiles, the 110
  JVM tests pass, and the debug APK builds. Pinch zoom, drag trim and the context dock need a
  phone check.

## Changes in 0.14.0 checked by this run

0.13.0's crash log arrived from a vivo V2312 (Android 15, SDK 35). The trace and steps show:

- import of `43923.mp4` (53,789,228 bytes, 1280x720, 2,122,404,000 us = about 35.4 minutes) copied,
  probed and added to the timeline with no error, then the app closed in a Compose measure pass
  (`BoxWithConstraints` → `Column` → `RowColumnMeasurePolicy`).
- Cause found in review: `TimelineArea` set the timeline width to `(durationSeconds + 2) *
  pixelsPerSecond` dp = (2122 + 2) * 70 dp ≈ 148,680 dp ≈ 446,000 px at density 3. Compose
  cannot represent a layout size above about 262,143 px, so the first layout after the clip was
  added threw. Short clips never reach the limit, which is why only real long videos crashed.

Fix in 0.14.0:

- `EditorScreen` caps the zoomed timeline width at `MAX_TIMELINE_WIDTH_DP = 24,000` dp: `pps =
  pixelsPerSecond.coerceIn(minPps, maxPps)` with `maxPps = 24,000 / totalSeconds`. A 35 minute
  video gets about 11 dp/s instead of 70; the zoom − / ＋ buttons stay inside the same limit. The
  timeline is always at most 24,000 dp wide, far below the Compose size limit at any density.
- The ruler picks major, minor and label steps from the zoom (for example 1 s ticks, 5 s major
  ticks, 10 s labels at 11 dp/s) and draws only the visible part of the timeline, so long videos
  do not create thousands of text layouts on each draw.
- Not verified on a device: the fix compiles and all 110 JVM tests pass. The next phone run should
  import the same 35 minute video without closing.

## Changes in 0.13.0 checked by this run

The 0.12.0 guards did not stop the crash reported from the phone. Without a device the crash could
not be reproduced, so 0.13.0 makes the crash itself visible and removes the most likely native
causes found in review.

- **Crash log on the device.** New `CrashReporter` + `StudioApplication` install a global uncaught
  exception handler. A crash writes version, device, thread, GPU preview state, stack trace and the
  last import/cache/preview steps to app storage. The next launch (and Settings → Preview &
  diagnostics) shows it in a dialog with Copy log / Close. Import, cache and preview steps write
  short trace lines, so even a native crash that no try/catch can catch leaves the last step on
  record. Nothing is uploaded.
- **Safer metadata probe.** `MediaProbe.probeMotion` now reads duration, width, height, rotation,
  frame rate and bitrate from `MediaExtractor` track formats. `MediaMetadataRetriever` is only a
  fallback for a missing duration (one call) instead of five metadata reads on every file, because
  its native decoder can stop the app on some files without a catchable exception. Duration keys
  are read safely for Long, Int or Float values.
- **GPU preview safe mode.** `GlPreviewCompositor` marks app prefs while the first frames of a
  session draw and clears the mark afterwards. If the process stops during that draw (native GPU
  driver crash), the next launch sees the mark, switches GPU preview off and uses the Compose
  preview; the crash dialog says so. All `Throwable`s on the GL path now fall back instead of
  crashing the thread. Settings → Preview & diagnostics has a manual GPU preview switch.
- **Picker launch guard.** Launching the gallery picker or audio picker is wrapped; if the
  picker activity cannot open, Home opens the system file browser instead and shows the error. The
  editor shows the error as a message.
- **Preview frame lifetime fix.** When the GPU composite succeeded, the top source frame in
  `EditorUiState.previewFrame` was recycled while the state still pointed to it. The shown frame is
  now kept until it is replaced.
- **Not verified:** the crash on the phone is still not reproduced here. Import, crash dialog,
  safe preview and settings switch compile only and were not run on a device. The next phone run
  should either work or produce a crash log to copy from the dialog or Settings.

## Changes in 0.12.0 checked by this run

0.12.0 answers the phone feedback: import crash, auto aspect ratio, text styles, timeline and audio.

- **Crash guards on import and preview.** `createProjectWithMedia`, `openEditor`, `importMedia`, the
  import loop and the preview frame job now catch every failure (including `OutOfMemoryError`
  while decoding a large video or photo frame) and show a message or placeholder instead of
  closing the app. `VideoFrameReader`, `FrameExtractor.decodeSampledImage`, `MediaCaches` and
  `GlPreviewCompositor` also catch out-of-memory errors. The import copy drops the per-file fsync
  and uses a 1 MB buffer. The root cause of the reported crash was not reproduced without a
  device; these guards cover the uncaught-exception paths found in review.
- **Auto aspect ratio.** The canvas now takes the exact shape of the first imported video or photo
  (short side 1080, even long side), not only 9:16 / 16:9 / 1:1. The preview frame is drawn in that
  shape without rounded corners. The Ratio panel has a new "Auto · match media" action and the Clip
  panel has "Fit canvas to this clip"; both call `applyCanvasFromMedia()` and use the same undoable
  `SetCanvas` command.
- **Text styles.** New `TextStyleSpec` on `Clip` (font, bold, italic, scale, fill colour, outline
  colour and width, box colour, position) with 8 presets and 8 colours in `TextStylePresets`.
  `TextRasterizer` draws outline, box, position and fonts; the GPU compositor, the Compose fallback
  and the export share the spec. New `EditorCommand.SetTextStyle` edits text, style and duration of
  a selected text clip as one undoable edit; `AddTextClip` accepts a style. The Text panel is rebuilt
  with preset cards, font/pill toggles, size slider, colour swatches, position pills and separate
  "Apply to selected clip" / "Add as new" actions when a text clip is selected.
- **Clip tools on the timeline.** A context bar above the tool dock lists the selected clip's tools
  (Split, Trim, Speed, Volume, Mute/Unmute, Extract audio, Look, Edit text, Duplicate, Delete). New
  Clip panel trims by start/end seconds, mutes, extracts audio, splits, duplicates, deletes and
  clears markers. Timeline clips show cached media thumbnails as a film strip, waveforms on audio
  clips and on the lower half of video clips (hidden while muted), a muted label, snapping to the
  start and other clip edges within 10 dp, and marker flags on the ruler (flag button in the header
  adds a marker at the playhead).
- **Audio extraction, mute and M4A export.** `Clip.muted` is skipped by `AudioPlanner.mixClips`
  (preview, MP4 and M4A). `TimelineOps.extractAudio` copies the sound of a video clip onto a synced
  audio clip on the Audio track and mutes the video; `SetClipMuted` and `SetClipAudio` edit it. New
  `AudioExporter` encodes AAC-LC into an M4A file with no video (whole timeline or selected clip) and
  `ExportDestination.publishAudio` saves it to `Music/Creator Studio`; the Export panel has a new
  "Save audio only (M4A)" card with scope pills, progress, cancel and result.

Checked by 11 new JVM tests (`TextAudioTimelineTest`, 99 model + 11 project = 110): preset validity;
add/set text style with undo/redo and name/duration updates; rejection of bad style values, empty
or long text, short duration and non-text clips; audio extraction creating a synced audio clip,
muting the video, updating the audio plan, rejecting repeats, silent videos and non-video clips;
mute set/unset and planner filtering; trim command head/end with undo and clamping to the source;
snapping to clip edges within tolerance; marker add/clear/undo; and `FramePlanner` carrying the text
style.

Checked by build only: `:app:assembleDebug` passes. Not tested on a device: the crash guards, import
speed, the real photo picker flow, text rendering in GPU preview and export, the new panels
(Text, Clip, Audio, Ratio, Export) and dialogs, thumbnails and waveforms on the timeline, M4A export
and MediaStore audio publish, audio extraction playback sync, snapping and marker drawing.

## Changes in 0.11.0 checked by this run

0.11.0 fixes four flows reported from the phone screenshots.

- New Project is media-first: pick videos or photos (or audio), then the project is created and the
  canvas fits the first file. The aspect ratio is not asked before the picker. A new Ratio tool
  (and the canvas label in the editor top bar) changes the canvas later with eight presets. The
  change is one undoable `EditorCommand.SetCanvas`; clips keep their timing and the export plan
  follows the new canvas. Two new JVM tests cover valid change, undo/redo, clip preservation and
  rejection of odd, too large or bad-fps values.
- Import runs in two phases: copy and probe, then add all clips in one state update. Thumbnails and
  waveforms are built afterwards in a background job; the timeline no longer waits for them.
- The Add AI provider dialog is a custom scrollable dialog that opens on an "All (15)" grid of every
  built-in provider with category pills, a two-step form and gradient Save. The model dialog uses the
  same shell. The Settings empty state lists the built-in providers.
- Editor panels are restyled with the shared kit; the Text panel has a bigger input, duration pills,
  a start-time readout and a full-width Add button.

Checked by build only: `:core:model:test` (88 tests) and `:core:project:test` (11 tests) passed;
`:app:assembleDebug` passes. Not tested: any screen on a device or emulator, the system photo picker
flow, measured import speed, the dialog layout on small screens and the new aspect-ratio flow.

## Changes in 0.10.0 checked by this run

0.10.0 is a UI pass. New `StudioUi.kt` holds the shared pieces: bottom navigation with four tabs
(Home, AI Studio, Projects, Settings), top bars, gradient buttons, pills, cards, coloured project
thumbnails and an `AdaptiveGrid`/`AdaptivePage` pair that sets column count and max content width
from the available space.

- Home: gradient New project hero, quick tools grid (AI Studio, Photo editor, Audio studio, Motion
graphics, Widescreen video, Templates marked Soon), recent projects grid with thumbnails and
duration, and a full-screen New project dialog with aspect-ratio cards, name field and Create.
- Projects: Active/Trash pills, search, adaptive grid of project cards (Open, Rename, Duplicate,
Delete, Restore, Empty trash).
- Settings: section cards for AI providers, storage, editor and about; provider cards show status,
keys, models and actions.
- AI Studio: mode cards for Script, Captions and Auto edit, provider card, brief form, result card
and apply card. Two panes side by side at 860 dp and wider.
- Editor: compact top bar with undo, redo and Export; compact layout is preview, transport,
timeline, panel, tool dock. At 840 dp and wider the inspector panel sits on the right and the tool
dock sits under the timeline. Timeline height is capped and scrolls when there are many tracks.

Checked by build only: `:core:model:test` (86 tests) and `:core:project:test` (11 tests) passed;
`:app:assembleDebug` passes. Not tested: any screen on a device or emulator, phone and tablet
layout rendering, rotation, bottom-bar navigation and the new dialog. No screenshot or
instrumentation run was possible in this environment.

## Changes in 0.9.0 checked by this run

0.9.0 adds the Captions and Auto edit tools and turns the AI script screen into one AI tools
screen with three modes (Script, Captions, Auto edit). Each mode uses its own provider/model pick
(`AI_PROVIDER.pick(settings, feature)`), the same chat call and next-key failover as 0.8.0, and
can apply its result to a chosen project:

- Script and Captions: reply lines are cleaned, then `CaptionPlanner.cues` gives each line a share
  of the video length by text size. `AutoEditOps.addCaptions` adds them as timed text clips.
- Auto edit: the reply format is `start-end | text` (seconds). `AiEditPlan.parse` accepts decimals
  and clamps to the video length. `AutoEditOps.apply` splits video clips at beat boundaries and
  adds the text clips. Existing clips are kept unless split.

Checked by 14 new JVM tests (`AiToolsTest`, 97 tests in total with 11 in `:core:project`): caption
and edit prompt text and limits; caption line cleaning (numbering, bullets, bold, quotes, brackets,
long lines, 300 cue cap); time distribution by text length and full coverage of the length; edit
plan parsing of good, decimal, textless, negative, reversed and past-the-end lines; clamping to the
video length; adding captions as text clips; splitting only video clips at beat boundaries; edge
boundaries not splitting; cut-only plans; empty or too-short steps returning an error; empty project.

Not tested: `AiClient.chat` over the real network, failover against a live provider, the AI tools
screen, mode chips, project chips, the Apply button, and saving the applied edits to a project file.
The parse and apply code is tested on the JVM; the screen and file write compile into the debug APK
only. No device run and no live provider call was made.

## Changes in 0.8.0 checked by this run

0.8.0 adds the first AI tool that calls a provider: the AI script screen (home tile "AI script").
It shows the provider and model picked for the Script feature, takes a topic and a target length
(5 to 600 seconds), sends one chat request through `AiClient.chat`, and shows the reply with a Copy
button. The chat call reuses the same key loop and failover rule as the model list (401, 403, 408,
429, 5xx move to the next key) and reports which keys were tried.

Checked by 9 new JVM tests (`AiChatTest` in `:core:model`, 83 tests in total with 11 in
`:core:project`): chat URL for OpenAI, Gemini and Anthropic styles (with `models/` prefix removed);
request bodies for all three styles (model, system and user message, token limit); reply parsing for
plain text, OpenAI content parts, Gemini parts and Anthropic content blocks; broken or odd JSON
gives an empty string without throwing; provider pick prefers an explicit Script model, skips
disabled, invalid or model-less providers, and accepts a keyless local provider; script prompt text
includes topic, duration and word hint and clamps the duration.

Not tested: `AiClient.chat` over the real network, failover against a live provider, the AI script
screen, its Copy button and the provider status card. They compile into the debug APK only; no
device run and no live provider call was made.

## Changes in 0.7.0 checked by this run

74 JVM tests passed in that run (64 before + 10 new `AiProvidersTest` in `:core:model`). New tests cover:
model list URL and auth headers for OpenAI, Gemini and Anthropic styles; parsing of sample model
list replies; the next-key rule (401, 403, 408, 429, 5xx) and key order; preset catalog; provider
validation (name, URL, https for remote, key required except local addresses); per-tool model
fallback to the default model; add/rename/assign/model-list/disable/remove edits; unique id creation;
settings JSON round-trip and broken-text fallback; key hint masking.

Not tested: `AiClient.fetchModels` (real HTTP call), `AiSettingsStore` file write, the provider
dialogs and the model search dialog. They compile into the debug APK only; no device run and no
live provider call was made. Model download over the real network, key failover against a live
provider, and key persistence across app restarts are unverified.

## Changes in 0.6.0 checked by this run

0.6.0 changes UI only: a redesigned home screen (New project canvas picker with five formats, Photo
editor / Audio studio / Motion graphics tools, "Soon" tiles for Templates, AI studio and Auto edit,
Delete on each recent project, Settings button), a new Settings screen (storage and export location
notes, counts, Empty trash with confirmation, editor notes, planned-AI note, version and license).

Checked by compile and APK build only: no UI test and no device run. Deletion still calls the same
`StudioViewModel.deleteProject` → `ProjectRepository` trash path that already existed. The home
"Delete" action and Settings screen have not been viewed on a device.

## Changes in 0.5.0 checked by this run

0.5.0 adds colour looks for photo and video clips: 7 presets plus brightness, contrast, saturation
and warmth, stored on the clip, resolved by `ColorLooks`, applied by `GlCompositor` in preview and
export, and edited through one undoable `SetClipLook` command.

Checked by unit tests (`LookTest`, 7 tests): default look is identity; Mono removes colour; Vivid
raises saturation and contrast within shader limits; warmth shifts red and blue in opposite
directions; stored out-of-range values are clamped; `setClipLook` rejects a missing clip, NaN and
out-of-range values and does not touch undo; one execute stores all five fields; undo and redo
restore them; audio, text and colour clips are rejected; `FramePlanner` carries the resolved look
for visual layers and identity for other layers.

Checked by compile and APK build only: the Look panel and sliders in `EditorPanels`, the ViewModel
state and `applyClipLook`, the toolbar button, and the colour-grade shader path in `GlCompositor`
(channel gain, contrast, brightness, luminance-based saturation). Not run on a GPU device. The
Compose fallback preview draws source frames without the grade.

## Changes in 0.4.0 checked by this run

0.4.0 adds clip audio gain and linear fades, plus a memory-safety pass on the preview and export
paths.

A review pass over the 0.4.0 code fixed the following before this run: the fresh GPU composite was
being recycled right after it was handed to the UI state (it is now owned by the state and only
recycled when it never reaches the screen); PCM frame conversions and the fade-length check were
made overflow-safe for very large values; the fade-length test now includes `Long.MAX_VALUE` cases.

Checked by unit tests: `TimelineOps.setClipAudio` validation (volume range −60..+24 dB, non-finite
values, negative fades, fades longer than the clip including overflow cases, missing clip), one-step
undo/redo through `EditorCommand.SetClipAudio`, split keeping only the outer fade on each part, and
the `AudioMath.fadeGain` linear envelope (rise, fall, overlap, out-of-range frames, zero-length clip).

Checked by compile and APK build only: Audio panel and `StudioViewModel.applyClipAudio`; fade envelope
applied in `PcmMixer` for preview and export; preview source bitmaps recycled after GPU composition
and the displayed composite kept alive; export image/video decode capped at 4096 px with an
access-ordered 96 MB bitmap cache; `PcmMixer` closing already-opened readers when a later file fails
to open; `PreviewAudioPlayer` closing the mixer even when track start fails.

## Covered by unit tests

- `RenderAndEncodeTest` (8): frame planner layers with opacity keyframes, source time mapping through
  2x speed, disabled clips excluded; centre-crop UV for portrait, landscape and equal aspect (no
  crop); export frame count and PTS at 30 fps and 30000/1001 fps; PCM sample schedule rounding up and
  AAC 1024-sample padding; audio planner skips silent images and disabled clips, respects mute and
  solo; export settings validation; decibel-to-gain, interpolated PCM16 frame reading and (new in
  0.4.0) the linear fade envelope.
- `TimelineAndHistoryTest` (11): seamless split with source continuity; split rejection outside the
  clip; speed change recalculates timeline duration; stretch is the inverse operation; hold keeps
  duration; undo/redo restores exact revisions; failed command leaves history unchanged; duplicate and
  remove; text track creation; rename validation; (new in 0.4.0) clip audio validation with one-step
  undo, and split keeping the fade-in on the left part and fade-out on the right part.
- `MediaAndWaveformTest` (10, added in 0.2.0): importing video adds the asset and a clip with the
  probed duration; still images use an explicit or default 5 s duration; audio creates an audio track
  and is rejected on a video track; the same SHA-256 reuses the existing asset but still adds a clip;
  missing duration and path clashes are rejected; unsafe asset ids and relative paths are rejected;
  import undo/redo restores asset and clip together; rotated assets swap oriented dimensions; PCM16
  peak buckets; resampling keeps the maximum peak per bucket.
- `SpeedAndTimeTest` (10): exact parsing of 2.652, 0.317, 1.005 and fractions; rejection of negative,
  text, NaN, Infinity and zero denominator; constant, slow-motion, reverse, hold and ramp source
  mapping; 1-hour drift at 1.005x stays within 1 microsecond; stretch rate reduces to 3/1; clock and
  timecode formatting.
- `KeyframesAndExportTest` (7): linear and hold interpolation; 13 eased curves hit exact endpoints;
  keyframe replace and ordering; clip-local animated property; export size examples from the spec
  (10 min at 2 Mbps + 128 kbps = 159.6 MB, 1 hour = 957.6 MB) with overhead; target-size bitrate
  calculation and impossible-target rejection; smart bitrate scales with resolution, fps and codec.
- `ProjectRepositoryTest` (7): JSON round trip with 2.652x speed and Hindi text; corrupt primary file
  falls back to `.bak`; autosave recovery after simulated crash; list, duplicate, trash, restore;
  backup envelope checksum rejects tampering; unknown future fields ignored and unsafe project IDs
  rejected; schema v1 JSON markers and emoji/Unicode round trip.
- `ProjectAssetStorageTest` (4): asset paths stay inside the project asset directory and traversal is
  rejected; duplicate copies asset files; trash moves assets away and restore brings them back; purge
  deletes trashed assets; asset metadata round-trips in JSON.

## Earlier test bugs fixed (0.1.0 run)

The first run failed 8 tests. Cause: wrong test expectations in 4 cases, plus 2 real defects that the
tests caught: `rateToFit` did not reduce the fraction, and hour formatting in `formatClock` missed the
leading zero. Both defects are fixed.

## Not covered

Android-only code (content URI copy in `ProjectMediaImporter`, `MediaProbe`, `FrameExtractor`,
`WaveformExtractor` MediaCodec loop, `PreviewFrameLoader`, Compose file pickers, `GlCompositor`,
`GlPreviewCompositor`, `TextRasterizer`, `Mp4Exporter`, `MuxSink`, `PcmDecoder`, `PcmMixer`,
`PreviewAudioPlayer`, `VideoFrameReader`, `ExportDestination`, the Audio panel and its view-model
wiring) is compiled into the debug APK but was not executed: there is no device or emulator with
hardware acceleration. No device run of the GL compositor, encoder round-trip, MediaStore publish,
cancellation, audio preview playback, A/V sync, process-death, low-storage, memory/leak profiling,
performance or accessibility tests exists yet. `Mp4Exporter`, the GL compositor, the fade/volume
mixer and preview playback need a first device run before their status rows move from
Implemented-untested to Verified.

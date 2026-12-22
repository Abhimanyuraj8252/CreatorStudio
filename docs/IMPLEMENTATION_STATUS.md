# Implementation status

Build 0.10.0 (foundation + media import + GPU preview, preview audio with volume and fades, colour looks for photos and videos, MP4 export encoder, AI provider setup with live model list, search and next-key retry, the AI tools script, captions and auto edit, and a responsive UI pass across Home, Projects, Settings, AI Studio and the editor). Status values follow the specification:
Not started / In progress / Implemented-untested / Verified / Hardware or provider gated / Blocked with evidence.

"Verified" means a test ran in this environment and passed. Nothing is marked Verified without a
test or build artifact. UI flows were compiled but not run on a device or emulator in this
environment, so they are "Implemented-untested".

## Environment used

- Linux x86_64, 2 vCPU, 4 GB RAM, no physical Android device, no emulator (no KVM).
- JDK 17 (Temurin 17.0.21.1), Gradle 8.9, Android SDK Platform 35, Build-Tools 35.0.0.
- Android Gradle Plugin 8.7.3, Kotlin 2.0.21, Compose BOM 2024.10.00, kotlinx.serialization 1.7.3.

## Feature families

| Area | Spec IDs | Status | Notes |
| --- | --- | --- | --- |
| Project persistence, atomic save, backup, autosave, trash | P06, P07 (partial) | Verified (core tests) | `core:project` tests pass. Asset directories follow duplicate, trash, restore and purge. Backup files do not bundle media yet. UI wiring compiled, not device-tested. |
| Project workspace UI (list, search, rename, duplicate, trash, restore) | home/projects | Implemented-untested | 0.10.0: Home has a gradient New project hero, a quick-tools grid (AI Studio, Photo editor, Audio studio, Motion graphics, Widescreen video, Templates marked Soon), a recent-projects grid with thumbnails, and a New project dialog with aspect-ratio cards, name field and Create. Projects screen has Active/Trash pills, search, an adaptive card grid (Open, Rename, Duplicate, Delete, Restore, Empty trash) and a shared bottom bar. Not viewed on a device. |
| AI provider settings (multi-provider, keys, model list, search, model per tool) | Settings → AI providers | Implemented-untested | 0.7.0: 15 presets in 9 categories, several keys per provider, live model list via `AiClient.fetchModels` (HttpURLConnection), search, model per tool (Default / Script / Captions / Auto edit), next-key retry on 401/403/408/429/5xx. Keys in app-private `studio/ai/providers.json` (not encrypted). 0.10.0: Settings uses section cards and provider cards with Active/Disabled status. JVM tests cover protocol parsing and config edits only; real HTTP call and UI not device-tested. |
| AI tools that use the providers (script, captions, auto edit, image) | I | In progress | 0.9.0: AI tools screen (now the AI Studio tab) with three modes: Script, Captions (paste text, get timed caption lines) and Auto edit (brief + length, get `start-end | text` beats). Each mode picks its provider/model by feature, sends one chat request with `AiClient.chat` and next-key failover, shows the reply with Copy and keys tried, and can apply the result to a chosen project: timed text clips (`AutoEditOps.addCaptions`), and for auto edit also video cuts at beat boundaries (`AutoEditOps.apply`). 0.10.0: mode cards, provider card, brief card, result card and apply card; two panes side by side at 860 dp and wider. 14 `AiToolsTest` + 9 `AiChatTest` JVM tests cover prompts, parsing and apply. Apply writes the project file directly and bypasses editor undo (not open in editor). Real HTTP call, screen, Apply button and file write not device-tested. Image tool not started; true audio speech-to-text captions not started (captions come from text). Templates tile is marked Soon. |
| Starter formats, color clip, text clip, add track | P01 (partial), T01 (partial), X01 (partial) | Implemented-untested | Text style is a single bold style; no font picker yet. Clip audio panel (0.4.0) sets gain and linear fades; the mixer path and panel are compiled only. |
| Timeline: scrub, select, drag move, zoom, add clip, split | T02 (partial), T04, T05 (partial) | In progress | Split, move, delete, duplicate verified in core tests; drag/scrub gestures compiled only. Trim, ripple, roll, slip, slide, snap, markers not started. |
| Undo/redo | T15 (partial) | Verified (core tests) | Deterministic revision stack, 100 entries. History list UI not started. |
| Exact speed, decimal/fraction entry, freeze, reverse | S01, S02, S03 (partial), S04 | Verified (core tests) / Implemented-untested (UI) | 2.652x, 0.317x, 1.005x, 1 hour drift, reverse, hold, invalid input tested in core. Separate audio speed not started. |
| Speed ramp model + evaluation | S06 (model) | Verified (core tests) | Ramp integration and split at cut verified. Graph editor UI not started. |
| Stretch to duration | S05 (partial) | Verified (core tests) | Numeric target in seconds. Trim-handle mode not started. |
| Pitch-preserving time stretch (WSOLA/phase vocoder) | S09 | Not started | No audio engine yet. |
| Keyframes and easing engine | M01 (model), M03 (partial), M04 (model) | Verified (core tests) | Linear, hold and 12 eased curves; per-property tracks. Graph editor UI, curve handles, motion paths not started. |
| Export planner: codecs, bitrates, target size, live size estimate | R05 (partial), R07, R08 (partial) | Verified (core tests) / Implemented-untested (UI) | 10-min and 1-hour spec examples match exactly. No encoder: export button disabled and labelled. |
| Export encoding, muxing, jobs, MediaStore output | R03, R11-R15 | Implemented-untested | `Mp4Exporter` encodes H.264/H.265 video through MediaCodec surface input (frames from the OpenGL compositor, exact rational PTS) and AAC-LC audio from a PCM mix (`PcmDecoder`, `PcmMixer`), muxes with MediaMuxer, writes temp file then publishes to MediaStore `Movies/Creator Studio` (API 29+) or app Movies folder. In 0.3.1 the muxer starts only after both encoders report their real output format through `INFO_OUTPUT_FORMAT_CHANGED` (samples are buffered until then), the input surface is released, and video frame reads reuse one retriever per file. In 0.4.0 exported audio includes clip gain and linear fades; decoded image/video layers are capped at 4096 px and the image cache is access-ordered with a 96 MB budget that recycles evicted bitmaps. Export panel has Export MP4, progress, Cancel and result text. No background service / WorkManager job survives app kill yet; media must be present. Android path compiled only, not run on a device. |
| Media import via Photo Picker and SAF, private project copy, SHA-256 duplicate detection | P02, P09 | Verified (core tests) / Implemented-untested (Android) | `TimelineOps.importMedia` and `EditorCommand.ImportMedia` tested on JVM (video, image, audio, duplicate file, wrong track, unsafe paths, undo). File copy from content URIs compiled, not run on a device. |
| Media probing (duration, size, rotation, codecs, fps, audio format) | P03 | Implemented-untested | Cleaned in 0.3.0: removed a dead variable. | `MediaProbe` uses MediaExtractor, MediaMetadataRetriever and BitmapFactory. Missing values stay 0/null. Android code compiled only. |
| Thumbnails | P04 | Implemented-untested | `FrameExtractor` + `MediaCaches` write a JPEG cache per asset. No asset browser shows them yet. |
| Waveforms | P05 | Verified (peak math) / Implemented-untested (decode) | `Waveform` peak bucketing and resampling tested on JVM. `WaveformExtractor` MediaCodec decode loop compiled, not run on a device. Timeline draws cached peaks on clips. |
| Preview frames for imported video and images | Section 04 (partial) | Implemented-untested | `PreviewFrameLoader` decodes frames at the mapped source time on one background thread and reuses one `VideoFrameReader` per file. `GlPreviewCompositor` composites all visible layers on the GPU into a 720 px frame, including text-only and color-only timelines; Compose canvas fallback when OpenGL is not usable. In 0.4.0 decoded source bitmaps are recycled right after GPU composition (the top frame is kept only for the Compose fallback), so playback does not pile up un-freed bitmaps. |
| Preview audio playback | Section 04, A01 (partial) | Implemented-untested | Pressing Play decodes needed audio assets once to cached PCM files (`PcmDecoder`), then `PreviewAudioPlayer` streams the 48 kHz stereo float mix through `AudioTrack` using the same `PcmMixer` and `TimeMaps` mapping as export (gain, fades, speed, reverse, hold). Sound starts at the current playhead after decode. Playback stops on pause, seek, edit and timeline end. Not run on a device; no A/V drift measurement; audio is not pitch-preserved yet. |
| GPU compositor, preview/export render graph | Section 04 | Implemented-untested | `FramePlanner` + `FrameGeometry.centerCropUv` unit tested on the JVM. `GlCompositor` (OpenGL ES 3: textured/solid quad shader, centre-crop, alpha blending, off-screen FBO readback and Surface output) compiled only. Text is rasterized to a texture; effects, transitions and transforms are not started. |
| Colour looks and filters | C (partial) | Verified (core tests) / Implemented-untested (GPU + UI) | `LookPreset` (None, Vivid, Warm, Cool, Mono, Film, Fade) plus brightness, contrast, saturation and warmth on `Clip`; `ColorLooks.resolve` turns them into shader values; `GlCompositor` applies channel gain, contrast, brightness and luminance saturation for preview and export; one validated undoable command `SetClipLook`; Look panel with chips and sliders. Compose fallback preview ignores the grade. LUTs, curves and scopes not started. |
| Transitions, effects, LUT, scopes | V, E (partial) | Not started | Colour looks above are the first colour feature; transitions, motion effects, LUTs and scopes are not started. |
| Audio editor, mixer, DSP, sound library | A | In progress | Mixdown and preview playback exist: PCM16/float decode per asset (unsupported PCM packings are rejected), 48 kHz stereo float mix with clip gain (−60..+24 dB) and linear fade-in/fade-out envelope, exact TimeMaps speed/reverse/hold lookup, block-cached PCM reads, AAC-LC encode, and `AudioTrack` preview playback. The Audio panel edits gain and fades as one validated, undoable command (`SetClipAudio`); splitting a clip keeps the outer fades. PCM readers are closed if a later file fails to open. No pitch-preserving stretch, pan, EQ, compressor, waveform editing or sound library yet. |
| Photo editor | F | Not started | |
| AI workspace, ASR, providers, model packs | I | Not started | |
| Asset store, catalogs, downloads | D | Not started | |
| Plugin SDK and registry | G | Not started | |
| Templates, project archive `.cstudio`, interchange | Q | Not started | Backup envelope exists as a base. |
| UI polish: dark/light/system theme, localization, accessibility | U | In progress | 0.10.0: dark and light Material 3 themes; shared `StudioUi.kt` kit with bottom navigation (Home, AI Studio, Projects, Settings), gradient hero, quick-tools grid, project thumbnails, adaptive grids and max-width pages for tablets. Home, Projects, Settings, AI Studio and Editor screens use the new kit; the editor switches to a two-pane layout with a right-side inspector at 840 dp and wider; AI Studio switches to two panes at 860 dp and wider. Phone and tablet layouts compile only, not viewed on a device. Strings are hardcoded English; Hindi and accessibility passes not started. Editor panels (speed, audio, look, text, export) keep their previous form layout inside the new container. |
| CI and release workflows | Section 21 | Verified (GitHub Actions) | `ci.yml` runs unit tests, debug APK build, test reports and APK artifact on push to `main`. `release.yml` runs on every push to `main` (rolling `latest-debug` pre-release with generated changelog and APK) and on `v*` tags (normal release). |
| Signed release APK | Section 21 | Blocked | GitHub Releases work with the debug APK; a signed release APK still needs a signing key held by the owner. |

## Next milestones (in order)

1. Device run of media import, GPU preview, MP4 export and the AI tools (model list, AI script); fix what the device shows. Add
   instrumented golden-frame tests for the compositor and an encoder round-trip test.
2. UI review on real phones and tablets (0.10.0): check Home, Projects, Settings, AI Studio and the editor in both layouts,
   rotation, small screens and long project names; fix what the device shows.
3. Audio engine: preview playback (0.3.1), clip gain and fades (0.4.0) are done; next are pan,
   EQ, WSOLA time stretch, pitch shift and A/V sync measurement on a device.
4. Speed ramp graph editor UI and keyframe/graph editor UI.
5. Trim handles, ripple/roll/slip/slide, snapping, markers.
6. Effects, transitions, text styling and captions. Colour looks (presets and four adjustments) are
   done in 0.5.0.
7. Remaining sections (photo, AI, assets, plugins, templates) and release gates.

Verification gap carried forward: no Android device or emulator is available in this environment, so
all Android-only code (import, probing, frame decode, waveform decode, OpenGL compositor, MediaCodec
export, MediaStore publish) is compiled but untested on device. Run the import and export flows on a
device before marking those rows Verified.

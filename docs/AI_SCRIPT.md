# AI tools (0.8.0 script, 0.9.0 captions and auto edit, 0.11.0 provider dialog)

The home tile "AI tools" opens one screen with three modes: Script, Captions and Auto edit.

## How it works

1. The app picks the provider and model for the selected feature (`AiProviderPick.pick`).
   A provider with a model assigned to that feature in Settings wins. Otherwise the first enabled
   provider with a usable model is used.
2. The prompt is built in `:core:model` (`AiPrompts.script`, `AiToolPrompts.captions`,
   `AiToolPrompts.autoEdit`).
3. `AiClient.chat` sends one chat request. It uses the same key order and failover rule as the
   model list: 401, 403, 408, 429 or a 5xx moves to the next key. The screen shows which keys were
   tried.
4. The reply text is shown with a Copy button.

## Modes

- **Script**: topic and target length (5 to 600 s). Lines become caption cues by text length when
  applied to a project. Text in square brackets (visual notes) is removed on apply.
- **Captions**: paste a script or text. Lines are cleaned (numbering, bullets, quotes removed) and
  get a share of the video length by text size (`CaptionPlanner.cues`).
- **Auto edit**: brief and video length. The reply must use `start-end | text` in seconds
  (`AiEditPlan.parse`). On apply, video clips are cut at beat boundaries and text clips are added
  (`AutoEditOps.apply`). Make a copy of the project first if you want to keep the old cut.

## Providers (0.11.0)

Settings → AI providers → Add provider opens a scrollable dialog. It opens on an "All (15)" grid
of every built-in provider: Google Gemini, OpenAI, Anthropic Claude, Groq, Cerebras, OpenRouter,
Together AI, Fireworks AI, Mistral AI, DeepSeek, xAI Grok, Perplexity, Ollama, LM Studio and a
custom OpenAI-compatible server. Category pills (Google, OpenAI, Anthropic, Fast, Open,
Aggregator, Other, Local, Custom) filter the grid.

Pick a provider card, then enter the display name, base URL and API key (one key per line; keys
are tried in order). Local servers need no key. "Load models" fetches the live model list, then
each tool can use its own model.

## Limits

- The input goes to the provider you chose. Check facts and wording before you publish.
- Captions start from text. True speech-to-text from audio is not built yet.
- Applying writes the project file directly. It does not go through the editor undo stack.
- The chat call, the screen and the project save are compiled only. They were not run on a device
  and no live provider call was made.
- The chat reply parsing and the timeline apply code are covered by JVM tests.
- The old `AiScriptScreen.kt` file was removed; `AiToolsScreen.kt` replaces it.

## Build 0.15.0

0.15.0 does not change the AI tools. It is the editing experience pass: a viewport-canvas timeline
with free zoom (0.1–300 dp/s, slider, buttons, Fit, pinch), drag trim handles, clip move with
snapping, lane pan and seek, a context-aware tool dock by clip kind, and volume/fade sliders.
CI and the latest-debug release build from this commit.

## Build 0.14.0

0.14.0 does not change the AI tools. It fixes the import crash found with the 0.13.0 crash log: the
timeline width is capped and the ruler only draws visible ticks, so a long video (35 minutes) no
longer exceeds the Compose layout limit.

## Build 0.13.0

0.13.0 does not change the AI tools. It is the crash-diagnosis and import-safety release: on-device
crash log with a Copy log dialog, import/cache/preview step trace, MediaExtractor-first probing,
GPU preview safe mode with a Settings switch, guarded picker launch, and a preview frame lifetime
fix.

## Build 0.12.0

0.12.0 does not change the AI tools. It is the import/text/audio/timeline fix release: crash guards
for import and preview, exact auto aspect ratio, 8 text styles, clip action bar and Clip panel
(trim, mute, extract audio), timeline thumbnails/waveforms/markers/snapping, and audio-only M4A
export. AI captions applied to a project now use the default text style and can be restyled in the
Text panel.

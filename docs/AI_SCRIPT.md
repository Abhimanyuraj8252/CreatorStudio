# AI script tool (0.8.0)

The home tile "AI script" opens a screen that writes a video script from a topic.

## How it works

1. The app picks the provider and model for the Script feature (`AiProviderPick.pick`).
   A provider with a Script model assigned in Settings wins. Otherwise the first enabled
   provider with a usable model is used.
2. The prompt is built by `AiPrompts.script(topic, durationSeconds)` in `:core:model`.
3. `AiClient.chat` sends one chat request. It uses the same key order and failover rule as
   the model list: 401, 403, 408, 429 or a 5xx moves to the next key. The screen shows which
   keys were tried.
4. The reply text is shown with a Copy button. The reply is not added to the timeline.

## Limits

- The topic and the script are sent to the provider you chose. Check facts and wording.
- The chat call and the screen are compiled only. They were not run on a device and no live
  provider call was made.
- Captions, auto edit and image tools are not built yet.

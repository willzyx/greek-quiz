# Λέξεις: Greek vocabulary quiz (Android)

Endless quiz: a Russian word, four Greek options. Tapping an option speaks it (system TTS, el-GR)
and shows a Greek example sentence; **Check** reveals the answer and the translation, **Next** moves on.
Distractors are similar in meaning, spelling or sound. No stats, no menus.

Words come from the glossary (section 13) of the «Επικοινωνήστε Ελληνικά 1» notes.

## Data pipeline
1. `python3 tools/extract.py` parses the HTML notes into `data/raw.json`.
2. `data/enrich/b*_p*.json` hold the cleaned entries: Russian prompt, topic group, example sentence.
   They were written by LLM agents following `data/enrich/INSTRUCTIONS.md`.
3. `data/overrides.json` holds manual drops and patches on top of them.
4. `python3 tools/build.py` merges everything, computes distractor candidates and writes
   `app/src/main/assets/words.json`, then prints stats and sample questions.

## Build and install
```
./gradlew assembleRelease testDebugUnitTest
adb install -r app/build/outputs/apk/release/app-release.apk
```
Requires the Android SDK at `~/Android/Sdk` (see `local.properties`). Release is signed with the debug key.

On the phone, speech needs a Greek voice in Google's text-to-speech engine; the app shows a button
to install it if it is missing.

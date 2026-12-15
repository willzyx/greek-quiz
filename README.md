# Λέξεις: Greek vocabulary quiz (Android)

Endless quiz with three kinds of word questions, mixed at random:
- a Russian word and four Greek options; tapping an option speaks it (system TTS, el-GR) and shows a Greek
  example sentence;
- a Greek word, spoken right away (the speaker button repeats it), and four Russian options;
- a word only heard, and four Russian options. Only words already answered are asked by ear, and never without
  a Greek voice. Options are words that sound alike, but never true homophones (ακριβός/ακριβώς, γεια/για):
  `tools/build.py` lists them in `homo`.

With Russian options, nothing is spoken or shown before **Check**, so as not to give the answer away.
**Check** reveals the answer and the translations, **Next** moves on. Distractors are similar in meaning,
spelling or sound. No menus.

## Spaced repetition
The app remembers every answered word in `files/progress.json` on the phone. The file is written in batches:
the first answer starts a one-minute timer, and everything answered meanwhile is saved at once; leaving the app
saves right away.

Before **Check**, an answer earns penalty points: +1 per wrong option tried, +1 per press of **Word**,
**Example** or the speaker button (the first playback of the asked word is automatic and free), +1 if it took
over 8 s (+2 over 15 s; time in the background is not counted), +3 if the final answer is wrong. The word's
interval then changes:

| Result | Next interval |
|---|---|
| wrong | 10 min |
| right, 4+ points | 30 min |
| right, 2–3 points | previous × 0.5, at least 1 h |
| right, 1 point | previous × 1.5, at least 4 h |
| right, 0 points | previous × 2.5, at least 1 day |
| right, 0 points, under 3 s | previous × 4, at least 4 days |

Intervals are capped at 180 days. Overdue words come first (most overdue first), then new words at random,
then, when nothing is left, the word due soonest. The numbers live in `QuizEngine`'s companion object.
To start over, clear the app's data in Android settings.

## Building sentences
Once 10 words have been answered, about every fifth task is a sentence: the Russian translation of a known
word's example, and its Greek original to build word by word from four options. A wrong option turns red and
stays out; the sentence is spoken when complete. It is practice only and does not change the progress.

Wrong options come from the examples themselves (`SentenceMaker`): words of the same closed class (articles,
pronouns, prepositions...), other forms of the word, look-alikes and words with the same ending. Other words of
the same sentence are never offered, since Greek word order is free, nor interchangeable forms like στη/στην.
Options are shown in lower case, names (capitalized inside a sentence somewhere) as written.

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
adb install -r dist/greek-quiz-1.1.apk
```
Every release build is copied to `dist/greek-quiz-<versionName>.apk`.
Requires the Android SDK at `~/Android/Sdk` (see `local.properties`). Release is signed with the debug key.

On the phone, speech needs a Greek voice in Google's text-to-speech engine; the app shows a button
to install it if it is missing.

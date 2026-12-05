# Enriching the glossary for the RU → EL quiz

Input: `data/raw.json`, the OCR'd glossary of the textbook «Επικοινωνήστε Ελληνικά 1» (A1–A2), as an array of
`{id, el_raw, el, tts, pos, ru_raw}`. The fields `el/tts/pos` come from heuristics and may be wrong. `ru_raw` contains
OCR noise and gender markers (м/ж/с/мн.ч.).

The app shows a Russian word (`ru`) and 4 Greek options (`el`). Tapping an option speaks its `tts` with el-GR speech
synthesis and shows its example `ex_el`. After the answer is checked, the translation `ex_ru` is shown too.

## Output per entry in the range

```json
{"id": 12, "drop": null, "el": "το αβγό", "tts": "το αβγό", "pos": "noun",
 "ru": "яйцо", "group": "food",
 "ex_el": "Το πρωί τρώω ένα αβγό και ψωμί.", "ex_ru": "Утром я ем яйцо и хлеб."}
```

A dropped entry: `{"id": 34, "drop": "city"}`.

### drop: exclude the entry
- `"grammar"`: grammar and textbook terms (αιτιατική, ρήμα, υποτακτική, φωνήεν, ανακεφαλαίωση, αιτιολογικά, τροπικά, υποκείμενο, etc.).
- `"city"`: cities, people's names and other proper names except countries (Αθήνα, Αμβούργο, Μαρία, Ακρόπολη, Αιγαίο).
  **Keep countries, nationalities and languages.**
- `"phrase"`: set phrases, exclamations and formulas (Χριστός Ανέστη!, Αληθώς Ανέστη, Χρόνια πολλά, το αργότερο, του χρόνου, το πολύ,
  καλή όρεξη). Keep two-word prepositions and conjunctions (σύμφωνα με, τόσο... όσο).
- `"junk"`: OCR noise or a meaningless duplicate that cannot be recovered, e.g. a fragment like «κομπιούτερ,» when a clean entry exists.

When in doubt, keep the entry.

### el: display form (fix OCR and format)
- Noun with its article: `"ο φίλος"`, `"η Τρίτη"`, `"τα γυαλιά"`, `"ο/η γιατρός"`. A spelling variant may go in brackets: `"το αβγό (αυγό)"`.
- Adjective: `"ακριβός, -ή, -ό"`.
- Nationality: `"ο Άγγλος, η Αγγλίδα"`.
- Verb: base form, variant in brackets: `"αγαπάω (-ώ)"`.
- Restore accents lost by OCR (Αγγλος → Άγγλος), fix case (ΤΙ → τι) and obvious typos.

### tts: what to speak
One clean form without brackets, ending markers or slashes. A noun with its first article (`"ο γιατρός"`, `"το αβγό"`),
an adjective in the masculine (`"ακριβός"`), a nationality in the masculine (`"ο Άγγλος"`), a verb as is (`"αγαπάω"`),
a number in one form (`"τρία"`).

### pos
One of `noun | adj | verb | other` (adverbs, prepositions, conjunctions, pronouns and numerals → `other`; ordinals → `adj`).

### ru: the Russian prompt
A short, clean, natural Russian translation: no gender markers (м/ж/с/мн.ч.), no endings like «(-ая -ое)», OCR errors
fixed («Египед» → «Египет»). For several meanings give the 1–3 main ones, comma-separated, lowercase except proper
names: `"дорогой"`, `"печь, пекарня"`, `"Египет"`. Verbs in the infinitive. Language names: `"английский язык"`.
If `ru_raw` is wrong, translate the Greek word yourself. `ru` must point to this Greek word unambiguously, so add a
note in brackets when it could be confused: `"друг (м.)"` vs `"подруга"`, `"выходить (наружу)"`. Notes in brackets are
ignored when the app checks two words for overlapping meanings.

### group: one tag from this list
`days, months, seasons, numbers, ordinals, colors, family, people, professions, body_health, food, drinks, fruit_veg, kitchen, clothes, objects, city, house, transport_travel, weather_nature, geography, time, countries, nationalities, languages, appearance_character, qualities, emotions, pronouns, question_words, prepositions_conjunctions, adverbs, verbs_motion, verbs_daily, verbs_communication, verbs_mental, verbs_other, money_shopping, leisure_sport, school_work, post_phone_media, other`

The tag is used to pick options similar in meaning (Tuesday ↔ Wednesday, red ↔ green). Choose the narrowest fitting tag;
use `other` only when nothing fits.

### ex_el / ex_ru: the example
- One simple sentence in modern Greek (monotonic, correct accents), 4–10 words, A1–A2 level, everyday textbook vocabulary.
- The word (`el`) must appear in the sentence, in any grammatical form.
- The sentence must be natural and correct, no nonsense. Everyday contexts work well: café, city, family, work, holidays in Greece.
- `ex_ru`: a natural Russian translation.
- Use plural nouns (τα γυαλιά) and plurale tantum in the plural.

## Output format
Write results to JSON files `data/enrich/b{NN}_p{K}.json` (NN is the batch number, K = 1, 2, 3…), **at most 70 entries
per file**. Each file holds a valid JSON array of objects, ordered by `id`, with no gaps: every entry of the range exactly
once. Check the files with
`python3 -c "import json,sys; [json.load(open(f)) for f in sys.argv[1:]]" data/enrich/b{NN}_p*.json`.

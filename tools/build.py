#!/usr/bin/env python3
"""Merges data/raw.json, data/enrich/*.json and data/overrides.json, computes
distractor candidates and writes app/src/main/assets/words.json.
Prints statistics and sample questions for a manual quality check.

Usage: python3 tools/build.py [--samples N]
"""
import argparse
import glob
import json
import random
import re
import sys
import unicodedata
from collections import Counter, defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RAW = ROOT / "data" / "raw.json"
ENRICH = ROOT / "data" / "enrich"
OVERRIDES = ROOT / "data" / "overrides.json"
OUT = ROOT / "app" / "src" / "main" / "assets" / "words.json"

GROUPS = set(
    "days months seasons numbers ordinals colors family people professions body_health food drinks "
    "fruit_veg kitchen clothes objects city house transport_travel weather_nature geography time "
    "countries nationalities languages appearance_character qualities emotions pronouns question_words "
    "prepositions_conjunctions adverbs verbs_motion verbs_daily verbs_communication verbs_mental "
    "verbs_other money_shopping leisure_sport school_work post_phone_media other".split()
)
POS = {"noun", "adj", "verb", "other"}
DROP = {"grammar", "city", "phrase", "junk"}
TOP = 15  # candidates kept per list

ARTICLE = re.compile(r"^(ο|η|το|οι|τα)\s+", re.I)


def meaning_keys(ru: str) -> set:
    """Same as Word.meaningKeys in the app: comma-separated meanings, notes in brackets ignored."""
    s = re.sub(r"\(.*?\)", "", ru.lower().replace("\u0451", "\u0435"))  # yo -> ye
    return {p.strip() for p in re.split(r"[,;/]", s) if p.strip()}


def strip_accents(s: str) -> str:
    return "".join(ch for ch in unicodedata.normalize("NFD", s) if unicodedata.category(ch) != "Mn")


def bare(tts: str) -> str:
    """Word without the article, accents and case."""
    return strip_accents(ARTICLE.sub("", tts.strip())).lower()


VOWEL_DIGRAPHS = [("ου", "ού", "u"), ("αι", "αί", "e"), ("ει", "εί", "i"), ("οι", "οί", "i"), ("υι", "υί", "i")]
CONS_DIGRAPHS = [("μπ", "b"), ("ντ", "d"), ("γκ", "g"), ("γγ", "g"), ("τσ", "c"), ("τζ", "j")]
VOICELESS = "κξπστφχθψ"
LETTERS = dict(zip("αβγδεζηθικλμνξοπρσςτυφχψω",
                   ["a", "v", "g", "D", "e", "z", "i", "T", "i", "k", "l", "m", "n", "ks",
                    "o", "p", "r", "s", "s", "t", "i", "f", "x", "ps", "o"]))


STRESSED = "άέήίόύώΐΰ"


def phonetic(tts: str, spoken: bool = False) -> str:
    """Rough phonetics: letters and digraphs that sound alike map to one symbol.
    Runs before accents are stripped: «οί» is one sound, «όι» (ρολόι) and «οϊ» are two.
    spoken=True keeps the article and the stress (the stressed vowel in upper case), so only words
    that sound exactly alike match: ακριβός/ακριβώς, γεια/για, but not πότε/ποτέ."""
    s = unicodedata.normalize("NFC", tts.strip().lower())
    if not spoken:
        s = ARTICLE.sub("", s)
    s = s.replace(" ", "")
    stress = str.upper if spoken else (lambda v: v)
    for plain, accented, out in VOWEL_DIGRAPHS:
        s = s.replace(plain, out).replace(accented, stress(out))

    # αυ/ευ read as af/ef before voiceless consonants, av/ev elsewhere; the stress falls on α/ε
    def au(m, cons):
        v = "a" if m.group()[0] == "α" else "e"
        return (stress(v) if m.group()[1] == "ύ" else v) + cons

    s = re.sub(f"[αε][υύ](?=[{VOICELESS}])", lambda m: au(m, "f"), s)
    s = re.sub("[αε][υύ]", lambda m: au(m, "v"), s)
    for a, b in CONS_DIGRAPHS:
        s = s.replace(a, b)
    if spoken:
        s = "".join(LETTERS[strip_accents(ch)].upper() if ch in STRESSED else ch for ch in s)
    s = strip_accents(s)
    s = "".join(LETTERS.get(ch, ch) for ch in s)
    return re.sub(r"(.)\1+", r"\1", s)  # double consonants are read as one


def lev(a: str, b: str, limit: int) -> int:
    """Levenshtein distance; returns limit + 1 as soon as it is known to exceed limit."""
    if abs(len(a) - len(b)) > limit:
        return limit + 1
    prev = list(range(len(b) + 1))
    for i, ca in enumerate(a, 1):
        cur = [i]
        best = i
        for j, cb in enumerate(b, 1):
            v = min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (ca != cb))
            cur.append(v)
            best = min(best, v)
        if best > limit:
            return limit + 1
        prev = cur
    return prev[-1]


def load_enrich():
    rows = {}
    problems = []
    for f in sorted(glob.glob(str(ENRICH / "b*_p*.json"))):
        for e in json.load(open(f, encoding="utf-8")):
            if e["id"] in rows:
                problems.append(f"duplicate id {e['id']} in {Path(f).name}")
            rows[e["id"]] = e
    if OVERRIDES.exists():
        ov = json.load(open(OVERRIDES, encoding="utf-8"))
        for sid, reason in ov.get("drop", {}).items():
            rows.setdefault(int(sid), {"id": int(sid)})["drop"] = reason.split(":")[0]
        for sid, fields in ov.get("patch", {}).items():
            rows.setdefault(int(sid), {"id": int(sid)}).update(fields)
    return rows, problems


def validate(raw, enrich):
    problems = []
    for r in raw:
        e = enrich.get(r["id"])
        if e is None:
            problems.append(f"no enrichment for id {r['id']} ({r['el_raw']})")
            continue
        if e.get("drop"):
            if e["drop"] not in DROP:
                problems.append(f"id {r['id']}: unknown drop reason {e['drop']!r}")
            continue
        for k in ("el", "tts", "pos", "ru", "group", "ex_el", "ex_ru"):
            if not str(e.get(k) or "").strip():
                problems.append(f"id {r['id']}: empty field {k}")
        if e.get("group") not in GROUPS:
            problems.append(f"id {r['id']}: unknown group {e.get('group')!r}")
        if e.get("pos") not in POS:
            problems.append(f"id {r['id']}: unknown pos {e.get('pos')!r}")
        # Brackets, slashes and ending markers («-ή») must not reach the speech engine;
        # a hyphen inside a word (πρωί-πρωί) is fine
        if re.search(r"[()/]|(^|\s)-|-(\s|$)", e.get("tts", "")):
            problems.append(f"id {r['id']}: stray characters in tts: {e['tts']!r}")
    return problems


def suspicious_examples(words):
    """Examples where the word stem is not found: worth a look by eye."""
    out = []
    for w in words:
        stem = bare(w["tts"]).split()[0]
        stem = stem[: max(3, min(len(stem) - 2, 5))]
        if stem not in strip_accents(w["exEl"]).lower():
            out.append(w)
    return out


def build_candidates(words):
    n = len(words)
    sp = [bare(w["tts"]) for w in words]
    ph = [phonetic(w["tts"]) for w in words]
    mk = [meaning_keys(w["ru"]) for w in words]

    def conflict(i, j):
        return (
            words[i]["el"] == words[j]["el"]
            or words[i]["tts"] == words[j]["tts"]
            or sp[i] == sp[j]
            or bool(mk[i] & mk[j])
        )

    spell = defaultdict(list)
    sound = defaultdict(list)
    for i in range(n):
        for j in range(i + 1, n):
            if conflict(i, j):
                continue
            lim = max(2, min(len(sp[i]), len(sp[j])) // 2)
            d = lev(sp[i], sp[j], lim)
            if d <= lim:
                score = d / max(len(sp[i]), len(sp[j]))
                spell[i].append((score, j))
                spell[j].append((score, i))
            lim = max(2, min(len(ph[i]), len(ph[j])) // 2)
            d = lev(ph[i], ph[j], lim)
            if d <= lim:
                score = d / max(len(ph[i]), len(ph[j]))
                sound[i].append((score, j))
                sound[j].append((score, i))

    by_group = defaultdict(list)
    for i, w in enumerate(words):
        if w["group"] != "other":
            by_group[w["group"]].append(i)

    rnd = random.Random(42)
    for i, w in enumerate(words):
        def rank(t):
            # Look-alikes of the same part of speech are more confusing
            score, j = t
            return score + 0.15 * (words[j]["pos"] != w["pos"]), j

        w["spell"] = [words[j]["id"] for _, j in sorted(spell[i], key=rank)[:TOP]]
        w["sound"] = [words[j]["id"] for _, j in sorted(sound[i], key=rank)[:TOP]]
        mates = [j for j in by_group[w["group"]] if j != i and not conflict(i, j)]
        rnd.shuffle(mates)
        mates.sort(key=lambda j: words[j]["pos"] != w["pos"])
        w["sem"] = [words[j]["id"] for j in mates[:TOP]]

    # Words that sound exactly alike: never offered together when the word is only heard
    by_sound = defaultdict(list)
    for w in words:
        by_sound[phonetic(w["tts"], spoken=True)].append(w["id"])
    for w in words:
        w["homo"] = [j for j in by_sound[phonetic(w["tts"], spoken=True)] if j != w["id"]]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--samples", type=int, default=8)
    args = ap.parse_args()

    raw = json.load(open(RAW, encoding="utf-8"))
    enrich, problems = load_enrich()
    problems += validate(raw, enrich)

    words = []
    drops = Counter()
    for r in raw:
        e = enrich.get(r["id"])
        if not e:
            continue
        if e.get("drop"):
            drops[e["drop"]] += 1
            continue
        if any(not str(e.get(k) or "").strip() for k in ("el", "tts", "ru", "ex_el", "ex_ru")):
            continue
        words.append({
            "id": r["id"],
            "el": e["el"].strip(),
            "tts": e["tts"].strip(),
            "ru": e["ru"].strip(),
            "pos": e["pos"] if e["pos"] in POS else r["pos"],
            "group": e["group"] if e["group"] in GROUPS else "other",
            "exEl": e["ex_el"].strip(),
            "exRu": e["ex_ru"].strip(),
        })

    # The glossary has a few exact duplicates: keep the first one
    seen = {}
    uniq = []
    for w in words:
        key = (w["el"], w["ru"])
        if key in seen:
            problems.append(f"duplicate entry: {w['el']} / {w['ru']} (ids {seen[key]} and {w['id']})")
            continue
        seen[key] = w["id"]
        uniq.append(w)
    words = uniq

    build_candidates(words)

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(words, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")

    print(f"words: {len(words)}; dropped: {dict(drops)}; "
          f"file {OUT.relative_to(ROOT)} ({OUT.stat().st_size // 1024} KB)")
    print("parts of speech:", dict(Counter(w["pos"] for w in words)))
    print("groups:", ", ".join(f"{g}={c}" for g, c in Counter(w["group"] for w in words).most_common()))
    print(f"fewer than 3 candidates: meaning {sum(1 for w in words if len(w['sem']) < 3)}, "
          f"spelling {sum(1 for w in words if len(w['spell']) < 3)}, "
          f"sound {sum(1 for w in words if len(w['sound']) < 3)}")

    by_id = {w["id"]: w for w in words}
    homo = {tuple(sorted([w["id"], *w["homo"]])) for w in words if w["homo"]}
    print(f"\nhomophones ({len(homo)} groups):")
    for g in sorted(homo):
        print("  " + " | ".join(f"{by_id[i]['tts']} ({by_id[i]['ru']})" for i in g))

    sus = suspicious_examples(words)
    print(f"\nexamples without a visible word stem ({len(sus)}):")
    for w in sus[:25]:
        print(f"  {w['el']:28} | {w['exEl']}")

    if problems:
        print(f"\nPROBLEMS ({len(problems)}):")
        for p in problems[:60]:
            print("  " + p)

    rnd = random.Random()
    print()
    for mode in ("sem", "spell", "sound"):
        print(f"== {mode}")
        for w in rnd.sample(words, min(args.samples, len(words))):
            opts = [by_id[i]["el"] for i in w[mode][:3]]
            print(f"  {w['ru'][:28]:28} -> {w['el']:24} | " + " · ".join(opts))
    return 1 if any(p.startswith("no enrichment") for p in problems) else 0


if __name__ == "__main__":
    sys.exit(main())

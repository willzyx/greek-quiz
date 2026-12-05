#!/usr/bin/env python3
"""Extracts the Greek-Russian glossary (section 13) from the HTML notes into data/raw.json.

Usage: python3 tools/extract.py [path to the notes .html]
"""
import html.parser
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_SRC = Path.home() / "greek" / "Επικοινωνήστε Ελληνικά 1 - конспект.html"
OUT = ROOT / "data" / "raw.json"

# The glossary is section 13; its <h2> id starts with "13-"
SECTION_PREFIX = "13-"


class DictParser(html.parser.HTMLParser):
    """Collects the rows of the first table after the section 13 heading."""

    def __init__(self):
        super().__init__()
        self.in_section = False
        self.in_table = False
        self.done = False
        self.row = None
        self.cell = None
        self.rows = []

    def handle_starttag(self, tag, attrs):
        if self.done:
            return
        if tag == "h2":
            self.in_section = (dict(attrs).get("id") or "").startswith(SECTION_PREFIX)
        elif self.in_section and tag == "table":
            self.in_table = True
        elif self.in_table and tag == "tr":
            self.row = []
        elif self.in_table and tag == "td" and self.row is not None:
            self.cell = []

    def handle_endtag(self, tag):
        if self.done:
            return
        if tag == "td" and self.cell is not None:
            self.row.append("".join(self.cell).strip())
            self.cell = None
        elif tag == "tr" and self.row is not None:
            if len(self.row) == 2:
                self.rows.append(self.row)
            self.row = None
        elif tag == "table" and self.in_table:
            self.done = True

    def handle_data(self, data):
        if self.cell is not None:
            self.cell.append(data)


ARTICLES = {"ο", "η", "το", "οι", "τα", "ο/η", "η/ο", "ο/ η"}
VERB_END = re.compile(r"(ω|ώ|ομαι|άμαι|ιέμαι|ούμαι|είμαι)$")
ADJ_MARK = re.compile(r"\(\s*[-·]\s*\w+\s*[-·]?\s*\w*\s*\)?")


def parse_greek(raw: str):
    """Returns (display, tts, pos) for a glossary headword. Rough heuristics; enrichment fixes the rest."""
    s = re.sub(r"\s+", " ", raw).strip()

    # Noun: «αβγό (αυγό), το» / «τραπεζικός, ο/η»
    m = re.match(r"^(.+?),\s*(ο/\s*η|η/\s*ο|ο|η|το|οι|τα)$", s)
    if m:
        word, art = m.group(1).strip(), m.group(2).replace(" ", "")
        word_main = re.sub(r"\s*\(.*?\)\s*", " ", word).strip()
        display = f"{art} {word}"
        tts_art = art.split("/")[0]
        return display, f"{tts_art} {word_main}", "noun"

    # Adjective / participle: «ακριβός (-ή -ό)», «φρέσκος (-ια -ο)»
    m = re.match(r"^(\S+)\s*\(\s*-\s*(\S+?)\s+-\s*(\S+?)\s*\)?$", s)
    if m:
        w, f, n = m.groups()
        return f"{w}, -{f}, -{n}", w, "adj"

    # Verb with an alternative conjugation: «αγαπάω (·ώ)», «φιλάω (-ώ)»
    m = re.match(r"^(\S+)\s*\(\s*[-·]\s*(\S+?)\s*\)$", s)
    if m and VERB_END.search(m.group(1)):
        w, alt = m.groups()
        return f"{w} (-{alt})", w, "verb"

    if " " not in s and VERB_END.search(s):
        return s, s, "verb"

    # Nationalities like «Αγγλος (-ίδα)» and everything else: as is
    tts = re.sub(r"\s*\(.*?\)\s*", " ", s).strip()
    return s, tts, "other"


def main():
    src = Path(sys.argv[1]) if len(sys.argv) > 1 else DEFAULT_SRC
    p = DictParser()
    p.feed(src.read_text(encoding="utf-8"))
    entries = []
    for el, ru in p.rows:
        display, tts, pos = parse_greek(el)
        entries.append(
            {"id": len(entries), "el_raw": el, "el": display, "tts": tts, "pos": pos, "ru_raw": ru}
        )
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(entries, ensure_ascii=False, indent=1), encoding="utf-8")
    from collections import Counter

    print(f"{len(entries)} entries -> {OUT}")
    print(Counter(e["pos"] for e in entries))


if __name__ == "__main__":
    main()

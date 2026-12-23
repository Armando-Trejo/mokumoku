"""Builds app/src/main/assets/moku_titles.txt: the most followed works of MangaDex with their other titles,
genres and the languages that can be read. The app uses it to forgive typing mistakes and to suggest similar works offline.

    python tools/title_index.py            # downloads everything again (about half an hour)
    python tools/title_index.py saved.json # reuses a previous download of the works

MangaDex says a work is available in a language although its chapters were withdrawn or are only links to other
sites, so each work is asked for its chapters. The answers are kept in build/moku_chapters.json; delete it to ask again.
"""
import concurrent.futures
import json
import pathlib
import re
import sys
import threading
import time
import unicodedata
import urllib.request

WORKS = 10000  # As far as MangaDex lets a list go.
HEADERS = {"User-Agent": "MokuMoku/1.3 (+https://github.com/Armando-Trejo/mokumoku)"}
LATIN = {"en", "es", "es-la", "ja-ro", "ko-ro", "zh-ro"}
LEFT_OUT = {"Loli", "Shota", "Incest", "Doujinshi"}
DEMOGRAPHICS = {"shounen": "n", "shoujo": "j", "seinen": "s", "josei": "o"}
ORIGINS = {"ja": "j", "ko": "k", "zh": "z", "zh-hk": "z"}
LANGUAGES = {"en": "e", "es": "s", "es-la": "l", "ja": "j"}


def page(offset):
    url = (
        f"https://api.mangadex.org/manga?limit=100&offset={offset}&order[followedCount]=desc"
        "&contentRating[]=safe&contentRating[]=suggestive&contentRating[]=erotica"
    )
    for attempt in range(5):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers=HEADERS), timeout=30) as answer:
                return json.load(answer)["data"]
        except OSError:
            time.sleep(3 + attempt * 3)
    raise SystemExit(f"MangaDex did not answer for offset {offset}")


turn = threading.Lock()


def chapters(work, languages):
    """How many chapters have pages to read here (links to other sites do not count) and the first hundred."""
    query = "".join(f"&translatedLanguage[]={language}" for language in languages)
    ratings = "".join(f"&contentRating[]={rating}" for rating in ("safe", "suggestive", "erotica", "pornographic"))
    url = (
        f"https://api.mangadex.org/chapter?limit=100&manga={work}{query}{ratings}"
        "&includeUnavailable=0&includeExternalUrl=0&includeEmptyPages=0&order[chapter]=asc"
    )
    for attempt in range(8):
        with turn:  # MangaDex accepts five requests per second.
            time.sleep(0.21)
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers=HEADERS), timeout=30) as answer:
                found = json.load(answer)
                return found["total"], [c["attributes"] for c in found["data"]]
        except OSError:
            time.sleep(2 + attempt * 4)
    raise SystemExit(f"MangaDex did not answer for {work}")


def from_the_start(found):
    """Whether they can be read in a row from the first one, without big holes."""
    numbers = {int(float(c["chapter"])) for c in found if re.fullmatch(r"\d+(\.\d+)?", c["chapter"] or "")}
    if not numbers:
        return True  # One-shots have no number.
    return min(numbers) <= 1 and len(numbers) >= (max(numbers) - min(numbers) + 1) * 0.75


def ask(work):
    """{"es": [language, ...found], "en": ...}: for each family of languages, which ones and whether they are whole."""
    offered = set(work["attributes"]["availableTranslatedLanguages"])
    families = [family for family in ({"es", "es-la"}, {"en"}, {"ja"}) if family & offered]
    if not families:
        return {}
    total, found = chapters(work["id"], sorted(set().union(*families) & offered))
    result = {}
    for family in families:
        own = [c for c in found if c["translatedLanguage"] in family]
        if total > 100 and len(families) > 1:
            own = chapters(work["id"], sorted(family & offered))[1]
        for language in {c["translatedLanguage"] for c in own}:
            result[language] = from_the_start(own)
    return result


def readable(works):
    """What can be read of each work, as [ask] says it."""
    file = pathlib.Path(__file__).parent.parent / "build/moku_chapters.json"
    known = json.loads(file.read_text("utf-8")) if file.exists() else {}
    pending = [work for work in works if work["id"] not in known]
    with concurrent.futures.ThreadPoolExecutor(8) as pool:
        for start in range(0, len(pending), 100):
            group = pending[start:start + 100]
            known.update(zip((work["id"] for work in group), pool.map(ask, group)))
            file.parent.mkdir(exist_ok=True)
            file.write_text(json.dumps(known), "utf-8")
            print(len(known), "of", len(works), flush=True)
    return known


def normal(text):
    plain = "".join(c for c in unicodedata.normalize("NFD", text.lower()) if not unicodedata.combining(c))
    return re.sub("[^a-z0-9]+", " ", plain).strip()


def clean(text):
    return re.sub(r"[\t|\n\r]", " ", text).strip()


def titles(attributes):
    result, known = [], set()
    every = list(attributes["title"].items()) + [pair for alt in attributes["altTitles"] for pair in alt.items()]
    for index, (language, title) in enumerate(every):
        title = clean(title)
        key = normal(title)
        latin = title and sum(c.isascii() for c in title) > len(title) * 0.7
        if index == 0 or (language in LATIN and latin and key and key not in known and len(title) <= 70):
            result.append((language, title))
            known.add(key)
    # The first one is what people read on screen, so an English title goes before a transliterated one.
    english = next((clean(title) for language, title in every if language == "en" and clean(title)), None)
    names = [t for _, t in result]
    if english:
        names = [english] + [name for name in names if normal(name) != normal(english)]
    return names[:12]


def is_mature(work):
    """Berserk or Vagabond: the app finds them when their name is typed, but never suggests them."""
    attributes = work["attributes"]
    return attributes["contentRating"] == "erotica" or any(
        t["attributes"]["name"]["en"] == "Sexual Violence" for t in attributes["tags"]
    )


def main():
    if len(sys.argv) > 1:
        works = json.loads(pathlib.Path(sys.argv[1]).read_text("utf-8"))
    else:
        works = []
        for offset in range(0, WORKS, 100):
            works += page(offset)
            time.sleep(0.3)
    # Of the mature ones, only those published for a known audience.
    works = [work for work in works if not is_mature(work) or work["attributes"]["publicationDemographic"]]
    works = [work for work in works if not LEFT_OUT & {t["attributes"]["name"]["en"] for t in work["attributes"]["tags"]}]
    tags = {t["attributes"]["name"]["en"]: t["id"] for work in works for t in work["attributes"]["tags"]}
    names = sorted(tags)
    lines, known = ["|".join(names)], set()
    alive = readable(works)
    for work in works:
        attributes = work["attributes"]
        own = [t["attributes"]["name"]["en"] for t in attributes["tags"]]
        if work["id"] in known:
            continue
        known.add(work["id"])
        flags = DEMOGRAPHICS.get(attributes["publicationDemographic"], "-") + ORIGINS.get(attributes["originalLanguage"], "-")
        # Only the languages with chapters to read. A capital letter: they do not begin at the first one, or some are missing.
        for language, is_whole in sorted(alive.get(work["id"], {}).items()):
            flags += LANGUAGES[language] if is_whole else LANGUAGES[language].upper()
        if is_mature(work):
            flags += "m"
        lines.append("\t".join([work["id"], flags, ",".join(str(names.index(t)) for t in own), "|".join(titles(attributes))]))
    target = pathlib.Path(__file__).parent.parent / "app/src/main/assets/moku_titles.txt"
    target.write_text("\n".join(lines) + "\n", "utf-8", newline="\n")
    print(len(lines) - 1, "works,", target.stat().st_size, "bytes")


if __name__ == "__main__":
    main()

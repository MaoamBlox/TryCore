"""Holt die Item-Preise von TryCity und legt sie klein in prices.json ab (läuft bei GitHub, nicht in der Mod).

    prices.py preise   alle aktuellen Preise, eine Abfrage
    prices.py verlauf  Verlauf und verkaufte Menge, eine Abfrage je Item und Preisrunde

prices.json: {"updated": Sekunden, "items": {"diamond": {"n": [deutsch, englisch], "p": Preis, "v": Preis davor,
"s": verkauft in 24 Stunden, "h": [[Stunden seit 1970, Preis], ...]}}}
"""
import datetime, json, os, sys, time, urllib.error, urllib.request
from zoneinfo import ZoneInfo

FILE, BERLIN = "prices.json", ZoneInfo("Europe/Berlin")
WEEK_LIMIT = 17_000            # erlaubt sind 20.000 Abfragen in der Woche
KEEP = 14                      # 7 Tage, zwei Preisrunden am Tag
KEY = os.environ.get("TRYCITY_KEY", "").strip()
if not KEY:
    sys.exit("Das Secret TRYCITY_KEY fehlt.")


class Stop(Exception):
    pass


def ask(path):
    for attempt in range(4):
        request = urllib.request.Request("https://api.trycity.net/v1/" + path, headers={
            "Authorization": "Bearer " + KEY, "User-Agent": "TryCore (GitHub Actions)", "Accept": "application/json"})
        data["count"] += 1
        try:
            with urllib.request.urlopen(request, timeout=30) as answer:
                return json.load(answer)
        except urllib.error.HTTPError as e:
            text = e.read(300).decode(errors="replace")
            if e.code == 404:
                return None
            wait = int(e.headers.get("Retry-After") or 20)
            if e.code not in (429, 500, 502, 503, 504) or "weekly" in text or wait > 120:
                raise Stop(f"TryCity antwortet mit {e.code}: {text}")
            time.sleep(wait + 1)
        except (urllib.error.URLError, TimeoutError, ValueError):
            time.sleep(10)
    raise Stop("TryCity antwortet nicht.")


def hours(moment):
    return int(moment.timestamp() // 3600)


now = datetime.datetime.now(BERLIN)
# Neue Preise gibt es um 0 und 12 Uhr, mit ein paar Minuten Puffer
late = now - datetime.timedelta(minutes=4)
current = hours(late.replace(hour=0 if late.hour < 12 else 12, minute=0, second=0, microsecond=0))
week = "-".join(map(str, now.isocalendar()[:2]))
try:
    data = json.load(open(FILE, encoding="utf-8"))
except (OSError, ValueError):
    data = {}
if data.get("week") != week:
    data["week"], data["count"] = week, 0
items = data.setdefault("items", {})
problem = None

if sys.argv[1] == "preise":
    try:
        fresh = ask("items?prices=sell")["items"]
    except Stop as e:
        sys.exit(str(e))
    if not fresh:
        sys.exit("Keine Preise erhalten.")
    result = {}
    for item in fresh:
        if item.get("price") is None:
            continue
        id_ = item["material"].lower()
        entry = items.get(id_, {})
        if entry.get("f") is None:
            entry = {}
        entry.update(n=[item["name"]["de"], item["name"]["en"]], p=item["price"], v=item["previous_price"])
        history = entry.setdefault("h", [])
        if not history or history[-1][0] < current:
            history.append([current, item["price"]])
        entry["h"] = history[-KEEP:]
        result[id_] = entry
    data["items"] = items = result
    data["updated"] = int(time.time())
else:
    def due(entry):
        last = entry.get("f", 0)
        # Was gerade nicht verkauft wird, nur einmal am Tag nachsehen
        return last < current if entry.get("w", 1) > 0 else last <= current - 23
    todo = sorted((id_ for id_, entry in items.items() if due(entry)), key=lambda id_: -items[id_].get("w", 1))
    done = 0
    for id_ in todo:
        if data["count"] >= WEEK_LIMIT:
            problem = "Wochen-Grenze erreicht."
            break
        start = time.time()
        try:
            answer = ask(f"items/{id_.upper()}?days=7")
        except Stop as e:
            problem = str(e)
            break
        entry = items[id_]
        rounds = (answer or {}).get("history") or []
        if rounds:
            entry["h"] = [[hours(datetime.datetime.strptime(r["time"], "%Y-%m-%d %H:%M:%S").replace(tzinfo=BERLIN)),
                           r["price"]] for r in rounds][-KEEP:]
        entry["s"] = sum(r["sold"] or 0 for r in rounds[-2:])
        entry["w"] = sum(r["sold"] or 0 for r in rounds)
        entry["f"] = current
        done += 1
        time.sleep(max(0, 1.15 - (time.time() - start)))      # erlaubt sind 60 in der Minute
    print(done, "von", len(todo), "Verläufen geholt")
json.dump(data, open(FILE, "w", encoding="utf-8"), ensure_ascii=False, separators=(",", ":"))
print(len(items), "Items,", sum(e.get("w", 0) > 0 for e in items.values()), "davon diese Woche verkauft,",
      data["count"], "Abfragen in dieser Woche")
if problem:
    sys.exit(problem)

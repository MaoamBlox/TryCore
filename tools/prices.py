"""Holt die Item-Preise von TryCity und schreibt sie klein in prices.json (läuft bei GitHub, nicht in der Mod)."""
import json, os, sys, time, urllib.error, urllib.request

key = os.environ.get("TRYCITY_KEY", "").strip()
if not key:
    sys.exit("Das Secret TRYCITY_KEY fehlt.")
request = urllib.request.Request("https://api.trycity.net/v1/items?prices=all&days=7", headers={
    "Authorization": "Bearer " + key, "User-Agent": "TryCore (GitHub Actions)", "Accept": "application/json"})
try:
    with urllib.request.urlopen(request, timeout=30) as answer:
        items = json.load(answer)["items"]
except urllib.error.HTTPError as e:
    sys.exit(f"TryCity antwortet mit {e.code}: {e.read(300).decode(errors='replace')}")
if not items:
    sys.exit("Keine Preise erhalten.")

old = {}
if len(sys.argv) > 1 and os.path.exists(sys.argv[1]):
    try:
        old = json.load(open(sys.argv[1], encoding="utf-8")).get("items", {})
    except ValueError:
        pass
now = int(time.time())
short = {"price": "p", "previous_price": "v", "min_price": "lo", "max_price": "hi",
         "order_average": "o", "order_sold": "os", "auction_average": "a", "auction_sold": "as"}
result = {}
for item in items:
    id_ = item["material"].lower()
    entry = {"n": [item["name"]["de"], item["name"]["en"]]}
    for long, name in short.items():
        if item.get(long) is not None:
            entry[name] = item[long]
    # Verlauf: nur wenn sich der Preis geändert hat, höchstens 14 Runden (7 Tage)
    history = old.get(id_, {}).get("h", [])
    if "p" in entry:
        if not history and "v" in entry and entry["v"] != entry["p"]:
            history = [[now - 12 * 3600, entry["v"]]]
        if not history or history[-1][1] != entry["p"]:
            history = history + [[now, entry["p"]]]
    if history:
        entry["h"] = history[-14:]
    result[id_] = entry
json.dump({"updated": now, "items": result}, open("prices.json", "w", encoding="utf-8"),
          ensure_ascii=False, separators=(",", ":"))
print(len(result), "Items,", sum("p" in v for v in result.values()), "mit Sell-Preis,",
      sum("a" in v for v in result.values()), "mit Auktionshaus,", sum("o" in v for v in result.values()), "mit Orders")

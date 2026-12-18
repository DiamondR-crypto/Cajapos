import json

with open("collection_dump.json", "r") as f:
    data = json.load(f)

def inspect_items(items):
    for item in items:
        if "item" in item:
            print("=== Folder:", item.get("name"), "===")
            inspect_items(item["item"])
        else:
            req = item.get("request", {})
            name = item.get("name")
            method = req.get("method")
            url = req.get("url")
            url_str = url if isinstance(url, str) else url.get("raw")
            print(f"\n--- [{method}] {name} ---")
            print("URL:", url_str)
            body = req.get("body", {})
            if body:
                print("Body Mode:", body.get("mode"))
                raw = body.get("raw")
                if raw:
                    print("Raw Body:", raw[:800])

inspect_items(data.get("item", []))

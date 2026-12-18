import json

with open("collection_dump.json", "r") as f:
    data = json.load(f)

def find_requests(items):
    for item in items:
        if "item" in item:
            find_requests(item["item"])
        else:
            req = item.get("request", {})
            name = item.get("name")
            if "AUTENTICACION" in name.upper() or "EQUIVALENCIA" in name.upper() or "BASE USD" in name.upper():
                print(f"=== {name} ===")
                print(json.dumps(req, indent=2))

find_requests(data.get("item", []))

import urllib.request
import json

url = "https://documenter.gw.postman.com/api/collections/47200971/2sBY4Tpcxz?segregateAuth=true&versionTag=latest"
req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
try:
    with urllib.request.urlopen(req) as resp:
        data = json.loads(resp.read().decode("utf-8"))
        print("Collection name:", data.get("info", {}).get("name"))
        items = data.get("item", [])
        print("Number of top-level items/folders:", len(items))
        
        def print_items(items_list, indent=0):
            for item in items_list:
                name = item.get("name")
                request = item.get("request")
                if request:
                    method = request.get("method")
                    url_obj = request.get("url")
                    url_str = url_obj if isinstance(url_obj, str) else (url_obj.get("raw") if isinstance(url_obj, dict) else str(url_obj))
                    print("  " * indent + f"[{method}] {name} -> {url_str}")
                else:
                    print("  " * indent + f"Folder: {name}")
                    sub = item.get("item", [])
                    if sub:
                        print_items(sub, indent + 1)
                        
        print_items(items)
        with open("collection_dump.json", "w") as f:
            json.dump(data, f, indent=2)
        print("Saved collection_dump.json successfully")
except Exception as e:
    print("Error:", e)

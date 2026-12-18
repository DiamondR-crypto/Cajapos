import urllib.request
import re
import json

url = "https://documenter.getpostman.com/view/47200971/2sBY4Tpcxz"
req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64)"})
try:
    with urllib.request.urlopen(req) as resp:
        html = resp.read().decode("utf-8")
        print("HTML length:", len(html))
        # Look for window.hydrationData or similar json blob in postman documenter
        m = re.search(r'window\.hydrationData\s*=\s*(\{.+?\});', html, re.DOTALL)
        if m:
            print("Found hydrationData!")
            data = json.loads(m.group(1))
            print(json.dumps(data, indent=2)[:1000])
        else:
            print("hydrationData not found directly. Searching for collection json...")
            # search for any json inside script tags
            scripts = re.findall(r'<script[^>]*>(.*?)</script>', html, re.DOTALL)
            for idx, sc in enumerate(scripts):
                if "collection" in sc or "requests" in sc or "item" in sc:
                    print(f"Script {idx} length: {len(sc)}")
                    if len(sc) < 5000:
                        print(sc[:300])
except Exception as e:
    print("Error:", e)

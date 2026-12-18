import urllib.request
import re
import json

url = "https://documenter.getpostman.com/view/47200971/2sBY4Tpcxz"
req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64)"})
try:
    with urllib.request.urlopen(req) as resp:
        html = resp.read().decode("utf-8")
        print("HTML length:", len(html))
        # Search for postman collection data or JSON URLs in html
        urls = re.findall(r'https?://[^\s\"\'<>]+', html)
        for u in urls:
            if "collection" in u or "gw.postman.com" in u or "json" in u:
                print("Found URL:", u)
        
        # Search for script tags containing collection info
        m = re.search(r'window\.hydrationData\s*=\s*({.*?});</script>', html, re.DOTALL)
        if m:
            print("Found hydrationData via regex!")
            print(m.group(1)[:500])
        else:
            print("hydrationData not matched directly.")
except Exception as e:
    print("Error:", e)

import urllib.request
import re
import json

url = "https://documenter.getpostman.com/view/47200971/2sBY4Tpcxz"
req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64)"})
try:
    with urllib.request.urlopen(req) as resp:
        html = resp.read().decode("utf-8")
        print("HTML length:", len(html))
        urls = re.findall(r'https?://[^\s\"\'<>]+', html)
        for u in urls:
            if "collection" in u or "gw.postman.com" in u or "json" in u:
                print("Found URL:", u)
except Exception as e:
    print("Error:", e)

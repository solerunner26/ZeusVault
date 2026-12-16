"""
Builds the bundled brand logo pack (run on a PC, never by the app).

For every brand in core/brand/Brands.kt:
  1. Simple Icons (CC0) has it: write a vector drawable in the brand's colour (crisp at any size).
  2. Otherwise: the brand's official Android app icon from Google Play (512 px source, kept at 192 px),
     found by the app ID in Brands.kt or by searching Play for the brand's name. The app's title is
     written to report.json so every match can be checked by eye before the pack is used.
  3. Otherwise: the icon from its website domain, if it is at least 96 px and not a generic globe.
Results land in OUT (default tools/logos_out) as brand_<key>.xml / brand_<key>.webp, plus report.json.
Review them, then copy into app/src/main/res/drawable(-nodpi).

usage: python -I tools/fetch_logos.py [OUT]
"""
import io, json, os, re, sys, urllib.request, hashlib

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BRANDS = os.path.join(ROOT, "app/src/main/kotlin/com/zeusvault/core/brand/Brands.kt")
OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, "tools/logos_out")
SI_VER = "13.21.0"
UA = {"User-Agent": "Mozilla/5.0 (ZeusVault logo pack builder)"}


def get(url, timeout=30):
    with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=timeout) as r:
        return r.read()


def brands():
    src = open(BRANDS, encoding="utf-8").read()
    out = []
    for line in src.splitlines():
        m = re.search(r'\b\w+\("([a-z0-9_]+)", "([^"]+)", "([^"]*)"', line)
        if not m:
            continue
        doms = re.search(r'domains = listOf\(([^)]*)\)', line)
        pkg = re.search(r'(?:pkg|packageName) = "([\w.]+)"', line)
        out.append({
            "pkg": pkg.group(1) if pkg else None,
            "key": m.group(1), "name": m.group(2), "short": m.group(3),
            "domains": re.findall(r'"([^"]+)"', doms.group(1)) if doms else [],
        })
    seen, uniq = set(), []
    for b in out:
        if b["key"] not in seen:
            seen.add(b["key"]); uniq.append(b)
    return uniq


def simple_icons():
    data = json.loads(get(f"https://cdn.jsdelivr.net/npm/simple-icons@{SI_VER}/_data/simple-icons.json"))
    icons = data if isinstance(data, list) else data.get("icons", data)
    return {i["title"].lower(): i for i in icons}


def slug(title):
    # Simple Icons' own slug rules, enough for the titles used here.
    t = title.lower().replace("+", "plus").replace(".", "dot").replace("&", "and")
    return re.sub(r"[^a-z0-9]", "", t)


def vector(path_d, hex_color):
    return (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">\n'
        f'    <path android:fillColor="#FF{hex_color.upper()}" android:pathData="{path_d}" />\n'
        '</vector>\n'
    )


def favicon(domain):
    from PIL import Image
    url = ("https://t3.gstatic.com/faviconV2?client=SOCIAL&type=FAVICON&fallback_opts=TYPE,SIZE,URL"
           f"&url=https://{domain}&size=256")
    raw = get(url)
    im = Image.open(io.BytesIO(raw)).convert("RGBA")
    return im, hashlib.sha1(raw).hexdigest()


PLAY_UA = {"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/131 Safari/537.36",
           "Accept-Language": "en-IN,en"}


def play_icon(b):
    from PIL import Image
    import urllib.parse, html
    def page(u):
        return urllib.request.urlopen(urllib.request.Request(u, headers=PLAY_UA), timeout=30).read().decode("utf-8", "ignore")
    app_id = b.get("pkg")
    if not app_id:
        h = page("https://play.google.com/store/search?q=" + urllib.parse.quote(b["name"]) + "&c=apps&hl=en_IN&gl=IN")
        m = re.search(r"/store/apps/details\?id=([\w.]+)", h)
        if not m:
            return None
        app_id = m.group(1)
    h = page(f"https://play.google.com/store/apps/details?id={app_id}&hl=en_IN&gl=IN")
    title = html.unescape(re.search(r'<meta property="og:title" content="([^"]+)"', h).group(1)).replace(" – Apps on Google Play", "").replace(" - Apps on Google Play", "")
    dev = re.search(r'"author":\{"@type":"Person","name":"([^"]+)"', h) or re.search(r'href="/store/apps/dev(?:eloper)?\?id=[^"]+"[^>]*><span>([^<]+)<', h)
    icon = re.search(r'<meta property="og:image" content="([^"]+)"', h).group(1)
    icon = re.sub(r"=[swh]\d+.*$", "", icon) + "=s256"
    im = Image.open(io.BytesIO(get(icon))).convert("RGBA").resize((192, 192), Image.LANCZOS)
    return im, app_id, title, html.unescape(dev.group(1)) if dev else ""


def main():
    from PIL import Image
    os.makedirs(OUT, exist_ok=True)
    si = simple_icons()
    report = []
    globe_hashes = set()
    # The service's "no icon" globe, so it is never taken as a logo.
    try:
        _, h = favicon("no-such-domain-zeusvault.invalid"); globe_hashes.add(h)
    except Exception:
        pass
    for b in brands():
        entry = {"key": b["key"], "name": b["name"]}
        hit = next((si[t] for t in (b["name"].lower(), b["short"].lower(), b["key"]) if t in si), None)
        if hit:
            s = slug(hit["title"])
            try:
                svg = get(f"https://cdn.jsdelivr.net/npm/simple-icons@{SI_VER}/icons/{s}.svg").decode()
                d = re.search(r' d="([^"]+)"', svg).group(1)
                open(os.path.join(OUT, f"brand_{b['key']}.xml"), "w", encoding="utf-8").write(vector(d, hit["hex"]))
                entry.update(source="simple-icons", title=hit["title"], hex=hit["hex"])
                report.append(entry); print("SI ", b["key"], hit["title"]); continue
            except Exception as e:
                entry["si_error"] = str(e)
        try:
            got = play_icon(b)
        except Exception as e:
            got = None; entry["play_error"] = str(e)
        if got:
            im, app_id, title, dev = got
            im.save(os.path.join(OUT, f"brand_{b['key']}.webp"), "WEBP", lossless=True)
            entry.update(source="play", app=app_id, title=title, developer=dev)
            print("PLAY", b["key"], "|", title, "|", dev)
            report.append(entry); continue
        for dom in b["domains"]:
            try:
                im, h = favicon(dom)
                if h in globe_hashes or min(im.size) < 96:
                    entry.setdefault("rejected", []).append(f"{dom}: {im.size}")
                    continue
                im = im.resize((192, 192), Image.LANCZOS) if im.size[0] > 192 else im
                im.save(os.path.join(OUT, f"brand_{b['key']}.webp"), "WEBP", lossless=True)
                entry.update(source="favicon", domain=dom, size=list(im.size))
                print("FAV", b["key"], dom, im.size)
                break
            except Exception as e:
                entry.setdefault("errors", []).append(f"{dom}: {e}")
        if "source" not in entry:
            print("---", b["key"], "(keeps its initials)")
        report.append(entry)
    json.dump(report, open(os.path.join(OUT, "report.json"), "w"), indent=1)


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""کاتالوگ آماده صفحه خانه فریم را از TMDB می‌سازد تا برنامه بدون فیلترشکن
(وقتی api.themoviedb.org باز نمی‌شود) خانه را از CDN عمومی jsDelivr بگیرد:
https://cdn.jsdelivr.net/gh/mohamadzavare/Frame@beta/catalog/home.json
اجرا: python3 catalog/build_catalog.py  (کلید از TMDB_API_KEY یا از Api.kt خوانده می‌شود)
"""
import json, os, re, sys, urllib.request, datetime, pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent

def api_key():
    k = os.environ.get("TMDB_API_KEY", "").strip()
    if k: return k
    src = (ROOT / "app/src/main/java/com/moviebox/app/Api.kt").read_text(encoding="utf-8")
    m = re.search(r'DEFAULT_TMDB_KEY\s*=\s*"([^"]+)"', src)
    if not m: sys.exit("TMDB key not found")
    return m.group(1)

KEY = api_key()
ROWS = [
    ("ترند فیلم هفته", "trending/movie/week", False, ""),
    ("ترند سریال هفته", "trending/tv/week", True, ""),
    ("انیمه‌های محبوب", "discover/tv", True,
     "&with_genres=16&with_original_language=ja&sort_by=popularity.desc&vote_count.gte=50"),
    ("محبوب‌ترین فیلم‌ها", "movie/popular", False, ""),
    ("محبوب‌ترین سریال‌ها", "tv/popular", True, ""),
    ("بهترین امتیاز فیلم‌ها", "movie/top_rated", False, ""),
    ("بهترین امتیاز سریال‌ها", "tv/top_rated", True, ""),
]

def fetch(path, extra):
    url = f"https://api.themoviedb.org/3/{path}?api_key={KEY}&language=fa-IR{extra}"
    with urllib.request.urlopen(url, timeout=30) as r:
        return json.load(r).get("results", [])

def movie(m, is_tv):
    date = m.get("release_date") or m.get("first_air_date") or ""
    return {
        "id": "tmdb" + str(m.get("id", 0)),
        "title": m.get("title") or m.get("name") or "",
        "year": int(date[:4]) if date[:4].isdigit() else 0,
        "rating": m.get("vote_average", 0),
        "poster": ("https://image.tmdb.org/t/p/w500" + m["poster_path"]) if m.get("poster_path") else "",
        "backdrop": ("https://image.tmdb.org/t/p/w1280" + m["backdrop_path"]) if m.get("backdrop_path") else "",
        "overview": m.get("overview", ""),
        "isTv": is_tv,
        "popularity": m.get("popularity", 0),
        "originalTitle": m.get("original_title") or m.get("original_name") or "",
        "genreIds": m.get("genre_ids", []),
        "originalLanguage": m.get("original_language", ""),
    }

rows = []
for title, path, is_tv, extra in ROWS:
    items = [movie(m, is_tv) for m in fetch(path, extra) if m.get("poster_path")]
    print(title, len(items))
    rows.append({"title": title, "items": items})

out = {"generatedAt": datetime.datetime.now(datetime.timezone.utc).isoformat(), "rows": rows}
dest = ROOT / "catalog/home.json"
dest.write_text(json.dumps(out, ensure_ascii=False), encoding="utf-8")
print("wrote", dest, dest.stat().st_size, "bytes")

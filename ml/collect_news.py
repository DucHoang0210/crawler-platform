"""Bước 5a: thu thập bài báo nhắc tới các shop, để bạn gán nhãn.

    python collect_news.py --months 24

Cách làm: Dân trí và Tuổi Trẻ công bố sitemap, là danh sách link mọi bài đã đăng. Tên shop
thường nằm ngay trong link (".../fpt-shop-mien-phi-..."), nên ta lọc link trước rồi chỉ mở
những bài khớp. Mỗi bài chỉ lấy tiêu đề và đoạn sapo.

Chạy lại sẽ bỏ qua bài đã có, và không đụng vào cột label bạn đã điền.
"""
import argparse
import csv
import re
import time
import urllib.error
import urllib.request
from datetime import date
from html import unescape
from html.parser import HTMLParser
from urllib.robotparser import RobotFileParser

from common import DATA_DIR

USER_AGENT = "crawler-platform-bot/1.0"
DELAY_SECONDS = 1.0
OUTPUT = DATA_DIR / "news_raw.csv"
FIELDS = ["url", "brand", "title", "summary", "label"]

BRANDS = {
    "the-gioi-di-dong": "Thế Giới Di Động", "dien-may-xanh": "Điện Máy Xanh", "bach-hoa-xanh": "Bách Hóa Xanh",
    "fpt-shop": "FPT Shop", "cellphones": "CellphoneS", "hoang-ha-mobile": "Hoàng Hà Mobile",
    "viettel-store": "Viettel Store", "di-dong-viet": "Di Động Việt", "mediamart": "MediaMart",
    "nguyen-kim": "Nguyễn Kim", "phong-vu": "Phong Vũ", "gearvn": "GearVN",
    "shopee": "Shopee", "lazada": "Lazada", "tiki": "Tiki", "tiktok-shop": "TikTok Shop",
}
# Trùng tên nhưng không nói về shop.
IGNORE = ("shopee-cup", "tiki-taka")


class HeadParser(HTMLParser):
    """Đọc thẻ og:title và og:description ở đầu trang."""

    def __init__(self):
        super().__init__()
        self.meta = {}

    def handle_starttag(self, tag, attrs):
        if tag == "meta":
            a = dict(attrs)
            key = a.get("property") or a.get("name")
            if key and a.get("content"):
                self.meta.setdefault(key.lower(), a["content"])


_robots = {}
_last_call = 0.0


def fetch(url):
    """Tải một trang: tôn trọng robots.txt và nghỉ giữa hai lần gọi."""
    global _last_call
    host = "/".join(url.split("/")[:3])
    if host not in _robots:
        robots = RobotFileParser()
        robots.parse(_get(host + "/robots.txt").splitlines())
        _robots[host] = robots
    if not _robots[host].can_fetch(USER_AGENT, url):
        raise PermissionError("robots.txt không cho phép")
    return _get(url)


def _get(url):
    global _last_call
    time.sleep(max(0.0, _last_call + DELAY_SECONDS - time.monotonic()))
    request = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            return response.read().decode("utf-8", errors="replace")
    finally:
        _last_call = time.monotonic()


def sitemaps(months):
    """Link sitemap của từng tháng, từ tháng này trở về trước."""
    year, month = date.today().year, date.today().month
    tuoitre = re.findall(r"<loc>([^<]*)</loc>", fetch("https://tuoitre.vn/sitemaps/index.rss"))
    for _ in range(months):
        yield f"https://dantri.com.vn/sitemaps/article-{year}-{month:02d}-01.xml"
        yield from (u for u in tuoitre if f"/sitemaps-{year}-{month}-" in u)
        year, month = (year, month - 1) if month > 1 else (year - 1, 12)


def find_brand(url):
    slug = url.rsplit("/", 1)[-1]
    if any(word in slug for word in IGNORE):
        return None
    # Có gạch nối hai bên để "tiki" không khớp với một từ dài hơn.
    return next((name for key, name in BRANDS.items() if f"-{key}-" in f"-{slug}-"), None)


def parse_article(html):
    parser = HeadParser()
    parser.feed(html)
    clean = lambda s: re.sub(r"\s+", " ", unescape(s)).strip()
    title = clean(parser.meta.get("og:title", ""))
    summary = clean(parser.meta.get("og:description", "") or parser.meta.get("description", ""))
    return title, re.sub(r"^\(Dân trí\)\s*[-–]?\s*", "", summary)


def main():
    arguments = argparse.ArgumentParser()
    arguments.add_argument("--months", type=int, default=24)
    arguments.add_argument("--limit", type=int, default=1000, help="tổng số bài tối đa trong file")
    args = arguments.parse_args()

    seen = set()
    if OUTPUT.exists():
        with OUTPUT.open(encoding="utf-8-sig", newline="") as f:
            seen = {row["url"] for row in csv.DictReader(f)}
    print(f"Đã có {len(seen)} bài")

    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    new_file = not OUTPUT.exists()
    with OUTPUT.open("a", encoding="utf-8" if not new_file else "utf-8-sig", newline="") as f:
        writer = csv.DictWriter(f, FIELDS)
        if new_file:
            writer.writeheader()
        for sitemap in sitemaps(args.months):
            if len(seen) >= args.limit:
                break
            try:
                urls = re.findall(r"<loc>([^<]*)</loc>", fetch(sitemap))
            except (OSError, PermissionError) as e:
                print(f"Bỏ qua {sitemap}: {e}")
                continue
            matches = [(u, b) for u in dict.fromkeys(urls) if u not in seen and (b := find_brand(u))]
            print(f"{sitemap.rsplit('/', 1)[-1]}: {len(urls)} bài, {len(matches)} bài khớp")
            for url, brand in matches[:args.limit - len(seen)]:
                try:
                    title, summary = parse_article(fetch(url))
                except (OSError, PermissionError) as e:
                    print(f"  lỗi {url}: {e}")
                    continue
                if title:
                    writer.writerow({"url": url, "brand": brand, "title": title, "summary": summary, "label": ""})
                    f.flush()  # ghi ngay, ngắt giữa chừng không mất bài đã lấy
                    seen.add(url)
    print(f"Xong: {len(seen)} bài trong {OUTPUT}. Mở bằng Excel và điền cột label.")


if __name__ == "__main__":
    main()

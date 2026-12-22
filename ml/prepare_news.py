"""Bước 5b: lấy các bài đã gán nhãn trong data/news_raw.csv, chia thành train/val/test.

    python prepare_news.py

Chia 70/15/15, giữ tỉ lệ các nhãn như nhau ở ba tập. Bài trùng tiêu đề chỉ giữ một, vì nếu
cùng một bài nằm ở cả train và test thì mô hình chỉ cần nhớ lại, điểm test sẽ đẹp giả.
"""
import pandas as pd
from sklearn.model_selection import train_test_split

from common import DATA_DIR, LABELS, parse_label, strip_accents


def main():
    source = DATA_DIR / "news_raw.csv"
    if not source.exists():
        raise SystemExit("Chưa có data/news_raw.csv. Hãy chạy collect_news.py trước.")
    df = pd.read_csv(source, dtype=str, keep_default_na=False)

    filled = df["label"].str.strip() != ""
    df["label"] = df["label"].map(parse_label)
    wrong = df[filled & df["label"].isna()]
    if len(wrong):
        lines = ", ".join(str(i + 2) for i in wrong.index[:20])
        raise SystemExit(f"{len(wrong)} dòng có nhãn không hiểu được. Sửa trong Excel ở dòng: {lines}")

    df = df[filled].copy()
    df["label"] = df["label"].astype(int)
    df = df[~df["title"].map(strip_accents).duplicated()]
    df["text"] = (df["title"].str.rstrip(". ") + ". " + df["summary"]).str.strip()

    counts = df["label"].value_counts().reindex(range(len(LABELS)), fill_value=0)
    print("Đã gán nhãn: " + ", ".join(f"{LABELS[i]} {n}" for i, n in counts.items()))
    if counts.min() < 10:
        raise SystemExit("Mỗi nhãn cần ít nhất 10 bài để chia được ba tập (nên có từ 100 trở lên).")
    if counts.min() / counts.sum() < 0.15:
        print(f"Lưu ý: nhãn {LABELS[counts.idxmin()]} dưới 15%, nên tìm thêm bài loại này.")

    train, rest = train_test_split(df, test_size=0.3, stratify=df["label"], random_state=42)
    val, test = train_test_split(rest, test_size=0.5, stratify=rest["label"], random_state=42)
    out = DATA_DIR / "news"
    out.mkdir(exist_ok=True)
    for name, part in (("train", train), ("val", val), ("test", test)):
        part[["text", "label", "url"]].to_csv(out / f"{name}.csv", index=False, encoding="utf-8")
        print(f"{name}: {len(part)} bài")


if __name__ == "__main__":
    main()

"""Bước 1: tải bộ UIT-VSFC và công cụ tách từ VnCoreNLP (khoảng 30 MB).

Vì sao không dùng load_dataset("uitnlp/vietnamese_students_feedback")? Bộ này đăng kèm một
script Python để tự tải, mà thư viện datasets từ bản 4 không chạy script nữa. Hugging Face
có sẵn bản đã đổi sang Parquet, nên ta tải thẳng bản đó.

Vì sao không dùng py_vncorenlp.download_model()? Hàm đó gọi lệnh wget, Windows không có.
"""
import io
import urllib.request

import pandas as pd

from common import DATA_DIR, LABELS, ROOT

VSFC = ("https://huggingface.co/datasets/uitnlp/vietnamese_students_feedback/resolve/"
        "refs%2Fconvert%2Fparquet/default/{}/0000.parquet")
VNCORENLP = "https://raw.githubusercontent.com/vncorenlp/VnCoreNLP/master/"
# Chỉ cần phần tách từ, không cần gán từ loại hay nhận diện tên riêng.
VNCORENLP_FILES = ["VnCoreNLP-1.2.jar", "models/wordsegmenter/vi-vocab", "models/wordsegmenter/wordsegmenter.rdr"]


def fetch(url):
    with urllib.request.urlopen(url, timeout=120) as response:
        return response.read()


def download_vsfc():
    out = DATA_DIR / "vsfc"
    out.mkdir(parents=True, exist_ok=True)
    for ours, theirs in (("train", "train"), ("val", "validation"), ("test", "test")):
        df = pd.read_parquet(io.BytesIO(fetch(VSFC.format(theirs))))
        df = df.rename(columns={"sentence": "text", "sentiment": "label"})[["text", "label"]]
        df.to_csv(out / f"{ours}.csv", index=False, encoding="utf-8")
        counts = df["label"].value_counts().sort_index()
        print(f"{ours}: {len(df)} câu, " + ", ".join(f"{LABELS[i]} {n}" for i, n in counts.items()))


def download_vncorenlp():
    for name in VNCORENLP_FILES:
        path = ROOT / "vncorenlp" / name
        if path.exists():
            continue
        path.parent.mkdir(parents=True, exist_ok=True)
        print(f"Đang tải {name}...")
        data = fetch(VNCORENLP + name)
        path.write_bytes(data)  # ghi khi đã tải đủ, nên ngắt giữa chừng không để lại file hỏng


if __name__ == "__main__":
    download_vsfc()
    download_vncorenlp()
    print("Xong bước 1.")

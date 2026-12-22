"""Hàm dùng chung cho mọi bước: nhãn, đọc dữ liệu, chấm điểm.

Đặt một chỗ để mô hình mốc và PhoBERT được chấm theo đúng một cách. Nếu mỗi file
tự chấm một kiểu thì so sánh hai mô hình không còn ý nghĩa.
"""
import json
import sys
import unicodedata
from pathlib import Path

import pandas as pd
from sklearn.metrics import accuracy_score, classification_report, confusion_matrix, f1_score

for stream in (sys.stdout, sys.stderr):
    stream.reconfigure(encoding="utf-8")  # terminal Windows in được tiếng Việt

ROOT = Path(__file__).resolve().parent
DATA_DIR = ROOT / "data"
RESULTS_DIR = ROOT / "results"
SPLITS = ("train", "val", "test")

# Mô hình chỉ làm việc với số: 0 = tiêu cực, 1 = trung tính, 2 = tích cực.
# Thứ tự này trùng với bộ UIT-VSFC nên không phải đổi nhãn.
LABELS = ["negative", "neutral", "positive"]

_ALIASES = {
    "negative": 0, "neg": 0, "tieu cuc": 0, "0": 0,
    "neutral": 1, "neu": 1, "trung tinh": 1, "1": 1,
    "positive": 2, "pos": 2, "tich cuc": 2, "2": 2,
}


def strip_accents(text):
    """'Tiêu Cực' -> 'tieu cuc'."""
    text = unicodedata.normalize("NFD", str(text))
    text = "".join(ch for ch in text if unicodedata.category(ch) != "Mn")
    return text.replace("đ", "d").replace("Đ", "D").lower().strip()


def parse_label(value):
    """Đổi nhãn gõ tay ('Tiêu cực', 'neg', '0') thành số. Ô trống hoặc gõ sai trả về None."""
    key = strip_accents(value)
    # Excel hay đổi 0 thành 0.0 khi cột có ô trống.
    return _ALIASES.get(key[:-2] if key.endswith(".0") else key)


def load_split(dataset, split, segmented=False):
    """Đọc data/<dataset>/<split>.csv, gồm cột text và label (số)."""
    folder = DATA_DIR / (f"{dataset}_seg" if segmented else dataset)
    path = folder / f"{split}.csv"
    if not path.exists():
        step = "segment.py" if segmented else ("download_data.py" if dataset == "vsfc" else "prepare_news.py")
        raise SystemExit(f"Chưa có {path}. Hãy chạy {step} trước.")
    return pd.read_csv(path, dtype={"text": str, "label": int}, keep_default_na=False)


def report(name, dataset, texts, y_true, y_pred):
    """In bảng điểm, lưu kết quả và các câu đoán sai vào results/."""
    ids = list(range(len(LABELS)))
    print("\n" + classification_report(y_true, y_pred, labels=ids, target_names=LABELS, digits=4, zero_division=0))
    matrix = confusion_matrix(y_true, y_pred, labels=ids)
    print("Ma trận nhầm lẫn (hàng = nhãn thật, cột = mô hình đoán):")
    print(pd.DataFrame(matrix, index=LABELS, columns=LABELS).to_string())

    score = {
        "model": name,
        "dataset": dataset,
        "test_size": len(y_true),
        "accuracy": round(float(accuracy_score(y_true, y_pred)), 4),
        "macro_f1": round(float(f1_score(y_true, y_pred, labels=ids, average="macro", zero_division=0)), 4),
        "f1_negative": round(float(f1_score(y_true, y_pred, labels=[0], average="macro", zero_division=0)), 4),
    }
    RESULTS_DIR.mkdir(exist_ok=True)
    stem = f"{name}_{dataset}"
    (RESULTS_DIR / f"{stem}.json").write_text(json.dumps(score, ensure_ascii=False, indent=2), encoding="utf-8")

    rows = [(t, LABELS[a], LABELS[b]) for t, a, b in zip(texts, y_true, y_pred) if a != b]
    pd.DataFrame(rows, columns=["text", "that", "doan"]).to_csv(
        RESULTS_DIR / f"{stem}_errors.csv", index=False, encoding="utf-8-sig")
    print(f"\nmacro-F1 = {score['macro_f1']}. Đã lưu điểm và {len(rows)} câu đoán sai vào results/{stem}*")
    return score

"""Bước 6: gom mọi kết quả trong results/ thành một bảng để đưa vào slide."""
import json

import pandas as pd

from common import RESULTS_DIR


def main():
    rows = [json.loads(p.read_text(encoding="utf-8")) for p in sorted(RESULTS_DIR.glob("*.json"))]
    if not rows:
        raise SystemExit("Chưa có kết quả nào. Hãy chạy baseline.py hoặc train_phobert.py trước.")
    print(pd.DataFrame(rows).sort_values(["dataset", "macro_f1"]).to_string(index=False))


if __name__ == "__main__":
    main()

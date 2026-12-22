"""Bước 3: tách từ cho PhoBERT.

    python segment.py --data vsfc

PhoBERT được học trên văn bản đã nối từ ghép bằng dấu gạch dưới: "sinh viên" thành "sinh_viên".
Đưa văn bản chưa tách từ vào thì nó gặp những từ khác với lúc nó học, và đoán kém đi.
Kết quả được lưu ra data/<bộ>_seg để không phải tách lại mỗi lần train.
"""
import argparse
import os
from pathlib import Path

from common import DATA_DIR, ROOT, SPLITS, load_split


def find_java():
    """VnCoreNLP viết bằng Java. Nếu chưa đặt JAVA_HOME thì dùng JDK mà IntelliJ đã tải."""
    if os.environ.get("JAVA_HOME"):
        return
    jdks = sorted(p for p in (Path.home() / ".jdks").glob("*") if (p / "bin").is_dir())
    if not jdks:
        raise SystemExit("Không tìm thấy Java. Hãy đặt biến JAVA_HOME trỏ tới thư mục JDK.")
    os.environ["JAVA_HOME"] = str(jdks[-1])


class Segmenter:
    def __init__(self):
        folder = ROOT / "vncorenlp"
        if not (folder / "VnCoreNLP-1.2.jar").exists():
            raise SystemExit("Chưa có VnCoreNLP. Hãy chạy download_data.py trước.")
        find_java()
        import py_vncorenlp
        cwd = os.getcwd()
        self._model = py_vncorenlp.VnCoreNLP(annotators=["wseg"], save_dir=str(folder))
        os.chdir(cwd)  # thư viện tự đổi thư mục làm việc, ta trả lại như cũ

    def __call__(self, text):
        # VnCoreNLP trả về danh sách câu; ta nối lại vì cả đoạn chỉ có một nhãn.
        return " ".join(self._model.word_segment(text)) if text.strip() else ""


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--data", default="vsfc", choices=["vsfc", "news"])
    args = parser.parse_args()

    splits = {name: load_split(args.data, name) for name in SPLITS}
    segment = Segmenter()
    out = DATA_DIR / f"{args.data}_seg"
    out.mkdir(parents=True, exist_ok=True)
    for name, df in splits.items():
        before = df["text"].iloc[0]
        df["text"] = df["text"].map(segment)
        df.to_csv(out / f"{name}.csv", index=False, encoding="utf-8")
        print(f"{name}: {len(df)} câu. Ví dụ: {before}  ->  {df['text'].iloc[0]}")


if __name__ == "__main__":
    main()

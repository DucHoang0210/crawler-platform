"""Thử mô hình đã train với câu bất kỳ.

    python predict.py "Shop bị khách tố bán hàng giả"
"""
import argparse

import torch
from transformers import AutoModelForSequenceClassification, AutoTokenizer

from common import LABELS, ROOT
from segment import Segmenter


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("text", nargs="+")
    parser.add_argument("--model", default=str(ROOT / "models" / "phobert_vsfc"))
    args = parser.parse_args()

    segment = Segmenter()
    tokenizer = AutoTokenizer.from_pretrained(args.model)
    model = AutoModelForSequenceClassification.from_pretrained(args.model).eval()
    for text in args.text:
        encoded = tokenizer(segment(text), truncation=True, max_length=256, return_tensors="pt")
        with torch.no_grad():
            # softmax đổi 3 điểm số thành 3 xác suất có tổng bằng 1.
            probs = torch.softmax(model(input_ids=encoded["input_ids"],
                                        attention_mask=encoded["attention_mask"]).logits[0], dim=-1)
        print(text)
        for label, p in zip(LABELS, probs):
            print(f"  {label:<9}{p:.1%}")


if __name__ == "__main__":
    main()

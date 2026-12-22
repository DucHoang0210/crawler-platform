"""Bước 4: dạy thêm (fine-tune) PhoBERT.

    python train_phobert.py --data vsfc                              # giai đoạn 1: học cảm xúc chung
    python train_phobert.py --data news --model models/phobert_vsfc  # giai đoạn 2: học riêng bài báo
    python train_phobert.py --data news --model models/phobert_vsfc --eval-only  # chỉ chấm, không học

Đọc file theo thứ tự số 1 đến 6. Ba tập dữ liệu có ba việc khác nhau:
    train : mô hình học từ đây
    val   : chấm sau mỗi epoch, để chọn epoch tốt nhất
    test  : chỉ chấm đúng một lần ở cuối, là con số đưa vào đồ án
Nếu chọn epoch bằng tập test thì điểm test bị đẹp hơn thật, vì ta đã chọn theo chính nó.
"""
import argparse
from pathlib import Path

import numpy as np
import torch
from sklearn.metrics import accuracy_score, f1_score
from torch.utils.data import Dataset
from transformers import (AutoModelForSequenceClassification, AutoTokenizer, DataCollatorWithPadding,
                          Trainer, TrainingArguments, set_seed)

from common import LABELS, ROOT, load_split, report


class TextDataset(Dataset):
    """Đưa từng câu cho Trainer dưới dạng số."""

    def __init__(self, df, tokenizer, max_length):
        # Tokenizer cắt câu thành mảnh từ rồi đổi mỗi mảnh thành số thứ tự trong từ điển.
        self.items = tokenizer(df["text"].tolist(), truncation=True, max_length=max_length)["input_ids"]
        self.labels = df["label"].tolist()

    def __len__(self):
        return len(self.labels)

    def __getitem__(self, i):
        return {"input_ids": self.items[i], "attention_mask": [1] * len(self.items[i]), "labels": self.labels[i]}


class WeightedTrainer(Trainer):
    """Giống Trainer thường, chỉ khác là sai ở nhãn hiếm bị phạt nặng hơn."""

    def __init__(self, *args, class_weights, **kwargs):
        super().__init__(*args, **kwargs)
        self.class_weights = class_weights

    def compute_loss(self, model, inputs, return_outputs=False, **kwargs):
        labels = inputs.pop("labels")
        outputs = model(**inputs)
        # logits: 3 điểm số cho 3 nhãn. Cross-entropy lớn khi nhãn đúng nhận xác suất thấp.
        loss = torch.nn.functional.cross_entropy(
            outputs.logits.float(), labels, weight=self.class_weights.to(outputs.logits.device))
        return (loss, outputs) if return_outputs else loss


def class_weights(labels):
    """Nhãn có ít câu nhận trọng số lớn. Ví dụ 100 câu so với 1000 câu thì nặng gấp 10."""
    counts = np.bincount(labels, minlength=len(LABELS))
    if (counts == 0).any():
        missing = [LABELS[i] for i in np.flatnonzero(counts == 0)]
        raise SystemExit(f"Tập train không có câu nào thuộc nhãn {missing}. Hãy gán thêm nhãn.")
    return torch.tensor(counts.sum() / (len(LABELS) * counts), dtype=torch.float)


def metrics(prediction):
    predicted = prediction.predictions.argmax(-1)
    return {"accuracy": accuracy_score(prediction.label_ids, predicted),
            "macro_f1": f1_score(prediction.label_ids, predicted, average="macro", zero_division=0)}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--data", default="vsfc", choices=["vsfc", "news"])
    parser.add_argument("--model", default="vinai/phobert-base-v2", help="mô hình bắt đầu")
    parser.add_argument("--epochs", type=float, default=3, help="số lượt đọc hết tập train")
    parser.add_argument("--batch-size", type=int, default=16, help="GPU báo hết bộ nhớ thì giảm còn 8")
    parser.add_argument("--lr", type=float, default=2e-5, help="độ lớn mỗi lần chỉnh trọng số")
    parser.add_argument("--max-length", type=int, default=128, help="số mảnh từ tối đa, PhoBERT cho đến 256")
    parser.add_argument("--resume", action="store_true", help="học tiếp từ lần lưu gần nhất nếu bị ngắt")
    parser.add_argument("--eval-only", action="store_true", help="chỉ chấm mô hình có sẵn trên tập test")
    args = parser.parse_args()
    set_seed(42)  # cố định phần ngẫu nhiên để chạy lại ra kết quả gần như cũ

    name = Path(args.model).name if args.eval_only else f"phobert_{args.data}"
    use_gpu = torch.cuda.is_available()
    print("Chạy bằng " + (torch.cuda.get_device_name(0) if use_gpu else "CPU (chậm, xem README bước 0)"))

    # 1) Đọc dữ liệu đã tách từ.
    train, val, test = (load_split(args.data, s, segmented=True) for s in ("train", "val", "test"))

    # 2) Tải PhoBERT và gắn thêm một lớp 3 đầu ra ở cuối. Lớp này mới, chưa biết gì, nên thư viện
    #    báo "newly initialized". Đó là bình thường: train chính là để dạy nó.
    tokenizer = AutoTokenizer.from_pretrained(args.model)
    model = AutoModelForSequenceClassification.from_pretrained(
        args.model, num_labels=len(LABELS), id2label=dict(enumerate(LABELS)),
        label2id={label: i for i, label in enumerate(LABELS)})

    # 3) Đổi chữ thành số.
    train_set, val_set, test_set = (TextDataset(df, tokenizer, args.max_length) for df in (train, val, test))

    # 4) Cách học.
    checkpoints = ROOT / "checkpoints" / name
    settings = TrainingArguments(
        output_dir=str(checkpoints),
        num_train_epochs=args.epochs,
        per_device_train_batch_size=args.batch_size,
        per_device_eval_batch_size=args.batch_size * 2,
        learning_rate=args.lr,              # nhỏ, vì chỉ muốn chỉnh nhẹ kiến thức PhoBERT đã có
        warmup_steps=0.1,                   # 10% số bước đầu tăng dần tốc độ học từ 0
        weight_decay=0.01,                  # kéo trọng số về nhỏ, giảm học vẹt
        eval_strategy="epoch",
        save_strategy="epoch",
        save_total_limit=2,
        load_best_model_at_end=True,        # giữ epoch có macro-F1 cao nhất trên tập val
        metric_for_best_model="macro_f1",
        fp16=use_gpu,                       # số 16 bit: nhanh hơn và vừa GPU 4 GB
        logging_steps=50,
        report_to="none",
        seed=42,
    )

    # 5) Vòng lặp học: đoán -> tính loss -> tính hướng sửa (backpropagation) -> sửa trọng số.
    trainer = WeightedTrainer(
        model=model, args=settings, train_dataset=train_set, eval_dataset=val_set,
        processing_class=tokenizer, data_collator=DataCollatorWithPadding(tokenizer),
        compute_metrics=metrics, class_weights=class_weights(train["label"]))
    if not args.eval_only:
        trainer.train(resume_from_checkpoint=args.resume)
        target = ROOT / "models" / name
        trainer.save_model(str(target))  # lúc này trainer đang giữ epoch tốt nhất
        print(f"Đã lưu mô hình vào {target}")

    # 6) Học xong mới chấm tập test.
    predicted = trainer.predict(test_set).predictions.argmax(-1)
    report(name, args.data, test["text"], test["label"], predicted)


if __name__ == "__main__":
    main()

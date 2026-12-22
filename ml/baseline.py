"""Bước 2: mô hình mốc TF-IDF + Logistic Regression.

    python baseline.py                 # trên UIT-VSFC
    python baseline.py --data news     # trên bài báo bạn đã gán nhãn

Mô hình mốc trả lời câu hỏi "PhoBERT có thật sự đáng dùng không?". Nó chạy vài giây và
giải thích được bằng tay: mỗi từ có một con số kéo về phía tiêu cực hoặc tích cực.
"""
import argparse

from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.linear_model import LogisticRegression

from common import LABELS, load_split, report


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--data", default="vsfc", choices=["vsfc", "news"])
    args = parser.parse_args()

    train = load_split(args.data, "train")
    test = load_split(args.data, "test")

    # 1) Biến câu thành dãy số. Mỗi cột là một từ hoặc cụm 2 từ ("không", "không tốt").
    #    Giá trị = từ đó xuất hiện nhiều trong câu (TF) x hiếm trong cả bộ dữ liệu (IDF).
    #    token_pattern giữ cả từ một chữ cái; mặc định của thư viện sẽ bỏ chúng.
    vectorizer = TfidfVectorizer(ngram_range=(1, 2), min_df=2, sublinear_tf=True, token_pattern=r"(?u)\b\w+\b")
    x_train = vectorizer.fit_transform(train["text"])  # chỉ học từ vựng trên tập train
    x_test = vectorizer.transform(test["text"])        # tập test chỉ được áp dụng, không được học
    print(f"{x_train.shape[0]} câu train, mỗi câu là một dãy {x_train.shape[1]} số")

    # 2) Học một trọng số cho mỗi cặp (từ, nhãn). class_weight="balanced" phạt nặng hơn khi
    #    sai ở nhãn hiếm, để mô hình không bỏ qua nhãn ít câu.
    model = LogisticRegression(max_iter=2000, class_weight="balanced")
    model.fit(x_train, train["label"])

    # 3) Chấm trên tập test, những câu mô hình chưa từng thấy.
    report("tfidf", args.data, test["text"], test["label"], model.predict(x_test))

    # 4) Mở "bộ não" ra xem: từ nào kéo mạnh nhất về mỗi nhãn.
    words = vectorizer.get_feature_names_out()
    for row, label_id in enumerate(model.classes_):
        top = model.coef_[row].argsort()[::-1][:12]
        print(f"{LABELS[label_id]}: " + ", ".join(words[i] for i in top))


if __name__ == "__main__":
    main()

# Mô hình tích cực / tiêu cực

Code để tự train mô hình đọc tin tức tiếng Việt và cho biết tin đó **tiêu cực**, **trung tính** hay **tích cực** với shop.
Mỗi file là một bước, có giải thích trong code. Nên đọc file trước khi chạy.

```
download_data → baseline (mốc) → segment → train_phobert (giai đoạn 1: UIT-VSFC)
                                                   ↓
collect_news → bạn gán nhãn → prepare_news → segment → train_phobert (giai đoạn 2: bài báo) → compare
```

Chạy mọi lệnh trong thư mục `ml`, sau khi bật môi trường:

```powershell
cd D:\Dev\crawler-platform\ml
.\.venv\Scripts\Activate.ps1
```

## Bước 0. Cài môi trường

`pip install torch` trên Windows chỉ cài bản CPU. Máy có GPU NVIDIA cần bản CUDA (tải khoảng 570 MB):

```powershell
pip install torch==2.16.0+cu132 --index-url https://download.pytorch.org/whl/cu132
pip install -r requirements.txt
python -c "import torch; print(torch.cuda.is_available())"
```

Dòng cuối phải in ra `True`.

PhoBERT yêu cầu đăng nhập Hugging Face mới cho tải:
1. Tạo tài khoản ở https://huggingface.co, mở https://huggingface.co/vinai/phobert-base-v2 và đồng ý điều khoản.
2. Tạo token loại **Read** ở https://huggingface.co/settings/tokens.
3. Chạy `hf auth login` rồi dán token. Đừng ghi token vào code hay commit lên git.

Bản `phobert-base-v2` dùng giấy phép AGPL-3.0, bản cũ `vinai/phobert-base` là MIT. Nên ghi rõ bản đã dùng trong đồ án.

## Bước 1 và 2. Dữ liệu và mô hình mốc (chưa cần GPU, chưa cần tài khoản)

```powershell
python download_data.py
python baseline.py
```

Ghi lại **macro-F1** và các từ kéo mạnh nhất về mỗi nhãn. Thử đoán vì sao mô hình sai ở vài câu trong
`results/tfidf_vsfc_errors.csv`.

## Bước 3 và 4. PhoBERT, giai đoạn 1

```powershell
python segment.py --data vsfc
python train_phobert.py --data vsfc
python predict.py "Shop bị khách tố bán hàng giả" "Nhân viên không tệ chút nào"
```

Báo `CUDA out of memory` thì thêm `--batch-size 8`. Bị ngắt giữa chừng thì thêm `--resume`.
Khi chạy, `loss` phải giảm dần. Nếu `eval_macro_f1` đi xuống trong khi `loss` vẫn giảm thì mô hình đang học vẹt.

## Bước 5. Bài báo thật, giai đoạn 2

UIT-VSFC là nhận xét của sinh viên, cách viết khác báo chí, nên cần dạy thêm bằng bài báo.

```powershell
python collect_news.py --months 24
```

Mở `data/news_raw.csv` bằng Excel, điền cột `label`: `tiêu cực`, `trung tính` hoặc `tích cực`. Lưu lại đúng dạng CSV UTF-8
và **đóng Excel** trước khi chạy lệnh khác. Quy tắc gán nhãn:

- Chấm thái độ **với shop ở cột `brand`**, không phải với cả bài. "Bắt nhóm bán hàng giả trên Shopee" khác với "Shopee bị phạt".
  Hãy chọn một cách xử lý cho loại bài này, viết ra, và giữ nguyên từ đầu đến cuối.
- Chỉ đưa tin hoặc nhắc tên: trung tính.
- Bài quảng cáo của shop cũng cần một quy tắc cố định, vì loại này rất nhiều.
- Nên có ít nhất 600 bài, mỗi nhãn ít nhất 100. Chưa đủ thì tăng `--months`.

```powershell
python prepare_news.py
python segment.py --data news
python baseline.py --data news
python train_phobert.py --data news --model models/phobert_vsfc --eval-only
python train_phobert.py --data news --model models/phobert_vsfc
```

## Bước 6. Bảng so sánh cho slide

```powershell
python compare.py
```

Bảng cho biết hai điều: PhoBERT hơn mô hình mốc bao nhiêu, và giai đoạn 2 giúp được bao nhiêu
(dòng `phobert_vsfc` so với `phobert_news`, cùng `dataset` là `news`).

Kiểm tra code: `python -m unittest test_ml`.

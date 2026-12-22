"""Kiểm tra nhanh các hàm xử lý chữ: python -m unittest test_ml"""
import unittest

from collect_news import find_brand, parse_article
from common import parse_label


class TextRulesTest(unittest.TestCase):
    def test_labels_typed_by_hand(self):
        for value, expected in {"Tiêu cực": 0, "neg": 0, "0.0": 0, "trung tính": 1, " Tích cực ": 2, "2": 2}.items():
            self.assertEqual(expected, parse_label(value), value)
        self.assertIsNone(parse_label(""))
        self.assertIsNone(parse_label("khen"))

    def test_brand_from_link(self):
        self.assertEqual("FPT Shop", find_brand("https://dantri.com.vn/cong-nghe/dai-dien-fpt-shop-doi-moi-1.htm"))
        self.assertIsNone(find_brand("https://tuoitre.vn/clb-o-shopee-cup-1.htm"))
        self.assertIsNone(find_brand("https://dantri.com.vn/kinh-doanh/samsung-va-shopeepay-1.htm"))

    def test_article_head(self):
        html = ('<meta property="og:title" content="Tiki &amp; đối tác">'
                '<meta property="og:description" content="(Dân trí) - Đoạn  sapo.">')
        self.assertEqual(("Tiki & đối tác", "Đoạn sapo."), parse_article(html))


if __name__ == "__main__":
    unittest.main()

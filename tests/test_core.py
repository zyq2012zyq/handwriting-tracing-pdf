import os
import tempfile
import unittest
from pathlib import Path

import pymupdf

from tracing import LayoutConfig, LayoutError, generate_pdf, parse_pages


class ParsePagesTests(unittest.TestCase):
    def test_ranges_and_order(self):
        self.assertEqual(parse_pages("3,1-2", 4), (3, 1, 2))

    def test_rejects_duplicates(self):
        with self.assertRaises(LayoutError):
            parse_pages("1,1", 3)


class PdfIntegrationTests(unittest.TestCase):
    def test_two_blank_pages_keep_selectable_text(self):
        font = os.getenv("TRACING_TEST_FONT")
        if not font or not Path(font).is_file():
            self.skipTest("Set TRACING_TEST_FONT to a Chinese TTF/OTF to run PDF integration test")
        with tempfile.TemporaryDirectory() as folder:
            output = Path(folder) / "two-pages.pdf"
            result = generate_pdf(
                "第一页。\n\\f\n第二页。",
                output,
                LayoutConfig(font_path=Path(font), blank_pages=2),
            )
            with pymupdf.open(output) as doc:
                self.assertEqual(len(doc), 2)
                self.assertIn("第一页。", doc[0].get_text())
                self.assertIn("第二页。", doc[1].get_text())
            self.assertEqual(result.pages, 2)

    def test_selectable_text_and_template_page_selection(self):
        font = os.getenv("TRACING_TEST_FONT")
        if not font or not Path(font).is_file():
            self.skipTest("Set TRACING_TEST_FONT to a Chinese TTF/OTF to run PDF integration test")
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            template = root / "template.pdf"
            with pymupdf.open() as doc:
                doc.new_page(width=595.28, height=841.89)
                doc.new_page(width=595.28, height=841.89)
                doc.save(template)
            output = root / "result.pdf"
            text = "我志愿加入中国共产主义青年团。"
            result = generate_pdf(
                text,
                output,
                LayoutConfig(font_path=Path(font), template_pdf=template, template_pages=(2,)),
            )
            with pymupdf.open(output) as doc:
                self.assertEqual(len(doc), 1)
                self.assertEqual("".join(doc[0].get_text().split()), text)
                self.assertTrue(any(kind == "ttf" for _, kind, *_ in doc[0].get_fonts()))
            self.assertEqual(result.pages, 1)


if __name__ == "__main__":
    unittest.main()

"""Command-line entry point using the same PDF engine as the GUI."""

from __future__ import annotations

import argparse
from pathlib import Path

import pymupdf

from tracing import LayoutConfig, LayoutError, generate_pdf, parse_pages


def main() -> None:
    parser = argparse.ArgumentParser(description="生成文字可选择的手写拓印 PDF")
    parser.add_argument("--text-file", type=Path, required=True, help="UTF-8 正文文件")
    parser.add_argument("--font", type=Path, required=True, help="TTF/OTF 字体")
    parser.add_argument("--fallback-font", type=Path, help="补足主字体缺字的字体")
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--template", type=Path, help="可选的 PDF 模板")
    parser.add_argument("--template-pages", default="", help="模板页码，如 1,3-4；空白表示全部")
    parser.add_argument("--blank-pages", type=int, default=2)
    parser.add_argument("--size", type=float, default=19.0)
    parser.add_argument("--line-spacing", type=float, default=23.5)
    parser.add_argument("--char-spacing", type=float, default=-1.0)
    parser.add_argument("--left-mm", type=float, default=30.0)
    parser.add_argument("--top-mm", type=float, default=39.0)
    parser.add_argument("--right-mm", type=float, default=30.0)
    parser.add_argument("--bottom-mm", type=float, default=29.0)
    parser.add_argument("--indent-chars", type=float, default=2.0)
    parser.add_argument("--title", default="")
    parser.add_argument("--no-guides", action="store_true")
    parser.add_argument("--no-border", action="store_true")
    args = parser.parse_args()

    try:
        selected = None
        if args.template:
            with pymupdf.open(args.template) as doc:
                selected = parse_pages(args.template_pages, len(doc))
        config = LayoutConfig(
            font_path=args.font,
            fallback_font_path=args.fallback_font,
            template_pdf=args.template,
            template_pages=selected,
            blank_pages=args.blank_pages,
            font_size=args.size,
            line_spacing=args.line_spacing,
            char_spacing=args.char_spacing,
            left_mm=args.left_mm,
            top_mm=args.top_mm,
            right_mm=args.right_mm,
            bottom_mm=args.bottom_mm,
            first_line_indent_chars=args.indent_chars,
            title=args.title,
            blue_guides=not args.no_guides,
            draw_border=not args.no_border,
        )
        text = args.text_file.read_text(encoding="utf-8")
        result = generate_pdf(text, args.output, config)
    except (LayoutError, OSError, pymupdf.FileDataError) as exc:
        parser.exit(2, f"生成失败：{exc}\n")
    print(f"已生成 {args.output}；{result.pages} 页，{result.characters} 字，行数 {result.lines}")
    if result.fallback_characters:
        print("备用字体补足：" + "".join(result.fallback_characters))


if __name__ == "__main__":
    main()

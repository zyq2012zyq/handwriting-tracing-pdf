"""Create selectable-text handwriting tracing PDFs."""

from __future__ import annotations

from dataclasses import dataclass
from math import floor
from pathlib import Path

import pymupdf

MM_TO_PT = 72 / 25.4
A4 = (210 * MM_TO_PT, 297 * MM_TO_PT)
NO_LINE_START = set("，。；：！？、）】》」』.,;:!?)]}")


class LayoutError(ValueError):
    """The text, font, or selected pages cannot produce a valid PDF."""


@dataclass(frozen=True)
class LayoutConfig:
    font_path: Path
    fallback_font_path: Path | None = None
    template_pdf: Path | None = None
    template_pages: tuple[int, ...] | None = None  # One-based pages.
    blank_pages: int = 2
    font_size: float = 19.0
    line_spacing: float = 23.5
    char_spacing: float = -1.0
    left_mm: float = 30.0
    top_mm: float = 39.0
    right_mm: float = 30.0
    bottom_mm: float = 29.0
    first_line_indent_chars: float = 2.0
    title: str = ""
    blue_guides: bool = True
    draw_border: bool = True


@dataclass(frozen=True)
class RenderResult:
    pages: int
    characters: int
    lines: tuple[int, ...]
    fallback_characters: tuple[str, ...]


def parse_pages(spec: str, maximum: int) -> tuple[int, ...]:
    """Parse one-based page selections such as 1,3-5 without duplicates."""
    if maximum < 1:
        raise LayoutError("模板 PDF 没有页面。")
    if not spec.strip():
        return tuple(range(1, maximum + 1))
    pages: list[int] = []
    for part in spec.split(","):
        part = part.strip()
        try:
            if "-" in part:
                start, end = map(int, part.split("-", 1))
                if end < start:
                    raise ValueError
                candidates = range(start, end + 1)
            else:
                candidates = (int(part),)
            for page in candidates:
                if not 1 <= page <= maximum or page in pages:
                    raise ValueError
                pages.append(page)
        except ValueError as exc:
            raise LayoutError(f"页码无效：{part!r}。可用范围是 1–{maximum}，不能重复。") from exc
    return tuple(pages)


def _font_for(char: str, primary: pymupdf.Font, fallback: pymupdf.Font | None) -> str:
    if primary.has_glyph(ord(char), fallback=0):
        return "MainFont"
    if fallback is not None and fallback.has_glyph(ord(char), fallback=0):
        return "FallbackFont"
    raise LayoutError(f"所选字体缺少字符 {char!r}（U+{ord(char):04X}）。请选择包含该字的备用字体。")


def _advance(char: str, face: str, primary: pymupdf.Font, fallback: pymupdf.Font | None, size: float, gap: float) -> float:
    font = primary if face == "MainFont" else fallback
    assert font is not None
    return font.text_length(char, fontsize=size) + gap


def _wrap_paragraph(
    paragraph: str,
    width: float,
    indent: float,
    primary: pymupdf.Font,
    fallback: pymupdf.Font | None,
    size: float,
    gap: float,
) -> list[str]:
    if not paragraph:
        return [""]
    rows: list[str] = []
    line = ""
    used = 0.0
    for char in paragraph:
        face = _font_for(char, primary, fallback)
        advance = _advance(char, face, primary, fallback, size, gap)
        available = width - (indent if not rows else 0)
        if line and used + advance - gap > available:
            if char in NO_LINE_START and len(line) > 1:
                carry = line[-1]
                rows.append(line[:-1])
                line = carry + char
                carry_face = _font_for(carry, primary, fallback)
                used = _advance(carry, carry_face, primary, fallback, size, gap) + advance
            else:
                rows.append(line)
                line = char
                used = advance
        else:
            line += char
            used += advance
    if line:
        rows.append(line)
    return rows


def _draw_line(
    page: pymupdf.Page,
    text: str,
    x: float,
    baseline: float,
    primary: pymupdf.Font,
    fallback: pymupdf.Font | None,
    size: float,
    gap: float,
) -> set[str]:
    fallback_chars: set[str] = set()
    for char in text:
        face = _font_for(char, primary, fallback)
        if face == "FallbackFont":
            fallback_chars.add(char)
        page.insert_text((x, baseline), char, fontname=face, fontsize=size, color=(0.06, 0.06, 0.06))
        x += _advance(char, face, primary, fallback, size, gap)
    return fallback_chars


def _validate(config: LayoutConfig, text: str) -> None:
    if not config.font_path.is_file():
        raise LayoutError("请选择一个存在的 TTF 或 OTF 字体文件。")
    if config.fallback_font_path and not config.fallback_font_path.is_file():
        raise LayoutError("备用字体文件不存在。")
    if config.template_pdf and not config.template_pdf.is_file():
        raise LayoutError("模板 PDF 文件不存在。")
    if not text.strip():
        raise LayoutError("请输入正文。")
    if not 1 <= config.blank_pages <= 100:
        raise LayoutError("空白 A4 页数须为 1–100。")
    if not 7 <= config.font_size <= 48:
        raise LayoutError("字号须为 7–48 pt。")
    if config.line_spacing < config.font_size * 0.8:
        raise LayoutError("行距过小，文字可能重叠。")
    if not -config.font_size * 0.2 <= config.char_spacing <= config.font_size:
        raise LayoutError("字距超出安全范围。")
    if min(config.left_mm, config.top_mm, config.right_mm, config.bottom_mm) < 0:
        raise LayoutError("页边距不能为负。")


def generate_pdf(text: str, output: Path, config: LayoutConfig) -> RenderResult:
    """Render text over selected PDF pages or blank A4 pages, retaining text objects."""
    _validate(config, text)
    try:
        primary = pymupdf.Font(fontfile=str(config.font_path))
        fallback = pymupdf.Font(fontfile=str(config.fallback_font_path)) if config.fallback_font_path else None
    except Exception as exc:
        raise LayoutError(f"字体无法读取：{exc}") from exc

    template = pymupdf.open(config.template_pdf) if config.template_pdf else None
    try:
        pages = config.template_pages or tuple(range(1, len(template) + 1)) if template else tuple(range(1, config.blank_pages + 1))
        if template and any(not 1 <= number <= len(template) for number in pages):
            raise LayoutError("所选模板页码超出 PDF 范围。")
        if not pages:
            raise LayoutError("至少选择一页。")
        document = pymupdf.open()
        available: list[pymupdf.Page] = []
        for page_number in pages:
            if template:
                source = template[page_number - 1]
                page = document.new_page(width=source.rect.width, height=source.rect.height)
                page.show_pdf_page(page.rect, template, page_number - 1)
            else:
                page = document.new_page(width=A4[0], height=A4[1])
            page.insert_font(fontname="MainFont", fontfile=str(config.font_path))
            if fallback:
                page.insert_font(fontname="FallbackFont", fontfile=str(config.fallback_font_path))
            available.append(page)

        # Adding pages can invalidate earlier PyMuPDF Page handles.
        available = [document[index] for index in range(len(document))]

        paragraphs = text.replace("\r\n", "\n").replace("\r", "\n").split("\n")
        cursor = 0
        count_lines = [0] * len(available)
        fallbacks: set[str] = set()
        for paragraph in paragraphs:
            if paragraph in ("\f", r"\f"):
                cursor += 1
                if cursor >= len(available):
                    raise LayoutError("手动分页超过所选页数。")
                continue
            if cursor >= len(available):
                raise LayoutError("文字超过所选页数；请增加页面、缩小字号或调整排版区域。")
            page = available[cursor]
            left = config.left_mm * MM_TO_PT
            right = page.rect.width - config.right_mm * MM_TO_PT
            top = config.top_mm * MM_TO_PT
            bottom = page.rect.height - config.bottom_mm * MM_TO_PT
            if right - left < config.font_size * 5 or bottom - top < config.font_size * 3:
                raise LayoutError("排版区域过小，请缩小页边距。")
            indent = config.first_line_indent_chars * config.font_size if paragraph.strip() else 0
            rows = _wrap_paragraph(paragraph, right - left, indent, primary, fallback, config.font_size, config.char_spacing)
            for row_index, row in enumerate(rows):
                while True:
                    if cursor >= len(available):
                        raise LayoutError("文字超过所选页数；请增加页面、缩小字号或调整排版区域。")
                    page = available[cursor]
                    top = config.top_mm * MM_TO_PT
                    bottom = page.rect.height - config.bottom_mm * MM_TO_PT
                    baseline = top + config.font_size + count_lines[cursor] * config.line_spacing
                    if baseline + config.font_size * 0.3 <= bottom:
                        break
                    cursor += 1
                if row:
                    x = config.left_mm * MM_TO_PT + (indent if row_index == 0 else 0)
                    if config.blue_guides:
                        page.draw_line(
                            (config.left_mm * MM_TO_PT, baseline + config.font_size * 0.22),
                            (page.rect.width - config.right_mm * MM_TO_PT, baseline + config.font_size * 0.22),
                            color=(0.54, 0.74, 0.91), width=0.35,
                        )
                    fallbacks.update(_draw_line(page, row, x, baseline, primary, fallback, config.font_size, config.char_spacing))
                count_lines[cursor] += 1

        for page in available:
            if config.draw_border and not template:
                box = pymupdf.Rect(
                    config.left_mm * MM_TO_PT - 7,
                    config.top_mm * MM_TO_PT - 10,
                    page.rect.width - config.right_mm * MM_TO_PT + 7,
                    page.rect.height - config.bottom_mm * MM_TO_PT + 7,
                )
                page.draw_rect(box, color=(0.15, 0.15, 0.15), width=0.55)
            if config.title and not template:
                title_size = min(config.font_size * 1.3, 26)
                title_width = sum(
                    _advance(ch, _font_for(ch, primary, fallback), primary, fallback, title_size, 0)
                    for ch in config.title
                )
                title_x = (page.rect.width - title_width) / 2
                title_y = max(25, config.top_mm * MM_TO_PT - 18)
                _draw_line(page, config.title, title_x, title_y, primary, fallback, title_size, 0)

        output = Path(output)
        output.parent.mkdir(parents=True, exist_ok=True)
        document.save(str(output), garbage=4, deflate=True)
        return RenderResult(len(available), sum(ch not in "\n\r\f" for ch in text), tuple(count_lines), tuple(sorted(fallbacks)))
    finally:
        if template:
            template.close()

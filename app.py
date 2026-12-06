"""Tkinter desktop interface for the tracing PDF generator."""

from __future__ import annotations

import tempfile
import tkinter as tk
from pathlib import Path
from tkinter import filedialog, messagebox, ttk

import pymupdf
from PIL import Image, ImageTk

from tracing import LayoutConfig, LayoutError, generate_pdf, parse_pages


class TracingApp(tk.Tk):
    def __init__(self) -> None:
        super().__init__()
        self.title("手写拓印 PDF 制作器")
        screen_w, screen_h = self.winfo_screenwidth(), self.winfo_screenheight()
        width, height = min(1360, screen_w - 80), min(780, screen_h - 90)
        self.geometry(f"{width}x{height}+{max(0, (screen_w-width)//2)}+{max(0, (screen_h-height)//2)}")
        self.minsize(min(1050, screen_w), min(680, screen_h))
        self.preview_doc: pymupdf.Document | None = None
        self.preview_image: ImageTk.PhotoImage | None = None
        self.preview_page = 0
        self.preview_path: Path | None = None
        self.temp_dir = tempfile.TemporaryDirectory(prefix="tracing-pdf-")
        self.protocol("WM_DELETE_WINDOW", self._close)

        self.template = tk.StringVar()
        self.pages = tk.StringVar(value="1-2")
        self.blank_pages = tk.StringVar(value="2")
        self.font = tk.StringVar()
        self.fallback = tk.StringVar()
        self.title_text = tk.StringVar()
        self.size = tk.StringVar(value="19")
        self.leading = tk.StringVar(value="23.5")
        self.gap = tk.StringVar(value="-1")
        self.left = tk.StringVar(value="30")
        self.top = tk.StringVar(value="39")
        self.right = tk.StringVar(value="30")
        self.bottom = tk.StringVar(value="29")
        self.indent = tk.StringVar(value="2")
        self.guides = tk.BooleanVar(value=True)
        self.border = tk.BooleanVar(value=True)
        self.status = tk.StringVar(value="选择字体，输入正文，然后预览。")
        self._build_ui()

    def _build_ui(self) -> None:
        outer = ttk.PanedWindow(self, orient=tk.HORIZONTAL)
        outer.pack(fill=tk.BOTH, expand=True, padx=10, pady=10)
        controls = ttk.Frame(outer, padding=8)
        preview = ttk.Frame(outer, padding=8)
        outer.add(controls, weight=1)
        outer.add(preview, weight=2)

        form = ttk.LabelFrame(controls, text="页面和字体", padding=10)
        form.pack(fill=tk.X)
        form.columnconfigure(1, weight=1)
        self._file_row(form, 0, "模板 PDF（可选）", self.template, self._choose_template, "选择 PDF")
        ttk.Label(form, text="模板页码").grid(row=1, column=0, sticky="w", pady=4)
        ttk.Entry(form, textvariable=self.pages).grid(row=1, column=1, sticky="ew", pady=4)
        ttk.Label(form, text="如 1,3-4；未选模板时使用下方页数", foreground="#666").grid(row=2, column=1, sticky="w")
        ttk.Label(form, text="空白 A4 页数").grid(row=3, column=0, sticky="w", pady=4)
        ttk.Spinbox(form, from_=1, to=100, textvariable=self.blank_pages, width=8).grid(row=3, column=1, sticky="w", pady=4)
        self._file_row(form, 4, "主字体 TTF/OTF", self.font, self._choose_font, "选择字体")
        self._file_row(form, 5, "备用字体（可选）", self.fallback, self._choose_fallback, "选择字体")
        ttk.Label(form, text="空白页标题").grid(row=6, column=0, sticky="w", pady=4)
        ttk.Entry(form, textvariable=self.title_text).grid(row=6, column=1, sticky="ew", pady=4)

        layout = ttk.LabelFrame(controls, text="排版", padding=10)
        layout.pack(fill=tk.X, pady=(10, 0))
        fields = [
            ("字号 pt", self.size, "行距 pt", self.leading),
            ("字距 pt", self.gap, "首行缩进（字）", self.indent),
            ("左边距 mm", self.left, "右边距 mm", self.right),
            ("上边距 mm", self.top, "下边距 mm", self.bottom),
        ]
        for row, (a, av, b, bv) in enumerate(fields):
            ttk.Label(layout, text=a).grid(row=row, column=0, sticky="w", padx=(0, 5), pady=4)
            ttk.Entry(layout, textvariable=av, width=8).grid(row=row, column=1, sticky="w", pady=4)
            ttk.Label(layout, text=b).grid(row=row, column=2, sticky="w", padx=(10, 5), pady=4)
            ttk.Entry(layout, textvariable=bv, width=8).grid(row=row, column=3, sticky="w", pady=4)
        ttk.Checkbutton(layout, text="浅蓝对齐线", variable=self.guides).grid(row=4, column=0, columnspan=2, sticky="w", pady=4)
        ttk.Checkbutton(layout, text="空白页外框", variable=self.border).grid(row=4, column=2, columnspan=2, sticky="w", pady=4)

        text_frame = ttk.LabelFrame(controls, text="正文（自动流入所选页面；单独一行输入换页符 \\f 可手动换页）", padding=8)
        text_frame.pack(fill=tk.BOTH, expand=True, pady=(10, 0))
        self.body = tk.Text(text_frame, wrap="word", undo=True, font=("Microsoft YaHei UI", 11), height=14)
        scrollbar = ttk.Scrollbar(text_frame, command=self.body.yview)
        self.body.configure(yscrollcommand=scrollbar.set)
        self.body.pack(side=tk.LEFT, fill=tk.BOTH, expand=True)
        scrollbar.pack(side=tk.RIGHT, fill=tk.Y)

        actions = ttk.Frame(controls)
        actions.pack(fill=tk.X, pady=(10, 0))
        ttk.Button(actions, text="预览", command=self._preview).pack(side=tk.LEFT)
        ttk.Button(actions, text="导出 PDF", command=self._export).pack(side=tk.LEFT, padx=(8, 0))
        ttk.Label(controls, textvariable=self.status, wraplength=520).pack(fill=tk.X, pady=(8, 0))

        nav = ttk.Frame(preview)
        nav.pack(fill=tk.X)
        ttk.Button(nav, text="上一页", command=lambda: self._move(-1)).pack(side=tk.LEFT)
        ttk.Button(nav, text="下一页", command=lambda: self._move(1)).pack(side=tk.LEFT, padx=(8, 0))
        self.page_label = ttk.Label(nav, text="暂无预览")
        self.page_label.pack(side=tk.LEFT, padx=(14, 0))
        self.preview_label = ttk.Label(preview, text="预览会显示在这里", anchor=tk.CENTER)
        self.preview_label.pack(fill=tk.BOTH, expand=True, pady=(10, 0))

    @staticmethod
    def _file_row(parent: ttk.Frame, row: int, label: str, variable: tk.StringVar, command, button: str) -> None:
        ttk.Label(parent, text=label).grid(row=row, column=0, sticky="w", pady=4)
        ttk.Entry(parent, textvariable=variable).grid(row=row, column=1, sticky="ew", pady=4)
        ttk.Button(parent, text=button, command=command).grid(row=row, column=2, padx=(5, 0), pady=4)

    def _choose_template(self) -> None:
        path = filedialog.askopenfilename(filetypes=[("PDF", "*.pdf")])
        if path:
            try:
                with pymupdf.open(path) as doc:
                    self.pages.set(f"1-{len(doc)}" if len(doc) > 1 else "1")
            except Exception as exc:
                messagebox.showerror("模板无法打开", str(exc))
                return
            self.template.set(path)

    def _choose_font(self) -> None:
        path = filedialog.askopenfilename(filetypes=[("字体", "*.ttf *.otf"), ("所有文件", "*.*")])
        if path:
            self.font.set(path)

    def _choose_fallback(self) -> None:
        path = filedialog.askopenfilename(filetypes=[("字体", "*.ttf *.otf"), ("所有文件", "*.*")])
        if path:
            self.fallback.set(path)

    def _config(self) -> LayoutConfig:
        try:
            template = Path(self.template.get()) if self.template.get().strip() else None
            selected = None
            if template:
                with pymupdf.open(template) as doc:
                    selected = parse_pages(self.pages.get(), len(doc))
            return LayoutConfig(
                font_path=Path(self.font.get()),
                fallback_font_path=Path(self.fallback.get()) if self.fallback.get().strip() else None,
                template_pdf=template,
                template_pages=selected,
                blank_pages=int(self.blank_pages.get()),
                font_size=float(self.size.get()),
                line_spacing=float(self.leading.get()),
                char_spacing=float(self.gap.get()),
                left_mm=float(self.left.get()),
                top_mm=float(self.top.get()),
                right_mm=float(self.right.get()),
                bottom_mm=float(self.bottom.get()),
                first_line_indent_chars=float(self.indent.get()),
                title=self.title_text.get().strip(),
                blue_guides=self.guides.get(),
                draw_border=self.border.get(),
            )
        except (ValueError, OSError, pymupdf.FileDataError) as exc:
            raise LayoutError(f"请检查页码和排版数值：{exc}") from exc

    def _generate(self, path: Path) -> None:
        text = self.body.get("1.0", "end-1c")
        if self.preview_doc and self.preview_path == path:
            self.preview_doc.close()
            self.preview_doc = None
        result = generate_pdf(text, path, self._config())
        extra = f"；备用字体补足：{''.join(result.fallback_characters)}" if result.fallback_characters else ""
        self.status.set(f"已生成 {result.pages} 页，{result.characters} 个字符；每页行数：{', '.join(map(str, result.lines))}{extra}")
        self._show_pdf(path)

    def _preview(self) -> None:
        try:
            self._generate(Path(self.temp_dir.name) / "preview.pdf")
        except Exception as exc:
            messagebox.showerror("预览失败", str(exc))

    def _export(self) -> None:
        destination = filedialog.asksaveasfilename(defaultextension=".pdf", filetypes=[("PDF", "*.pdf")], initialfile="手写拓印.pdf")
        if not destination:
            return
        try:
            self._generate(Path(destination))
            messagebox.showinfo("导出完成", f"已保存到：\n{destination}")
        except Exception as exc:
            messagebox.showerror("导出失败", str(exc))

    def _show_pdf(self, path: Path) -> None:
        if self.preview_doc:
            self.preview_doc.close()
        self.preview_doc = pymupdf.open(path)
        self.preview_page = 0
        self.preview_path = path
        self._render_page()

    def _move(self, step: int) -> None:
        if self.preview_doc:
            self.preview_page = min(max(self.preview_page + step, 0), len(self.preview_doc) - 1)
            self._render_page()

    def _render_page(self) -> None:
        if not self.preview_doc:
            return
        page = self.preview_doc[self.preview_page]
        pix = page.get_pixmap(matrix=pymupdf.Matrix(1.6, 1.6), alpha=False)
        picture = Image.frombytes("RGB", (pix.width, pix.height), pix.samples)
        picture.thumbnail((800, 790), Image.Resampling.LANCZOS)
        self.preview_image = ImageTk.PhotoImage(picture)
        self.preview_label.configure(image=self.preview_image, text="")
        self.page_label.configure(text=f"第 {self.preview_page + 1} / {len(self.preview_doc)} 页")

    def _close(self) -> None:
        if self.preview_doc:
            self.preview_doc.close()
        self.temp_dir.cleanup()
        self.destroy()


if __name__ == "__main__":
    TracingApp().mainloop()

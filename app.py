"""A small desktop app for printable, selectable-text tracing PDFs."""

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
        self.title("手写拓印 · PDF 制作器")
        screen_w, screen_h = self.winfo_screenwidth(), self.winfo_screenheight()
        width, height = min(1280, screen_w - 60), min(800, screen_h - 70)
        self.geometry(f"{width}x{height}+{max(0, (screen_w-width)//2)}+{max(0, (screen_h-height)//2)}")
        self.minsize(min(960, screen_w), min(650, screen_h))
        self.configure(background="#f4f6f8")
        self._style()

        self.preview_doc: pymupdf.Document | None = None
        self.preview_image: ImageTk.PhotoImage | None = None
        self.preview_page = 0
        self.preview_path: Path | None = None
        self.temp_dir = tempfile.TemporaryDirectory(prefix="tracing-pdf-")
        self.protocol("WM_DELETE_WINDOW", self._close)

        self.mode = tk.StringVar(value="blank")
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
        self.more_open = tk.BooleanVar(value=False)
        self.status = tk.StringVar(value="选择字体并输入正文，然后点击预览。")
        self._build_ui()
        self._update_mode()

    def _style(self) -> None:
        style = ttk.Style(self)
        if "clam" in style.theme_names():
            style.theme_use("clam")
        style.configure("TFrame", background="#ffffff")
        style.configure("TLabel", background="#ffffff", foreground="#17212b", font=("Microsoft YaHei UI", 10))
        style.configure("TButton", font=("Microsoft YaHei UI", 10), padding=(10, 6))
        style.configure("TEntry", padding=5)
        style.configure("TRadiobutton", background="#ffffff", font=("Microsoft YaHei UI", 10))
        style.configure("TCheckbutton", background="#ffffff", font=("Microsoft YaHei UI", 10))
        style.configure("TSpinbox", padding=4)
        style.configure("Accent.TButton", background="#2467af", foreground="#ffffff", padding=(14, 7))
        style.map("Accent.TButton", background=[("active", "#19548f")], foreground=[("active", "#ffffff")])
        style.configure("Section.TLabel", font=("Microsoft YaHei UI", 11, "bold"))
        style.configure("Muted.TLabel", foreground="#657381", font=("Microsoft YaHei UI", 9))

    def _build_ui(self) -> None:
        header = tk.Frame(self, background="#f4f6f8")
        header.pack(fill=tk.X, padx=22, pady=(16, 10))
        tk.Label(header, text="手写拓印", font=("Microsoft YaHei UI", 19, "bold"),
                 background="#f4f6f8", foreground="#17212b").pack(anchor="w")
        tk.Label(header, text="选页面 · 选字体 · 输入文字 · 导出可复制的 PDF",
                 font=("Microsoft YaHei UI", 10), background="#f4f6f8",
                 foreground="#657381").pack(anchor="w", pady=(2, 0))

        main = tk.Frame(self, background="#f4f6f8")
        main.pack(fill=tk.BOTH, expand=True, padx=18, pady=(0, 10))
        main.grid_columnconfigure(0, weight=0, minsize=500)
        main.grid_columnconfigure(1, weight=1)
        main.grid_rowconfigure(0, weight=1)

        left = ttk.Frame(main, padding=16)
        left.grid(row=0, column=0, sticky="nsew", padx=(0, 9))
        left.grid_columnconfigure(1, weight=1)
        left.grid_rowconfigure(7, weight=1)

        ttk.Label(left, text="页面", style="Section.TLabel").grid(row=0, column=0, columnspan=3, sticky="w")
        mode_row = ttk.Frame(left)
        mode_row.grid(row=1, column=0, columnspan=3, sticky="ew", pady=(7, 4))
        ttk.Radiobutton(mode_row, text="空白 A4", value="blank", variable=self.mode,
                        command=self._update_mode).pack(side=tk.LEFT)
        ttk.Radiobutton(mode_row, text="使用 PDF 模板", value="template", variable=self.mode,
                        command=self._update_mode).pack(side=tk.LEFT, padx=(20, 0))

        self.blank_row = ttk.Frame(left)
        self.blank_row.grid(row=2, column=0, columnspan=3, sticky="ew", pady=(0, 9))
        ttk.Label(self.blank_row, text="页数").pack(side=tk.LEFT)
        ttk.Spinbox(self.blank_row, from_=1, to=100, textvariable=self.blank_pages, width=6).pack(side=tk.LEFT, padx=(9, 0))

        self.template_row = ttk.Frame(left)
        self.template_row.grid(row=2, column=0, columnspan=3, sticky="ew", pady=(0, 9))
        self.template_row.grid_columnconfigure(0, weight=1)
        ttk.Entry(self.template_row, textvariable=self.template).grid(row=0, column=0, sticky="ew")
        ttk.Button(self.template_row, text="选 PDF", command=self._choose_template).grid(row=0, column=1, padx=(6, 0))
        ttk.Label(self.template_row, text="页码").grid(row=1, column=0, sticky="w", pady=(7, 0))
        self.pages_entry = ttk.Entry(self.template_row, textvariable=self.pages, width=14)
        self.pages_entry.grid(row=1, column=0, sticky="e", pady=(7, 0))
        ttk.Label(self.template_row, text="如 1-2 或 1,3").grid(row=1, column=1, sticky="w", padx=(6, 0), pady=(7, 0))

        ttk.Label(left, text="字体", style="Section.TLabel").grid(row=3, column=0, columnspan=3, sticky="w", pady=(1, 7))
        ttk.Entry(left, textvariable=self.font).grid(row=4, column=0, columnspan=2, sticky="ew")
        ttk.Button(left, text="选字体", command=self._choose_font).grid(row=4, column=2, padx=(6, 0))

        sizes = ttk.Frame(left)
        sizes.grid(row=5, column=0, columnspan=3, sticky="ew", pady=(13, 11))
        for label, variable in (("字号 pt", self.size), ("行距 pt", self.leading), ("字距 pt", self.gap)):
            ttk.Label(sizes, text=label).pack(side=tk.LEFT)
            ttk.Entry(sizes, textvariable=variable, width=6).pack(side=tk.LEFT, padx=(5, 14))

        text_heading = ttk.Frame(left)
        text_heading.grid(row=6, column=0, columnspan=3, sticky="ew", pady=(0, 6))
        ttk.Label(text_heading, text="正文", style="Section.TLabel").pack(side=tk.LEFT)
        ttk.Label(text_heading, text="自动分页；单独一行输入 \\f 可换页", style="Muted.TLabel").pack(side=tk.RIGHT)

        text_frame = ttk.Frame(left)
        text_frame.grid(row=7, column=0, columnspan=3, sticky="nsew")
        self.body = tk.Text(text_frame, wrap="word", undo=True, font=("Microsoft YaHei UI", 11),
                            relief=tk.SOLID, borderwidth=1, padx=10, pady=9,
                            background="#ffffff", foreground="#17212b", insertbackground="#17212b")
        scrollbar = ttk.Scrollbar(text_frame, command=self.body.yview)
        self.body.configure(yscrollcommand=scrollbar.set)
        self.body.pack(side=tk.LEFT, fill=tk.BOTH, expand=True)
        scrollbar.pack(side=tk.RIGHT, fill=tk.Y)

        self.more_button = ttk.Button(left, text="更多设置 ▸", command=self._toggle_more)
        self.more_button.grid(row=8, column=0, columnspan=3, sticky="w", pady=(10, 0))
        self.more = ttk.Frame(left)
        self.more.grid(row=9, column=0, columnspan=3, sticky="ew", pady=(6, 0))
        self.more.grid_columnconfigure(1, weight=1)
        self._more_fields()

        actions = ttk.Frame(left)
        actions.grid(row=10, column=0, columnspan=3, sticky="ew", pady=(12, 0))
        ttk.Button(actions, text="预览", command=self._preview).pack(side=tk.LEFT)
        ttk.Button(actions, text="导出 PDF", style="Accent.TButton", command=self._export).pack(side=tk.RIGHT)
        ttk.Label(left, textvariable=self.status, style="Muted.TLabel", wraplength=460).grid(
            row=11, column=0, columnspan=3, sticky="w", pady=(9, 0))
        self.more.grid_remove()

        right = ttk.Frame(main, padding=14)
        right.grid(row=0, column=1, sticky="nsew", padx=(9, 0))
        right.grid_columnconfigure(0, weight=1)
        right.grid_rowconfigure(1, weight=1)
        nav = ttk.Frame(right)
        nav.grid(row=0, column=0, sticky="ew")
        ttk.Label(nav, text="预览", style="Section.TLabel").pack(side=tk.LEFT)
        ttk.Button(nav, text="下一页 ›", command=lambda: self._move(1)).pack(side=tk.RIGHT)
        self.page_label = ttk.Label(nav, text="暂无预览", style="Muted.TLabel")
        self.page_label.pack(side=tk.RIGHT, padx=12)
        ttk.Button(nav, text="‹ 上一页", command=lambda: self._move(-1)).pack(side=tk.RIGHT)
        self.preview_area = tk.Frame(right, background="#e8edf2")
        self.preview_area.grid(row=1, column=0, sticky="nsew", pady=(10, 0))
        self.preview_label = tk.Label(self.preview_area, text="预览会显示在这里", background="#e8edf2",
                                      foreground="#657381", font=("Microsoft YaHei UI", 11))
        self.preview_label.pack(fill=tk.BOTH, expand=True, padx=12, pady=12)
        self.preview_area.bind("<Configure>", self._on_preview_resize)
        self._resize_job: str | None = None

    def _more_fields(self) -> None:
        ttk.Label(self.more, text="备用字体").grid(row=0, column=0, sticky="w", pady=3)
        ttk.Entry(self.more, textvariable=self.fallback).grid(row=0, column=1, sticky="ew", pady=3)
        ttk.Button(self.more, text="选择", command=self._choose_fallback).grid(row=0, column=2, padx=(6, 0), pady=3)
        ttk.Label(self.more, text="空白页标题").grid(row=1, column=0, sticky="w", pady=3)
        ttk.Entry(self.more, textvariable=self.title_text).grid(row=1, column=1, columnspan=2, sticky="ew", pady=3)
        margins = ttk.Frame(self.more)
        margins.grid(row=2, column=0, columnspan=3, sticky="w", pady=(5, 0))
        for label, variable in (("左", self.left), ("上", self.top), ("右", self.right), ("下", self.bottom)):
            ttk.Label(margins, text=label).pack(side=tk.LEFT)
            ttk.Entry(margins, textvariable=variable, width=5).pack(side=tk.LEFT, padx=(3, 10))
        ttk.Label(margins, text="mm", style="Muted.TLabel").pack(side=tk.LEFT)
        options = ttk.Frame(self.more)
        options.grid(row=3, column=0, columnspan=3, sticky="w", pady=(6, 0))
        ttk.Checkbutton(options, text="浅蓝参考线", variable=self.guides).pack(side=tk.LEFT)
        ttk.Checkbutton(options, text="空白页外框", variable=self.border).pack(side=tk.LEFT, padx=(12, 0))
        ttk.Label(options, text="首行缩进").pack(side=tk.LEFT, padx=(12, 0))
        ttk.Entry(options, textvariable=self.indent, width=5).pack(side=tk.LEFT, padx=(4, 0))

    def _toggle_more(self) -> None:
        self.more_open.set(not self.more_open.get())
        if self.more_open.get():
            self.more.grid()
            self.more_button.configure(text="更多设置 ▾")
        else:
            self.more.grid_remove()
            self.more_button.configure(text="更多设置 ▸")

    def _update_mode(self) -> None:
        if self.mode.get() == "template":
            self.blank_row.grid_remove()
            self.template_row.grid()
        else:
            self.template_row.grid_remove()
            self.blank_row.grid()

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
            self.mode.set("template")
            self._update_mode()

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
            template = Path(self.template.get()) if self.mode.get() == "template" and self.template.get().strip() else None
            if self.mode.get() == "template" and template is None:
                raise LayoutError("请先选择模板 PDF，或切换到空白 A4。")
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
        self.status.set(f"已生成 {result.pages} 页 · {result.characters} 字 · 每页行数 {', '.join(map(str, result.lines))}{extra}")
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

    def _on_preview_resize(self, _event: tk.Event) -> None:
        if self.preview_doc:
            if self._resize_job:
                self.after_cancel(self._resize_job)
            self._resize_job = self.after(150, self._render_page)

    def _render_page(self) -> None:
        self._resize_job = None
        if not self.preview_doc:
            return
        page = self.preview_doc[self.preview_page]
        pix = page.get_pixmap(matrix=pymupdf.Matrix(1.6, 1.6), alpha=False)
        picture = Image.frombytes("RGB", (pix.width, pix.height), pix.samples)
        width = max(200, self.preview_area.winfo_width() - 30)
        height = max(200, self.preview_area.winfo_height() - 30)
        picture.thumbnail((width, height), Image.Resampling.LANCZOS)
        self.preview_image = ImageTk.PhotoImage(picture)
        self.preview_label.configure(image=self.preview_image, text="")
        self.page_label.configure(text=f"第 {self.preview_page + 1} / {len(self.preview_doc)} 页")

    def _close(self) -> None:
        if self._resize_job:
            self.after_cancel(self._resize_job)
        if self.preview_doc:
            self.preview_doc.close()
        self.temp_dir.cleanup()
        self.destroy()


if __name__ == "__main__":
    TracingApp().mainloop()

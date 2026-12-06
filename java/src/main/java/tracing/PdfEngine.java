package tracing;

import java.awt.Color;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;

public final class PdfEngine {
    private static final float MM = 72f / 25.4f;
    private static final Set<Integer> NO_LINE_START = "，。；：！？、）】》」』.,;:!?)]}".codePoints()
            .collect(LinkedHashSet::new, Set::add, Set::addAll);

    private PdfEngine() { }

    public record Options(Path font, Path fallback, Path template, String pageSpec, int blankPages,
                          float fontSize, float lineSpacing, float charSpacing,
                          float leftMm, float topMm, float rightMm, float bottomMm,
                          float indentChars, String title, boolean guides, boolean border) { }

    public record Result(int pageCount, int characters, List<Integer> lines,
                         Set<String> fallbackCharacters) { }

    private record Row(String text, float x, float baseline) { }

    public static List<Integer> parsePages(String spec, int maximum) {
        if (maximum < 1) throw new IllegalArgumentException("模板 PDF 没有页面。");
        if (spec == null || spec.isBlank()) {
            List<Integer> all = new ArrayList<>();
            for (int i = 1; i <= maximum; i++) all.add(i);
            return all;
        }
        List<Integer> pages = new ArrayList<>();
        for (String raw : spec.split(",", -1)) {
            String part = raw.trim();
            try {
                if (part.contains("-")) {
                    String[] bounds = part.split("-", -1);
                    if (bounds.length != 2) throw new NumberFormatException();
                    int first = Integer.parseInt(bounds[0].trim());
                    int last = Integer.parseInt(bounds[1].trim());
                    if (last < first) throw new NumberFormatException();
                    for (int page = first; page <= last; page++) addPage(pages, page, maximum);
                } else {
                    addPage(pages, Integer.parseInt(part), maximum);
                }
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("页码无效：" + part + "。可用范围 1–" + maximum + "，不能重复。");
            }
        }
        return pages;
    }

    private static void addPage(List<Integer> pages, int number, int maximum) {
        if (number < 1 || number > maximum || pages.contains(number)) throw new NumberFormatException();
        pages.add(number);
    }

    public static Result generate(String text, Path output, Options options) throws IOException {
        validate(text, options);
        if (options.template() != null && output.toAbsolutePath().normalize()
                .equals(options.template().toAbsolutePath().normalize())) {
            throw new IllegalArgumentException("导出位置不能是原模板 PDF；请选择其他文件名。");
        }
        try (PDDocument document = new PDDocument()) {
            if (options.template() != null) {
                try (PDDocument template = Loader.loadPDF(options.template().toFile())) {
                    for (int number : parsePages(options.pageSpec(), template.getNumberOfPages())) {
                        PDPage source = template.getPage(number - 1);
                        if (source.getRotation() != 0) {
                            throw new IllegalArgumentException("暂不支持旋转的模板页；请先将页面转为正向。");
                        }
                        document.importPage(source);
                    }
                }
            } else {
                for (int i = 0; i < options.blankPages(); i++) document.addPage(new PDPage(PDRectangle.A4));
            }
            if (document.getNumberOfPages() == 0) throw new IllegalArgumentException("至少选择一页。");
            PDRectangle first = document.getPage(0).getMediaBox();
            for (PDPage page : document.getPages()) {
                PDRectangle box = page.getMediaBox();
                if (Math.abs(box.getWidth() - first.getWidth()) > .1f
                        || Math.abs(box.getHeight() - first.getHeight()) > .1f) {
                    throw new IllegalArgumentException("所选模板页尺寸不同；请分别导出相同尺寸的页面。");
                }
            }
            if (first.getWidth() - (options.leftMm() + options.rightMm()) * MM < options.fontSize() * 5
                    || first.getHeight() - (options.topMm() + options.bottomMm()) * MM < options.fontSize() * 3) {
                throw new IllegalArgumentException("排版区域过小，请缩小页边距或使用更大的页面。");
            }

            PDType0Font primary = PDType0Font.load(document, options.font().toFile());
            PDType0Font fallback = options.fallback() == null ? null
                    : PDType0Font.load(document, options.fallback().toFile());
            List<List<Row>> rowsByPage = new ArrayList<>();
            List<Integer> lines = new ArrayList<>();
            for (int i = 0; i < document.getNumberOfPages(); i++) {
                rowsByPage.add(new ArrayList<>());
                lines.add(0);
            }
            Set<String> fallbackCharacters = new LinkedHashSet<>();
            int currentPage = 0;
            int characters = 0;
            String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
            for (String paragraph : normalized.split("\n", -1)) {
                if (paragraph.equals("\\f") || paragraph.equals("\f")) {
                    currentPage++;
                    if (currentPage >= document.getNumberOfPages()) {
                        throw new IllegalArgumentException("手动分页超过所选页数。");
                    }
                    continue;
                }
                characters += paragraph.codePointCount(0, paragraph.length());
                float width = first.getWidth() - (options.leftMm() + options.rightMm()) * MM;
                float indent = paragraph.isBlank() ? 0 : options.indentChars() * options.fontSize();
                List<String> wrapped = wrap(paragraph, width, indent, primary, fallback, options);
                for (int rowIndex = 0; rowIndex < wrapped.size(); rowIndex++) {
                    while (true) {
                        if (currentPage >= document.getNumberOfPages()) {
                            throw new IllegalArgumentException("文字超过所选页数；请增加页面或调整字号、行距和边距。");
                        }
                        float height = document.getPage(currentPage).getMediaBox().getHeight();
                        float baseline = height - options.topMm() * MM - options.fontSize()
                                - lines.get(currentPage) * options.lineSpacing();
                        if (baseline - options.fontSize() * .3f >= options.bottomMm() * MM) {
                            String row = wrapped.get(rowIndex);
                            if (!row.isEmpty()) {
                                float x = options.leftMm() * MM + (rowIndex == 0 ? indent : 0);
                                rowsByPage.get(currentPage).add(new Row(row, x, baseline));
                            }
                            lines.set(currentPage, lines.get(currentPage) + 1);
                            break;
                        }
                        currentPage++;
                    }
                }
            }

            for (int i = 0; i < document.getNumberOfPages(); i++) {
                PDPage page = document.getPage(i);
                try (PDPageContentStream stream = new PDPageContentStream(document, page,
                        PDPageContentStream.AppendMode.APPEND, true, true)) {
                    if (options.template() == null) {
                        if (options.border()) drawBorder(stream, page, options);
                        if (options.title() != null && !options.title().isBlank()) {
                            float titleSize = Math.min(options.fontSize() * 1.3f, 26f);
                            float titleWidth = textWidth(options.title(), primary, fallback, titleSize, 0);
                            float x = (page.getMediaBox().getWidth() - titleWidth) / 2;
                            float y = page.getMediaBox().getHeight() - Math.max(25f, options.topMm() * MM - 18f);
                            drawText(stream, options.title(), x, y, titleSize, 0,
                                    primary, fallback, fallbackCharacters);
                        }
                    }
                    for (Row row : rowsByPage.get(i)) {
                        if (options.guides()) drawGuide(stream, page, row.baseline(), options);
                        drawText(stream, row.text(), row.x(), row.baseline(), options.fontSize(),
                                options.charSpacing(), primary, fallback, fallbackCharacters);
                    }
                }
            }
            Path parent = output.toAbsolutePath().getParent();
            if (parent != null) Files.createDirectories(parent);
            Path temporary = Files.createTempFile(parent, ".tracing-pdf-", ".tmp");
            try {
                document.save(temporary.toFile());
                ProjectFile.replace(temporary, output.toAbsolutePath());
            } finally {
                Files.deleteIfExists(temporary);
            }
            return new Result(document.getNumberOfPages(), characters, List.copyOf(lines),
                    Set.copyOf(fallbackCharacters));
        }
    }

    private static void validate(String text, Options options) {
        if (text == null || text.isBlank()) throw new IllegalArgumentException("请输入正文。");
        if (options.font() == null || !Files.isRegularFile(options.font())) {
            throw new IllegalArgumentException("请选择存在的 TTF 或 OTF 字体文件。");
        }
        if (options.fallback() != null && !Files.isRegularFile(options.fallback())) {
            throw new IllegalArgumentException("备用字体文件不存在。");
        }
        if (options.template() != null && !Files.isRegularFile(options.template())) {
            throw new IllegalArgumentException("模板 PDF 文件不存在。");
        }
        if (options.blankPages() < 1 || options.blankPages() > 100) {
            throw new IllegalArgumentException("空白 A4 页数须为 1–100。");
        }
        if (options.fontSize() < 7 || options.fontSize() > 48) {
            throw new IllegalArgumentException("字号须为 7–48 pt。");
        }
        if (options.lineSpacing() < options.fontSize() * .8f) {
            throw new IllegalArgumentException("行距过小，文字可能重叠。");
        }
        if (options.charSpacing() < -options.fontSize() * .2f
                || options.charSpacing() > options.fontSize()) {
            throw new IllegalArgumentException("字距超出安全范围。");
        }
        if (Math.min(Math.min(options.leftMm(), options.topMm()),
                Math.min(options.rightMm(), options.bottomMm())) < 0) {
            throw new IllegalArgumentException("页边距不能为负。");
        }
        if (options.leftMm() + options.rightMm() > 180 || options.topMm() + options.bottomMm() > 270) {
            throw new IllegalArgumentException("排版区域过小，请缩小页边距。");
        }
    }

    private static List<String> wrap(String paragraph, float width, float indent,
                                     PDType0Font primary, PDType0Font fallback, Options options) throws IOException {
        if (paragraph.isEmpty()) return List.of("");
        List<String> rows = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        float used = 0;
        for (int codePoint : paragraph.codePoints().toArray()) {
            String character = new String(Character.toChars(codePoint));
            float advance = textWidth(character, primary, fallback, options.fontSize(), 0)
                    + options.charSpacing();
            float available = width - (rows.isEmpty() ? indent : 0);
            if (!line.isEmpty() && used + advance - options.charSpacing() > available) {
                if (NO_LINE_START.contains(codePoint) && line.codePointCount(0, line.length()) > 1) {
                    int last = line.codePointBefore(line.length());
                    String carry = new String(Character.toChars(last));
                    line.delete(line.length() - carry.length(), line.length());
                    rows.add(line.toString());
                    line = new StringBuilder(carry).append(character);
                    used = textWidth(carry, primary, fallback, options.fontSize(), 0)
                            + options.charSpacing() + advance;
                } else {
                    rows.add(line.toString());
                    line = new StringBuilder(character);
                    used = advance;
                }
            } else {
                line.append(character);
                used += advance;
            }
        }
        rows.add(line.toString());
        return rows;
    }

    private static float textWidth(String text, PDType0Font primary, PDType0Font fallback,
                                   float size, float gap) throws IOException {
        float width = 0;
        for (int codePoint : text.codePoints().toArray()) {
            String character = new String(Character.toChars(codePoint));
            PDType0Font face = selectFont(character, primary, fallback);
            width += face.getStringWidth(character) / 1000f * size + gap;
        }
        return width;
    }

    private static PDType0Font selectFont(String character, PDType0Font primary,
                                          PDType0Font fallback) throws IOException {
        try {
            primary.getStringWidth(character);
            return primary;
        } catch (IllegalArgumentException ex) {
            if (fallback != null) {
                try {
                    fallback.getStringWidth(character);
                    return fallback;
                } catch (IllegalArgumentException ignored) { }
            }
            int codePoint = character.codePointAt(0);
            throw new IllegalArgumentException("字体缺少字符 “" + character + "”（U+"
                    + String.format("%04X", codePoint) + "）；请选备用字体。", ex);
        }
    }

    private static void drawText(PDPageContentStream stream, String text, float x, float y,
                                 float size, float gap, PDType0Font primary, PDType0Font fallback,
                                 Set<String> fallbackCharacters) throws IOException {
        stream.setNonStrokingColor(new Color(18, 18, 18));
        for (int codePoint : text.codePoints().toArray()) {
            String character = new String(Character.toChars(codePoint));
            PDType0Font face = selectFont(character, primary, fallback);
            if (face == fallback) fallbackCharacters.add(character);
            stream.beginText();
            stream.setFont(face, size);
            stream.newLineAtOffset(x, y);
            stream.showText(character);
            stream.endText();
            x += face.getStringWidth(character) / 1000f * size + gap;
        }
    }

    private static void drawGuide(PDPageContentStream stream, PDPage page, float baseline,
                                  Options options) throws IOException {
        stream.setStrokingColor(new Color(139, 190, 232));
        stream.setLineWidth(.35f);
        float y = baseline - options.fontSize() * .22f;
        stream.moveTo(options.leftMm() * MM, y);
        stream.lineTo(page.getMediaBox().getWidth() - options.rightMm() * MM, y);
        stream.stroke();
    }

    private static void drawBorder(PDPageContentStream stream, PDPage page,
                                   Options options) throws IOException {
        stream.setStrokingColor(new Color(45, 45, 45));
        stream.setLineWidth(.55f);
        float x = options.leftMm() * MM - 7;
        float y = options.bottomMm() * MM - 7;
        float width = page.getMediaBox().getWidth() - (options.leftMm() + options.rightMm()) * MM + 14;
        float height = page.getMediaBox().getHeight() - (options.topMm() + options.bottomMm()) * MM + 17;
        stream.addRect(x, y, width, height);
        stream.stroke();
    }
}

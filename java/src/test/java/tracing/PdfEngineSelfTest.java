package tracing;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.text.PDFTextStripper;

public final class PdfEngineSelfTest {
    private PdfEngineSelfTest() { }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static PdfEngine.Options options(Path font, Path template, String pages, int blankPages) {
        return new PdfEngine.Options(font, null, template, pages, blankPages,
                19, 23.5f, -1, 30, 39, 30, 29, 2, "", true, true);
    }

    public static void main(String[] args) throws Exception {
        check(args.length == 1, "请传入测试用 TTF 字体路径。");
        Path font = Path.of(args[0]);
        check(Files.isRegularFile(font), "测试字体不存在。");
        check(PdfEngine.parsePages("3,1-2", 4).equals(List.of(3, 1, 2)), "页码解析失败。");
        try {
            PdfEngine.parsePages("1,1", 2);
            throw new AssertionError("重复页码未报错。");
        } catch (IllegalArgumentException expected) { }

        ExampleTemplates.Example example = ExampleTemplates.ALL.get(1);
        String rendered = example.render(Map.of("姓名", "测试者"));
        check(rendered.contains("测试者") && rendered.contains("【待填写：班级】"), "示例字段替换失败。");

        Path folder = Files.createTempDirectory("tracing-java-test-");
        Path project = folder.resolve("draft.htrace");
        Map<String, String> projectValues = Map.of("body", "中文正文\n第二行", "fontSize", "21.5",
                "field.入团申请书.姓名", "测试者");
        ProjectFile.save(project, projectValues);
        check(ProjectFile.load(project).equals(projectValues), "项目保存或重新打开失败。");
        Path blank = folder.resolve("blank.pdf");
        PdfEngine.Result result = PdfEngine.generate("第一页。\n\\f\n第二页。", blank,
                options(font, null, "", 2));
        try (PDDocument document = Loader.loadPDF(blank.toFile())) {
            check(document.getNumberOfPages() == 2 && result.pageCount() == 2, "空白页数不正确。");
            check(Math.abs(document.getPage(0).getMediaBox().getWidth() - PDRectangle.A4.getWidth()) < .1,
                    "页面不是 A4。");
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setStartPage(1);
            stripper.setEndPage(1);
            check(stripper.getText(document).contains("第一页。"), "第一页文字不可提取。");
            stripper.setStartPage(2);
            stripper.setEndPage(2);
            check(stripper.getText(document).contains("第二页。"), "第二页文字不可提取。");
            boolean embedded = false;
            for (COSName name : document.getPage(0).getResources().getFontNames()) {
                embedded |= document.getPage(0).getResources().getFont(name).isEmbedded();
            }
            check(embedded, "PDF 未嵌入字体。");
        }

        Path template = folder.resolve("template.pdf");
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage(PDRectangle.A4));
            document.addPage(new PDPage(PDRectangle.A4));
            try (PDPageContentStream stream = new PDPageContentStream(document, document.getPage(1))) {
                stream.beginText();
                stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                stream.newLineAtOffset(50, 750);
                stream.showText("TEMPLATE");
                stream.endText();
            }
            document.save(template.toFile());
        }
        Path output = folder.resolve("template-result.pdf");
        byte[] originalTemplate = Files.readAllBytes(template);
        PdfEngine.generate("模板第二页。", output, options(font, template, "2", 2));
        check(java.util.Arrays.equals(originalTemplate, Files.readAllBytes(template)), "原模板被修改。");
        try {
            PdfEngine.generate("不应覆盖模板。", template, options(font, template, "2", 2));
            throw new AssertionError("导出到原模板位置未被阻止。");
        } catch (IllegalArgumentException expected) { }
        check(java.util.Arrays.equals(originalTemplate, Files.readAllBytes(template)), "原模板被覆盖。");
        try (PDDocument document = Loader.loadPDF(output.toFile())) {
            check(document.getNumberOfPages() == 1, "模板页码选择失败。");
            String extracted = new PDFTextStripper().getText(document);
            check(extracted.contains("模板第二页。"), "新添模板文字不可提取。");
            check(extracted.contains("TEMPLATE"), "原模板内容未保留。");
        }
        System.out.println("PASS: 示例字段、页码、A4、双页 PDF、文字提取、模板选页");
    }
}

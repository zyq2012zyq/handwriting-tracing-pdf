package tracing;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.HashMap;
import java.util.concurrent.ExecutionException;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.JSeparator;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;

public final class TracingApp extends JFrame {
    private static final Color BACKGROUND = new Color(246, 248, 251);
    private static final Color WHITE = Color.WHITE;
    private static final Color TEXT = new Color(32, 45, 60);
    private static final Color MUTED = new Color(102, 116, 133);
    private static final Color BLUE = new Color(0, 99, 177);
    private static final Color EDGE = new Color(218, 225, 233);
    private static final Font UI_FONT = new Font("Microsoft YaHei UI", Font.PLAIN, 13);

    private final JRadioButton blankMode = new JRadioButton("空白 A4", true);
    private final JRadioButton templateMode = new JRadioButton("PDF 模板");
    private final JTextField templatePath = new JTextField();
    private final JTextField pageSpec = new JTextField("1-2", 10);
    private final JSpinner blankPages = spinner(2, 1, 100, 1);
    private final JTextField fontPath = new JTextField();
    private final JTextField fallbackPath = new JTextField();
    private final JTextField titleField = new JTextField();
    private final JSpinner fontSize = spinner(19.0, 7.0, 48.0, .5);
    private final JSpinner lineSpacing = spinner(23.5, 7.0, 80.0, .5);
    private final JSpinner charSpacing = spinner(-1.0, -9.0, 48.0, .5);
    private final JSpinner leftMargin = spinner(30.0, 0.0, 100.0, 1.0);
    private final JSpinner topMargin = spinner(39.0, 0.0, 130.0, 1.0);
    private final JSpinner rightMargin = spinner(30.0, 0.0, 100.0, 1.0);
    private final JSpinner bottomMargin = spinner(29.0, 0.0, 130.0, 1.0);
    private final JSpinner indent = spinner(2.0, 0.0, 10.0, .5);
    private final JCheckBox guides = new JCheckBox("浅蓝参考线", true);
    private final JCheckBox border = new JCheckBox("空白页外框", true);
    private final JTextArea body = new JTextArea();
    private final JComboBox<ExampleTemplates.Example> examples =
            new JComboBox<>(ExampleTemplates.ALL.toArray(ExampleTemplates.Example[]::new));
    private final JLabel exampleDescription = label("直接在下方输入或粘贴文字。", MUTED);
    private final JPanel exampleFields = column();
    private final Map<String, JTextField> fieldInputs = new LinkedHashMap<>();
    private final Map<String, Map<String, String>> exampleDrafts = new HashMap<>();
    private String activeExample;
    private Path projectPath;
    private final JPanel blankPanel = column();
    private final JPanel templatePanel = column();
    private final JPanel advancedPanel = column();
    private final JLabel status = label("选择页面和字体，输入文字，然后预览。", MUTED);
    private final JLabel previewImage = label("预览会显示在这里", MUTED);
    private final JLabel pageLabel = label("暂无预览", MUTED);
    private final JButton previewButton = button("预览", false);
    private final JButton exportButton = button("导出 PDF", true);
    private final JButton previousButton = button("‹ 上一页", false);
    private final JButton nextButton = button("下一页 ›", false);
    private final JScrollPane previewScroll = new JScrollPane(previewImage);
    private Path previewFile;
    private int previewPage;
    private int previewPages;
    private BufferedImage currentImage;

    public TracingApp() {
        super("手写拓印 PDF 制作器");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        Rectangle usable = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setMinimumSize(new Dimension(Math.min(960, usable.width), Math.min(620, usable.height)));
        setSize(Math.min(1180, usable.width - 40), Math.min(720, usable.height - 80));
        setLocationRelativeTo(null);
        getContentPane().setBackground(BACKGROUND);
        buildInterface();
        updatePageMode();
        updateExample();
    }

    private void buildInterface() {
        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(BACKGROUND);
        root.setBorder(new EmptyBorder(20, 22, 18, 22));
        setContentPane(root);

        JPanel header = column();
        header.setBackground(BACKGROUND);
        JLabel heading = label("手写拓印", TEXT);
        heading.setFont(UI_FONT.deriveFont(Font.BOLD, 24f));
        header.add(heading);
        JLabel subtitle = label("选页面 · 选字体 · 填示例 · 编辑正文 · 导出 PDF", MUTED);
        subtitle.setBorder(new EmptyBorder(4, 0, 0, 0));
        header.add(subtitle);
        JPanel headerRow = row();
        headerRow.setBackground(BACKGROUND);
        headerRow.add(header);
        headerRow.add(Box.createHorizontalGlue());
        headerRow.add(button("打开项目", false, this::openProject));
        headerRow.add(Box.createHorizontalStrut(8));
        headerRow.add(button("保存项目", false, this::saveProject));
        root.add(headerRow, BorderLayout.NORTH);

        ScrollColumn controls = new ScrollColumn();
        controls.setBorder(new EmptyBorder(16, 16, 16, 16));
        controls.add(sectionTitle("页面"));
        JPanel modes = row();
        ButtonGroup group = new ButtonGroup();
        group.add(blankMode);
        group.add(templateMode);
        modes.add(blankMode);
        modes.add(Box.createHorizontalStrut(18));
        modes.add(templateMode);
        controls.add(modes);
        blankPanel.add(fieldRow("页数", blankPages, null));
        templatePanel.add(fieldRow("模板", templatePath, button("选择 PDF", false, this::chooseTemplate)));
        templatePanel.add(fieldRow("页码", pageSpec, null));
        controls.add(blankPanel);
        controls.add(templatePanel);
        blankMode.addActionListener(event -> updatePageMode());
        templateMode.addActionListener(event -> updatePageMode());

        controls.add(spacer(11));
        controls.add(sectionTitle("示例"));
        controls.add(fieldRow("类型", examples, null));
        controls.add(exampleDescription);
        exampleFields.setBorder(new EmptyBorder(6, 0, 0, 0));
        controls.add(exampleFields);
        JButton applyExample = button("生成可编辑正文", false, this::applyExample);
        JPanel applyRow = row();
        applyRow.add(applyExample);
        controls.add(applyRow);
        examples.addActionListener(event -> updateExample());

        controls.add(spacer(11));
        controls.add(sectionTitle("字体与文字"));
        controls.add(fieldRow("字体", fontPath, button("选择字体", false, () -> chooseFont(fontPath))));
        JPanel sizes = row();
        sizes.add(label("字号", TEXT));
        sizes.add(fontSize);
        sizes.add(Box.createHorizontalStrut(10));
        sizes.add(label("行距", TEXT));
        sizes.add(lineSpacing);
        sizes.add(Box.createHorizontalStrut(10));
        sizes.add(label("字距", TEXT));
        sizes.add(charSpacing);
        sizes.setBorder(new EmptyBorder(6, 0, 4, 0));
        controls.add(sizes);
        body.setFont(UI_FONT.deriveFont(14f));
        body.setForeground(TEXT);
        body.setLineWrap(true);
        body.setWrapStyleWord(true);
        body.setMargin(new Insets(9, 10, 9, 10));
        body.setBorder(BorderFactory.createLineBorder(EDGE));
        JScrollPane bodyScroll = new JScrollPane(body);
        bodyScroll.setPreferredSize(new Dimension(440, 190));
        bodyScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, 250));
        controls.add(bodyScroll);
        JLabel hint = label("正文可直接修改；单独一行输入 \\f 可手动换页。", MUTED);
        hint.setBorder(new EmptyBorder(5, 0, 0, 0));
        controls.add(hint);

        JButton more = button("更多设置 ▸", false);
        JPanel moreRow = row();
        moreRow.add(more);
        moreRow.setBorder(new EmptyBorder(7, 0, 0, 0));
        controls.add(moreRow);
        buildAdvancedPanel();
        advancedPanel.setVisible(false);
        controls.add(advancedPanel);
        more.addActionListener(event -> {
            boolean show = !advancedPanel.isVisible();
            advancedPanel.setVisible(show);
            more.setText(show ? "更多设置 ▾" : "更多设置 ▸");
            controls.revalidate();
        });

        JPanel actions = row();
        previewButton.addActionListener(event -> generate(false));
        exportButton.addActionListener(event -> generate(true));
        actions.add(previewButton);
        actions.add(Box.createHorizontalGlue());
        actions.add(exportButton);

        JScrollPane leftScroll = new JScrollPane(controls);
        leftScroll.setBorder(BorderFactory.createLineBorder(EDGE));
        leftScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        leftScroll.getVerticalScrollBar().setUnitIncrement(18);
        leftScroll.setMinimumSize(new Dimension(440, 500));
        JPanel footer = column();
        footer.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(EDGE),
                new EmptyBorder(10, 16, 10, 16)));
        footer.add(actions);
        status.setBorder(new EmptyBorder(8, 0, 0, 0));
        footer.add(status);
        JPanel leftSide = new JPanel(new BorderLayout());
        leftSide.add(leftScroll, BorderLayout.CENTER);
        leftSide.add(footer, BorderLayout.SOUTH);

        JPanel right = new JPanel(new BorderLayout(0, 10));
        right.setBackground(WHITE);
        right.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(EDGE),
                new EmptyBorder(15, 15, 15, 15)));
        JPanel nav = row();
        JLabel previewTitle = label("预览", TEXT);
        previewTitle.setFont(UI_FONT.deriveFont(Font.BOLD, 16f));
        nav.add(previewTitle);
        nav.add(Box.createHorizontalGlue());
        nav.add(previousButton);
        nav.add(Box.createHorizontalStrut(8));
        nav.add(pageLabel);
        nav.add(Box.createHorizontalStrut(8));
        nav.add(nextButton);
        previousButton.addActionListener(event -> showPage(previewPage - 1));
        nextButton.addActionListener(event -> showPage(previewPage + 1));
        right.add(nav, BorderLayout.NORTH);
        previewImage.setHorizontalAlignment(SwingConstants.CENTER);
        previewImage.setVerticalAlignment(SwingConstants.CENTER);
        previewImage.setOpaque(true);
        previewImage.setBackground(new Color(235, 240, 245));
        previewScroll.setBorder(null);
        previewScroll.getViewport().setBackground(previewImage.getBackground());
        right.add(previewScroll, BorderLayout.CENTER);
        previewScroll.getViewport().addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent event) { fitPreview(); }
        });
        updateNavigation();

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftSide, right);
        split.setBorder(null);
        split.setDividerSize(12);
        split.setResizeWeight(.42);
        split.setDividerLocation(500);
        root.add(split, BorderLayout.CENTER);
    }

    private void buildAdvancedPanel() {
        advancedPanel.setBorder(new EmptyBorder(6, 0, 0, 0));
        advancedPanel.add(new JSeparator());
        advancedPanel.add(fieldRow("备用字体", fallbackPath,
                button("选择字体", false, () -> chooseFont(fallbackPath))));
        advancedPanel.add(fieldRow("空白页标题", titleField, null));
        JPanel margins = row();
        for (Object[] item : new Object[][] { {"左", leftMargin}, {"上", topMargin},
                {"右", rightMargin}, {"下", bottomMargin} }) {
            margins.add(label((String) item[0], TEXT));
            margins.add((JSpinner) item[1]);
            margins.add(Box.createHorizontalStrut(7));
        }
        advancedPanel.add(margins);
        JPanel options = row();
        options.add(guides);
        options.add(border);
        options.add(label("首行缩进", TEXT));
        options.add(indent);
        advancedPanel.add(options);
    }

    private void updatePageMode() {
        blankPanel.setVisible(blankMode.isSelected());
        templatePanel.setVisible(templateMode.isSelected());
        blankPanel.revalidate();
        templatePanel.revalidate();
    }

    private void updateExample() {
        rememberExampleFields();
        ExampleTemplates.Example example = (ExampleTemplates.Example) examples.getSelectedItem();
        exampleFields.removeAll();
        fieldInputs.clear();
        if (example != null) {
            activeExample = example.name();
            exampleDescription.setText(example.description());
            for (String field : example.fields()) {
                JTextField input = new JTextField();
                input.setText(exampleDrafts.getOrDefault(example.name(), Map.of()).getOrDefault(field, ""));
                fieldInputs.put(field, input);
                exampleFields.add(fieldRow(field, input, null));
            }
        }
        exampleFields.revalidate();
        exampleFields.repaint();
    }

    private void rememberExampleFields() {
        if (activeExample == null) return;
        Map<String, String> values = new LinkedHashMap<>();
        fieldInputs.forEach((name, input) -> values.put(name, input.getText()));
        exampleDrafts.put(activeExample, values);
    }

    private void saveProject() {
        try {
            Path destination = projectPath;
            if (destination == null) {
                JFileChooser chooser = new JFileChooser();
                chooser.setDialogTitle("保存可编辑项目");
                chooser.setSelectedFile(new File("手写拓印项目.htrace"));
                chooser.setFileFilter(new FileNameExtensionFilter("手写拓印项目", "htrace"));
                if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
                destination = chooser.getSelectedFile().toPath();
                if (!destination.getFileName().toString().toLowerCase().endsWith(".htrace")) {
                    destination = Path.of(destination + ".htrace");
                }
                if (Files.exists(destination) && JOptionPane.showConfirmDialog(this,
                        "项目文件已存在，覆盖吗？", "确认保存", JOptionPane.YES_NO_OPTION)
                        != JOptionPane.YES_OPTION) return;
            }
            rememberExampleFields();
            Map<String, String> values = new LinkedHashMap<>();
            values.put("body", body.getText());
            values.put("example", ((ExampleTemplates.Example) examples.getSelectedItem()).name());
            values.put("mode", templateMode.isSelected() ? "template" : "blank");
            values.put("template", templatePath.getText());
            values.put("pages", pageSpec.getText());
            values.put("blankPages", number(blankPages).toString());
            values.put("font", fontPath.getText());
            values.put("fallback", fallbackPath.getText());
            values.put("title", titleField.getText());
            for (Map.Entry<String, JSpinner> setting : numericSettings().entrySet()) {
                values.put(setting.getKey(), number(setting.getValue()).toString());
            }
            values.put("guides", Boolean.toString(guides.isSelected()));
            values.put("border", Boolean.toString(border.isSelected()));
            exampleDrafts.forEach((name, fields) -> fields.forEach((field, value) ->
                    values.put("field." + name + "." + field, value)));
            ProjectFile.save(destination, values);
            projectPath = destination;
            setTitle("手写拓印 PDF 制作器 · " + destination.getFileName());
            status.setText("项目已保存：" + destination);
        } catch (Exception ex) { showError(ex); }
    }

    private void openProject() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("打开可编辑项目");
        chooser.setFileFilter(new FileNameExtensionFilter("手写拓印项目", "htrace"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        if (!body.getText().isBlank() && JOptionPane.showConfirmDialog(this,
                "打开项目会替换当前内容和设置。继续吗？", "打开项目", JOptionPane.YES_NO_OPTION)
                != JOptionPane.YES_OPTION) return;
        try {
            Path source = chooser.getSelectedFile().toPath();
            Map<String, String> values = ProjectFile.load(source);
            body.setText(values.getOrDefault("body", ""));
            templatePath.setText(values.getOrDefault("template", ""));
            pageSpec.setText(values.getOrDefault("pages", "1-2"));
            blankPages.setValue(Integer.parseInt(values.getOrDefault("blankPages", "2")));
            fontPath.setText(values.getOrDefault("font", ""));
            fallbackPath.setText(values.getOrDefault("fallback", ""));
            titleField.setText(values.getOrDefault("title", ""));
            for (Map.Entry<String, JSpinner> setting : numericSettings().entrySet()) {
                String stored = values.get(setting.getKey());
                if (stored != null) {
                    Number current = (Number) setting.getValue().getValue();
                    setting.getValue().setValue(current instanceof Integer
                            ? Integer.parseInt(stored) : Double.parseDouble(stored));
                }
            }
            guides.setSelected(Boolean.parseBoolean(values.getOrDefault("guides", "true")));
            border.setSelected(Boolean.parseBoolean(values.getOrDefault("border", "true")));
            exampleDrafts.clear();
            values.forEach((key, value) -> {
                if (!key.startsWith("field.")) return;
                String pair = key.substring(6);
                int split = pair.lastIndexOf('.');
                if (split > 0) exampleDrafts.computeIfAbsent(pair.substring(0, split),
                        ignored -> new LinkedHashMap<>()).put(pair.substring(split + 1), value);
            });
            activeExample = null;
            for (ExampleTemplates.Example example : ExampleTemplates.ALL) {
                if (example.name().equals(values.get("example"))) { examples.setSelectedItem(example); break; }
            }
            updateExample();
            templateMode.setSelected("template".equals(values.get("mode")));
            blankMode.setSelected(!templateMode.isSelected());
            updatePageMode();
            projectPath = source;
            setTitle("手写拓印 PDF 制作器 · " + source.getFileName());
            status.setText("项目已打开：" + source);
        } catch (Exception ex) { showError(ex); }
    }

    private Map<String, JSpinner> numericSettings() {
        Map<String, JSpinner> settings = new LinkedHashMap<>();
        settings.put("fontSize", fontSize);
        settings.put("lineSpacing", lineSpacing);
        settings.put("charSpacing", charSpacing);
        settings.put("leftMargin", leftMargin);
        settings.put("topMargin", topMargin);
        settings.put("rightMargin", rightMargin);
        settings.put("bottomMargin", bottomMargin);
        settings.put("indent", indent);
        return settings;
    }

    private void applyExample() {
        ExampleTemplates.Example example = (ExampleTemplates.Example) examples.getSelectedItem();
        if (example == null || example.fields().isEmpty()) {
            body.requestFocusInWindow();
            return;
        }
        if (!body.getText().isBlank()) {
            int answer = JOptionPane.showConfirmDialog(this, "生成示例会替换当前正文。继续吗？",
                    "替换正文", JOptionPane.YES_NO_OPTION);
            if (answer != JOptionPane.YES_OPTION) return;
        }
        Map<String, String> values = new LinkedHashMap<>();
        fieldInputs.forEach((field, input) -> values.put(field, input.getText()));
        body.setText(example.render(values));
        body.setCaretPosition(0);
        status.setText("已生成示例草稿；请核对事实并继续修改正文。");
    }

    private void chooseTemplate() {
        Path file = chooseFile("选择 PDF 模板", "PDF 文件", "pdf");
        if (file == null) return;
        try (PDDocument document = Loader.loadPDF(file.toFile())) {
            int count = document.getNumberOfPages();
            templatePath.setText(file.toString());
            pageSpec.setText(count == 1 ? "1" : "1-" + count);
            templateMode.setSelected(true);
            updatePageMode();
        } catch (Exception ex) { showError(ex); }
    }

    private void chooseFont(JTextField target) {
        Path file = chooseFile("选择字体", "字体文件", "ttf", "otf");
        if (file != null) target.setText(file.toString());
    }

    private Path chooseFile(String title, String description, String... extensions) {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle(title);
        chooser.setFileFilter(new FileNameExtensionFilter(description, extensions));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return null;
        return chooser.getSelectedFile().toPath();
    }

    private PdfEngine.Options options() {
        Path font = pathOrNull(fontPath.getText());
        Path fallback = pathOrNull(fallbackPath.getText());
        Path template = templateMode.isSelected() ? pathOrNull(templatePath.getText()) : null;
        if (templateMode.isSelected() && template == null) {
            throw new IllegalArgumentException("请先选择模板 PDF，或切换到空白 A4。");
        }
        return new PdfEngine.Options(font, fallback, template, pageSpec.getText(),
                number(blankPages).intValue(), number(fontSize).floatValue(),
                number(lineSpacing).floatValue(), number(charSpacing).floatValue(),
                number(leftMargin).floatValue(), number(topMargin).floatValue(),
                number(rightMargin).floatValue(), number(bottomMargin).floatValue(),
                number(indent).floatValue(), titleField.getText().trim(),
                guides.isSelected(), border.isSelected());
    }

    private static Number number(JSpinner spinner) {
        try {
            spinner.commitEdit();
            return (Number) spinner.getValue();
        } catch (java.text.ParseException ex) {
            throw new IllegalArgumentException("请检查排版数值。", ex);
        }
    }

    private static Path pathOrNull(String value) {
        return value == null || value.isBlank() ? null : Path.of(value.trim());
    }

    private void generate(boolean export) {
        Path destination;
        PdfEngine.Options options;
        String text = body.getText();
        try {
            options = options();
            if (export) {
                if (text.contains("【待填写：") && JOptionPane.showConfirmDialog(this,
                        "正文仍有待填写字段。仍要导出吗？", "检查示例字段", JOptionPane.YES_NO_OPTION)
                        != JOptionPane.YES_OPTION) return;
                JFileChooser chooser = new JFileChooser();
                chooser.setDialogTitle("导出 PDF");
                chooser.setSelectedFile(new File("手写拓印.pdf"));
                chooser.setFileFilter(new FileNameExtensionFilter("PDF 文件", "pdf"));
                if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
                destination = chooser.getSelectedFile().toPath();
                if (!destination.getFileName().toString().toLowerCase().endsWith(".pdf")) {
                    destination = Path.of(destination + ".pdf");
                }
                if (Files.exists(destination) && JOptionPane.showConfirmDialog(this,
                        "文件已存在，覆盖吗？", "确认导出", JOptionPane.YES_NO_OPTION)
                        != JOptionPane.YES_OPTION) return;
            } else {
                destination = Files.createTempFile("tracing-preview-", ".pdf");
                destination.toFile().deleteOnExit();
            }
        } catch (Exception ex) { showError(ex); return; }

        previewButton.setEnabled(false);
        exportButton.setEnabled(false);
        status.setText(export ? "正在导出…" : "正在生成预览…");
        final Path target = destination;
        new SwingWorker<PdfEngine.Result, Void>() {
            @Override protected PdfEngine.Result doInBackground() throws Exception {
                return PdfEngine.generate(text, target, options);
            }

            @Override protected void done() {
                previewButton.setEnabled(true);
                exportButton.setEnabled(true);
                try {
                    PdfEngine.Result result = get();
                    previewFile = target;
                    previewPages = result.pageCount();
                    previewPage = 0;
                    showPage(0);
                    status.setText("已生成 " + result.pageCount() + " 页 · " + result.characters()
                            + " 字；每页行数 " + result.lines());
                    if (export) JOptionPane.showMessageDialog(TracingApp.this,
                            "PDF 已保存到：\n" + target, "导出完成", JOptionPane.INFORMATION_MESSAGE);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    showError(ex);
                } catch (ExecutionException ex) {
                    showError(ex.getCause() == null ? ex : ex.getCause());
                }
            }
        }.execute();
    }

    private void showPage(int index) {
        if (previewFile == null || index < 0 || index >= previewPages) return;
        try (PDDocument document = Loader.loadPDF(previewFile.toFile())) {
            PDFRenderer renderer = new PDFRenderer(document);
            currentImage = renderer.renderImageWithDPI(index, 120);
            previewPage = index;
            fitPreview();
            updateNavigation();
        } catch (Exception ex) { showError(ex); }
    }

    private void fitPreview() {
        if (currentImage == null) return;
        Dimension viewport = previewScroll.getViewport().getExtentSize();
        if (viewport.width < 100 || viewport.height < 100) return;
        double scale = Math.min((viewport.width - 22d) / currentImage.getWidth(),
                (viewport.height - 22d) / currentImage.getHeight());
        scale = Math.min(scale, 1d);
        int width = Math.max(1, (int) Math.round(currentImage.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(currentImage.getHeight() * scale));
        BufferedImage fitted = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = fitted.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        graphics.drawImage(currentImage, 0, 0, width, height, null);
        graphics.dispose();
        previewImage.setText("");
        previewImage.setIcon(new ImageIcon(fitted));
    }

    private void updateNavigation() {
        pageLabel.setText(previewPages == 0 ? "暂无预览" : "第 " + (previewPage + 1) + " / " + previewPages + " 页");
        previousButton.setEnabled(previewPages > 0 && previewPage > 0);
        nextButton.setEnabled(previewPages > 0 && previewPage < previewPages - 1);
    }

    private void showError(Throwable error) {
        String message = error.getMessage() == null ? error.toString() : error.getMessage();
        status.setText("操作失败：" + message);
        JOptionPane.showMessageDialog(this, message, "请检查输入", JOptionPane.ERROR_MESSAGE);
    }

    private static JPanel column() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBackground(WHITE);
        panel.setAlignmentX(LEFT_ALIGNMENT);
        return panel;
    }

    private static JPanel row() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.X_AXIS));
        panel.setBackground(WHITE);
        panel.setAlignmentX(LEFT_ALIGNMENT);
        return panel;
    }

    private static JPanel fieldRow(String title, java.awt.Component main, JButton button) {
        JPanel panel = new JPanel(new BorderLayout(8, 0));
        panel.setBackground(WHITE);
        panel.setAlignmentX(LEFT_ALIGNMENT);
        panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        JLabel label = label(title, TEXT);
        label.setPreferredSize(new Dimension(70, 25));
        panel.add(label, BorderLayout.WEST);
        if (main instanceof JSpinner) {
            JPanel holder = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
            holder.setBackground(WHITE);
            holder.add(main);
            panel.add(holder, BorderLayout.CENTER);
        } else {
            panel.add(main, BorderLayout.CENTER);
        }
        if (button != null) panel.add(button, BorderLayout.EAST);
        return panel;
    }

    private static JLabel sectionTitle(String title) {
        JLabel label = label(title, TEXT);
        label.setFont(UI_FONT.deriveFont(Font.BOLD, 16f));
        label.setBorder(new EmptyBorder(0, 0, 7, 0));
        return label;
    }

    private static JLabel label(String text, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(UI_FONT);
        label.setForeground(color);
        label.setAlignmentX(LEFT_ALIGNMENT);
        return label;
    }

    private static JButton button(String text, boolean primary) {
        JButton button = new JButton(text);
        button.setFont(UI_FONT);
        button.setFocusPainted(false);
        if (primary) {
            button.setBackground(BLUE);
            button.setForeground(WHITE);
        }
        return button;
    }

    private static JButton button(String text, boolean primary, Runnable action) {
        JButton button = button(text, primary);
        button.addActionListener(event -> action.run());
        return button;
    }

    private static JSpinner spinner(Number value, Number min, Number max, Number step) {
        JSpinner spinner = new JSpinner(new SpinnerNumberModel(value, (Comparable<?>) min,
                (Comparable<?>) max, step));
        spinner.setMaximumSize(new Dimension(85, 29));
        spinner.setPreferredSize(new Dimension(72, 29));
        return spinner;
    }

    private static java.awt.Component spacer(int pixels) {
        return Box.createRigidArea(new Dimension(1, pixels));
    }

    private static final class ScrollColumn extends JPanel implements Scrollable {
        ScrollColumn() {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBackground(WHITE);
        }

        @Override public Dimension getPreferredScrollableViewportSize() { return new Dimension(480, 690); }
        @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 18; }
        @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(18, visible.height - 50);
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel("javax.swing.plaf.nimbus.NimbusLookAndFeel");
            UIManager.put("defaultFont", UI_FONT);
        } catch (Exception ignored) { }
        SwingUtilities.invokeLater(() -> new TracingApp().setVisible(true));
    }
}

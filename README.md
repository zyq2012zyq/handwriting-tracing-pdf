# 手写拓印 PDF 制作器

Java 编写的 Windows 桌面软件，界面简洁，无动画。选择页面和电脑里的字体，输入或生成示例正文，即可预览并导出可打印的 PDF。正文是嵌入字体的 PDF 文字对象，可选择、搜索、复制；参考线和外框是矢量线条。

## 使用软件

1. 运行 `HandwritingTracing-1.1.0.exe` 安装版，或解压便携版后打开 `HandwritingTracing.exe`。软件已包含 Java 运行环境。
2. 选“空白 A4”并设页数，或选“PDF 模板”并填写页码，例如 `1-2`、`1,3`。
3. 选“自定义”直接输入文字，或选内置示例，在出现的文本框中填写姓名、班级、经历等，再点“生成可编辑正文”。未填写的字段会保留为 `【待填写：字段】`，不会猜测内容。生成后仍可任意修改正文。
4. 选择本机 TTF/OTF 字体，按需调整字号、行距、字距。备用字体、边距、标题、参考线和外框在“更多设置”里。
5. 逐页预览，再导出 PDF。正文会自动流入后续所选页面；单独一行输入 `\f` 可手动换页。内容装不下时软件会报错，不会悄悄截断。
6. 点右上角“保存项目”可保存正文、示例字段和排版设置为 `.htrace`；下次点“打开项目”继续修改。项目只保存字体和模板的本机路径，迁移电脑后需重新选择文件。

内置示例包括入团申请书、入团志愿、教师视角和同学视角的介绍人意见，以及自定义模式。切换示例时已填字段会保留。示例只供起草；事实、签名和介绍意见应由实际填写人核实。仓库和安装包均不包含个人文书或用户字体。软件只在本机读取这些文件，不上传内容。导出到原模板路径会被阻止；导出失败时已有 PDF 保持原样。

## 打印

选择 A4、单面、每版 1 页，并设为“实际大小”或 100%。若要打印浅蓝参考线，请选择彩色打印。使用 PDF 模板时，先试印一页并核对表格尺寸。

## 构建

需要 Windows、JDK 17 或更新版本（含 `javac` 和 `jpackage`）及 PowerShell 7。`build.ps1` 会从官方来源下载 Apache PDFBox 3.0.8，核对 SHA-512，编译 Java 源码并生成带运行环境的 `.exe` 应用。生成安装版时会下载并校验 WiX 3.14.1。

```powershell
pwsh -File .\build.ps1 -BuildInstaller
```

可传 `-TestFont "C:\路径\测试字体.ttf"` 同时运行集成测试。构建结果位于：

- `java/build/package/HandwritingTracing/HandwritingTracing.exe`：便携版启动程序，须与相邻的 `app` 和 `runtime` 文件夹一起使用。
- `java/build/installer/HandwritingTracing-1.1.0.exe`：Windows 安装版。

主要源码在 `java/src/main/java/tracing/`：`TracingApp.java` 负责界面，`ExampleTemplates.java` 负责示例字段，`PdfEngine.java` 负责 PDF 生成。`PROMPTS.md` 提供可复制的文字整理提示词。

代码采用 MIT 许可证。[Apache PDFBox](https://pdfbox.apache.org/download) 采用 Apache License 2.0，其许可证和 NOTICE 包含在所用 JAR 中；字体及模板遵循各自的授权条件。

# Markdown 转 PDF 首版设计

## 1. 背景与目标

Md2other 是一个面向 IntelliJ IDEA 的 Markdown 导出插件。首版只实现 PDF 导出，Word
导出留待后续版本。

首版的成功标准是：用户可以在项目树、Markdown 编辑器或 Markdown 预览区右键选择
“Export to PDF”，将当前 Markdown 稳定导出为适合阅读和打印的 PDF。插件必须离线可用，
不要求安装 Chrome、Pandoc 或 Office。

## 2. 范围

### 2.1 包含

- 项目树中单个 Markdown 文件的右键导出。
- Markdown 编辑器的右键导出。
- Markdown 预览区的右键导出。
- 保存对话框，默认使用源文件目录和文件名。
- A4 纵向、白色打印主题。
- CommonMark、GFM 表格、删除线、任务列表、自动链接和图片。
- 本地图片和 HTTP/HTTPS 网络图片。
- 中文字体离线打包。
- 导出进度、成功通知、可恢复警告和失败通知。

### 2.2 不包含

- Word 导出。
- 页眉、页脚、页码、目录和封面定制。
- PDF 加密、签名和密码保护。
- 执行原始 HTML 和 JavaScript。
- 多文件批量导出。
- 自定义纸张、页边距或主题设置。

## 3. 用户行为

### 3.1 项目树

选中单个 `.md` 或 `.markdown` 文件时显示“Export to PDF”。目录、非 Markdown 文件和多选
场景下隐藏或禁用该操作。

### 3.2 编辑器

Markdown 编辑器右键时显示“Export to PDF”。如果文档存在未保存修改，导出编辑器中的最新
内容，而不是磁盘上的旧版本。

### 3.3 预览区

Markdown 预览区右键时显示“Export to PDF”。预览扩展只负责把操作转发给统一导出服务；
PDF 转换不依赖预览区的 DOM 截图。

### 3.4 保存

打开保存对话框，默认路径为源 Markdown 文件所在目录、扩展名为 `.pdf`。目标文件已存在时
使用 IDE 标准覆盖确认。取消保存对话框不执行转换。

## 4. 架构

插件使用单一转换链路，不同右键入口只负责提供当前 Markdown 文件：

```text
Project View / Editor / Preview
              |
        ExportPdfAction
              |
     MarkdownExportService
        /             \
MarkdownHtmlRenderer  ImageResolver
        \             /
         printable HTML
              |
         PdfRenderer
              |
       temporary PDF file
              |
      atomic move to target
```

### 4.1 ExportPdfAction

- 注册到 `ProjectViewPopupMenu` 和 `EditorPopupMenu`。
- 从 `CommonDataKeys.VIRTUAL_FILE`、编辑器文件或预览扩展提供的文件定位 Markdown 文件。
- 在后台线程执行 `update` 和 `actionPerformed` 中的非 UI 工作。
- 保存对话框和通知必须在 EDT 执行。
- 不包含 Markdown 或 PDF 转换逻辑。

### 4.2 MarkdownExportService

- 是 UI 入口和转换实现之间的协调层。
- 优先读取打开文档的 `Document.text`，否则读取虚拟文件内容。
- 创建独立临时目录，管理图片下载、PDF 中间文件和失败清理。
- 只在 PDF 完整生成后原子替换目标文件。
- 将可恢复警告和致命错误统一转换为用户通知。

### 4.3 MarkdownHtmlRenderer

- 使用 Flexmark 将 Markdown 解析为 HTML。
- 启用 GFM 表格、删除线、任务列表和自动链接扩展。
- 原始 HTML 和 JavaScript 不作为标记执行，而是按普通文本转义输出，避免注入和不可控版面。
- 合并内置 `pdf.css`，输出 UTF-8 XHTML 兼容文档。

### 4.4 ImageResolver

- 相对图片路径以 Markdown 文件目录为基准。
- 支持绝对本地路径。
- 支持 HTTP/HTTPS 网络图片。
- 网络图片每张超时 10 秒、最大 15 MB，仅接受图片内容类型。
- 下载失败时替换为包含图片替代文字和原 URL 的占位内容，并返回非致命警告。
- 并发下载网络图片，并发上限为 4，整批网络请求总超时为 30 秒。

### 4.5 PdfRenderer

- 使用 OpenHTMLToPDF 将 HTML 渲染为 PDF。
- 注册随插件打包的中文字体，不依赖操作系统字体。
- 先写入目标目录内的临时 PDF，再通过同一文件系统内的原子移动替换用户选择的目标路径。
- 渲染或写入失败时删除临时文件。

### 4.6 PreviewExportExtension

- 实现 Markdown 插件的浏览器预览扩展。
- 通过注入脚本在预览区提供“Export to PDF”右键菜单项。
- 使用 `BrowserPipe` 将导出请求传回 IDE。
- 调用与项目树和编辑器相同的 `MarkdownExportService`，不复制转换逻辑。
- 预览实现不支持消息通道时隐藏菜单项；项目树和编辑器入口仍可用。

## 5. 打印版面

- A4 纵向，四周 18 mm 页边距。
- 固定白色背景和深色正文，不跟随 IDE 深色主题。
- 正文使用内置中文字体和合理行高。
- 标题与后续内容避免跨页隔离。
- 表格宽度适应页面，表头在跨页时重复，单行尽量不拆分。
- 代码块使用浅色背景和等宽字体，长行自动换行。
- 图片按页面可用宽度等比缩放，不超出页面。
- 首版不显示页眉、页脚和页码。

## 6. 错误处理

### 6.1 可恢复警告

- 单张或多张网络图片下载失败。
- 网络图片超出大小限制或返回非图片内容。

导出继续完成，成功后通知中汇总警告数量。PDF 中对应位置显示占位内容。

### 6.2 致命错误

- Markdown 文件无法读取。
- Markdown 解析或 HTML 生成失败。
- 字体加载或 PDF 渲染失败。
- 目标路径不可写或原子移动失败。

导出立即终止，删除临时文件，显示包含失败原因的错误通知。不得留下半成品目标文件。

## 7. 安全与隐私

- 原始 HTML 和 JavaScript 不进入执行链路，统一作为普通文本转义输出。
- 网络访问仅由文档中的图片引用触发。
- 网络内容有超时和大小限制。
- PDF 转换完全在本机完成，不向在线转换服务发送文档。
- 网络图片地址会写入占位提示，提醒用户文档包含哪些远程资源。

## 8. 模块与文件

计划新增或调整：

```text
src/main/kotlin/cn/treedeep/md2other/
├── ExportPdfAction.kt
├── MarkdownExportService.kt
├── MarkdownHtmlRenderer.kt
├── ImageResolver.kt
├── PdfRenderer.kt
└── PreviewExportExtension.kt

src/main/resources/
├── META-INF/plugin.xml
├── messages/Md2OtherBundle.properties
├── pdf/pdf.css
├── preview/export-context-menu.js
├── fonts/NotoSansSC-Regular.ttf
└── fonts/NotoSansSC-Bold.ttf

src/test/kotlin/cn/treedeep/md2other/
├── MarkdownHtmlRendererTest.kt
├── ImageResolverTest.kt
└── PdfRendererTest.kt
```

模板自带随机数工具窗口及其无用资源将被移除。

## 9. 依赖与兼容性

- 目标 IDE：IntelliJ IDEA `2025.3.6.1`。
- Markdown 插件：IntelliJ IDEA 内置依赖。
- Markdown 解析：Flexmark。
- HTML 清理与图片选择器：jsoup。
- PDF 渲染：OpenHTMLToPDF + PDFBox。
- 构建检查：IntelliJ Platform Gradle Plugin 的测试和插件验证任务。

所有功能依赖随插件分发，最终用户无需安装外部程序。

## 10. 测试与验收

### 10.1 单元测试

- CommonMark 和 GFM 扩展生成预期 HTML。
- 原始 HTML 和脚本被转义为普通文本，不出现在可执行标记中。
- 相对和绝对本地图片路径正确解析。
- 网络图片成功、超时、超大和非图片响应场景。
- 网络图片失败时返回占位 HTML 和警告，不中断整体转换。

### 10.2 PDF 集成测试

生成包含中文标题、中文正文、表格、代码块和本地图片的 Markdown，然后：

- 校验输出以 `%PDF` 开头。
- 校验至少生成一页。
- 使用 PDF 文本提取校验关键中文和 Markdown 内容存在。
- 校验图片资源不依赖转换结束后仍存在的临时文件。

### 10.3 插件验证

- `./gradlew check` 通过。
- `./gradlew verifyPlugin` 通过。

### 10.4 手工验收

在测试 IDE 中验证：

1. 项目树、编辑器、预览区三个入口均出现并能触发导出。
2. 未保存的 Markdown 修改进入 PDF。
3. 中文、表格、代码块、本地图片和网络图片正确显示。
4. 网络图片失败时 PDF 仍生成并显示占位。
5. 保存对话框默认路径和扩展名正确。
6. 取消保存不生成文件。
7. 覆盖现有文件遵循 IDE 标准确认。
8. 不可写路径显示明确错误且不残留临时文件。

## 11. 后续扩展

Word 导出将复用 Markdown 解析、图片解析和资源清理层，仅替换最终文档生成器。导出设置、
页码、目录和自定义样式在 PDF 首版稳定后再评估。

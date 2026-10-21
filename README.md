# Markdown Export

Export Markdown files from IntelliJ IDEA to offline PDF, PNG, or Word.

Official website: [www.treedeep.cn](https://www.treedeep.cn)

## Features

- Right-click a Markdown file in the Project view and choose **Export Markdown…**.
- Right-click inside a Markdown editor and choose **Export Markdown…**.
- Right-click inside the Markdown preview and choose **Export Markdown…**.
- Choose PDF for print, PNG for images, or Word for an editable `.docx`.
- Word exports include an automatic table-of-contents field and heading
  navigation; PDF exports include nested heading bookmarks.
- Fenced Kotlin, Java, JSON, and shell code blocks use offline syntax colors.
- A4 output with bundled Chinese fonts, GFM tables, code blocks, task lists,
  local images, and network images.
- Unsaved editor changes are included.
- No external Chrome, Pandoc, Office, or online conversion service is required.

## Requirements

- IntelliJ IDEA 2025.3.6.1 or a compatible IDEA-based IDE.
- The bundled Markdown plugin must be enabled.

## Usage

1. Open or select a `.md` or `.markdown` file.
2. Right-click in the Project view, editor, or Markdown preview.
3. Choose **Export Markdown…**.
4. Select **PDF**, **PNG**, or **Word**, then choose the target path.

**Table of contents / bookmarks** is enabled by default for PDF and Word.
Word updates the automatic contents field when the document is opened.

The default target is the source directory with the source file name and the
selected extension. For PNG, choose whether to split by page and select
72, 96, 150, 200, or 300 DPI. **Merge all pages into one PNG** is selected by
default; uncheck it to choose an output directory and generate
`document-png/document-01.png`, `document-02.png`, and so on.
Images that cannot be downloaded become visible placeholders and are reported
in the success notification.

SVG images are currently supported only in Word exports. PDF and PNG exports
may render SVG images as blank.

## Build

```bash
./gradlew check
./gradlew verifyPlugin
./gradlew buildPlugin
```

The plugin ZIP is written under `build/distributions/`.

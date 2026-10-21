# Md2Other

Export Markdown files from IntelliJ IDEA to offline, print-ready PDF.

## Features

- Right-click a Markdown file in the Project view and choose **Export to PDF**.
- Right-click inside a Markdown editor and choose **Export to PDF**.
- Right-click inside the Markdown preview and choose **Export to PDF**.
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
3. Choose **Export to PDF**.
4. Select the target path in the save dialog.

The default target is the source directory with the source file name and a
`.pdf` extension. Images that cannot be downloaded become visible placeholders
in the PDF and are reported in the success notification.

## Build

```bash
./gradlew check
./gradlew verifyPlugin
./gradlew buildPlugin
```

The plugin ZIP is written under `build/distributions/`.

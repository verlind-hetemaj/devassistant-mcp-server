# DevAssistant MCP Server

**Let your AI assistant read the PDFs, Office files, scans and images on your computer, without uploading the original files.**

DevAssistant is a local [Model Context Protocol](https://modelcontextprotocol.io/) (MCP) server written in Java. It reads documents, runs OCR on images and scanned pages, explores project folders and keeps track of your tasks. The assistant gets back only the text it asks for.

**14 tools · Java 21 · Works with Claude Desktop and other STDIO MCP clients**

---

## Read documents and scans

| Format | What you get |
|---|---|
| PDF | Text page by page. Pages with little text or a large picture are also OCR’d. |
| Word (`.docx`, `.doc`) | Text and tables. `.docx` is split by headings. |
| Excel (`.xlsx`, `.xls`) | Sheets, cell values, formulas with their saved results, exact cell ranges. |
| PowerPoint (`.pptx`, `.ppt`) | Slide titles and text boxes. |
| Text (`.txt`, `.md`, `.csv`, `.rtf`) | Text in sections of 100 lines. |
| Images (`.png`, `.jpg`, `.gif`, `.bmp`, `.tiff`, `.webp`) | OCR text, size and, optionally, a short description. |

Pictures inside `.docx`, `.xlsx` and `.pptx` files are OCR’d too.

Large files are not sent all at once. The assistant gets an **outline** first, then **searches** or reads **one section** at a time.

| Tool | What it does |
|---|---|
| `get_document_outline` | File size, word count and numbered sections. |
| `search_document` | Keyword search inside one document. |
| `read_document_section` | Reads one page, slide, sheet or section. |
| `read_excel_range` | Reads a range such as `A1:D20`. |
| `read_image` | OCR text, dimensions and a description of one image. |

## Explore project folders

| Tool | What it does |
|---|---|
| `scan_project` | Counts files, folders, size and languages. With `read_images`, also OCRs the images, 10 at a time. |
| `get_project_structure` | Shows the folder and file tree. |

Build and dependency folders such as `.git`, `node_modules` and `target` are skipped by the scan.

---

## Install from the ZIP

### Windows: one double-click

1. Install [Claude Desktop](https://claude.ai/download).
2. On GitHub, click **Code → Download ZIP** and extract it.
3. Double-click `install.bat`.

It installs Java 21 and Tesseract if missing, offers Ollama for picture descriptions, asks which folder DevAssistant may read, and adds it to Claude Desktop. You need internet access and may be asked to approve the installers. If you use this, skip the manual steps below.

### Manual install

#### 1. Install the requirements

| Software | Needed for | Required? |
|---|---|---|
| [Java 21](https://adoptium.net/temurin/releases/?version=21) | Running the server | Yes |
| [Claude Desktop](https://claude.ai/download) | Using the tools | Yes, or another MCP client |
| [Tesseract OCR](https://tesseract-ocr.github.io/tessdoc/Installation.html) | Reading images and scanned pages | Only for OCR |
| [Ollama](https://ollama.com/) | Describing pictures with `read_image` | Optional |

Check that Java is on your PATH:

```bash
java -version
```

For picture descriptions, install Ollama and download the default model:

```bash
ollama pull moondream
```

#### 2. Download and extract

On GitHub, click **Code → Download ZIP**, then extract it.

#### 3. Add it to Claude Desktop

**Option A: the extension (easiest, Windows)**

1. Double-click `extension/extension.mcpb`, or drag it into Claude Desktop under **Settings → Extensions**.
2. Click **Install**.
3. Choose the **project folder** DevAssistant may read.
4. Restart Claude Desktop.

The extension expects Tesseract at `C:\Program Files\Tesseract-OCR\tesseract.exe`. If yours is elsewhere, or you use macOS or Linux, choose Option B.

**Option B: manual setup (any system)**

Move `extension/devassistant.jar` to a permanent location. In Claude Desktop, open **Settings → Developer → Edit Config** and add the `devassistant` entry inside `mcpServers`. Keep any servers you already have.

```json
{
  "mcpServers": {
    "devassistant": {
      "command": "java",
      "args": ["-jar", "C:\\Tools\\devassistant\\devassistant.jar"],
      "env": {
        "DEVASSISTANT_ALLOWED_ROOTS": "C:\\Users\\YOUR_USER\\Documents;C:\\Users\\YOUR_USER\\Projects",
        "DEVASSISTANT_TESSERACT": "C:\\Program Files\\Tesseract-OCR\\tesseract.exe"
      }
    }
  }
}
```

On macOS or Linux, use normal paths, separate folders with `:` instead of `;`, and point to your Tesseract (run `which tesseract`).

Restart Claude Desktop completely. Use only one of the two options, so the server is not added twice.

#### 4. Try it

Put a PDF in your allowed folder and ask:

> Show me the outline of `C:\Users\YOUR_USER\Documents\report.pdf`, then summarize the first section.

---

## Example prompts

- “Find every mention of *deadline* in this PDF.”
- “Read cells A1:D20 from the Sales sheet in this workbook.”
- “What text is in this screenshot?”
- “Scan my project folder and explain its structure.”
- “Read the text in the images inside this project.”
- “Create a project called UniLEARN and add a high-priority task: registration validation.”
- “Export the tasks of project 1 to Excel.”

---

## Projects and tasks

| Tool | What it does |
|---|---|
| `create_project` | Creates a project. |
| `list_projects` | Lists saved projects. |
| `create_task` | Adds a task with priority `LOW`, `MEDIUM` (default) or `HIGH`. |
| `list_tasks` | Lists tasks, filtered by project or status if you like. |
| `update_task_status` | Sets `TODO`, `IN_PROGRESS` or `DONE`. |
| `project_summary` | Counts tasks by status. |
| `export_tasks_to_excel` | Saves a formatted `.xlsx` with a status drop-down to your `Downloads` folder. Column headings are in Albanian. |

Data is stored in a local H2 database at `~/.devassistant/data/` (on Windows, `C:\Users\YOUR_USER\.devassistant\data\`).

---

## Settings

All settings are environment variables.

| Variable | Default | Purpose |
|---|---|---|
| `DEVASSISTANT_ALLOWED_ROOTS` | none | Folders the server may read. File tools do not work without it. |
| `DEVASSISTANT_TESSERACT` | `tesseract` | Path to the Tesseract program. |
| `DEVASSISTANT_OCR_LANG` | `eng` | OCR language, for example `sqi` or `eng+sqi`. The language data must be installed. |
| `DEVASSISTANT_VISION_MODEL` | `moondream` | Ollama model for picture descriptions. |
| `DEVASSISTANT_MAX_FILE_MB` | `25` | Largest document to open. |
| `DEVASSISTANT_MAX_CHARS` | `4000` | Text returned per reply when reading a section or range. |
| `DEVASSISTANT_DB_URL` | local H2 file | Database JDBC URL. |
| `DEVASSISTANT_DB_USER` | `sa` | Database user. |
| `DEVASSISTANT_DB_PASSWORD` | empty | Database password. |

## Privacy and security

- Files are processed on your computer. OCR uses local Tesseract, and descriptions use Ollama on `127.0.0.1`.
- **Extracted text is sent to your AI client.** If the client uses a cloud model, that text leaves your computer under the client’s data policy.
- File-reading tools only work inside the folders you allow. Allow as little as you need.

## Limits

- At most 10 pages per PDF and 10 pictures per Office file are OCR’d.
- Pictures inside legacy `.doc`, `.xls` and `.ppt` files are not read.
- PowerPoint tables are not extracted.
- Search matches keywords, not meaning.
- `read_image` cannot describe `.webp` files.

## Troubleshooting

| Problem | What to check |
|---|---|
| Server does not appear | `java -version` shows 21 or newer, the JAR path is right, Claude Desktop was fully restarted. |
| “Outside the allowed directories” | The file is inside a folder in `DEVASSISTANT_ALLOWED_ROOTS`. |
| “Tesseract not found” | Tesseract is installed and `DEVASSISTANT_TESSERACT` points to it. |
| “Vision model not reachable” | Ollama is running and the model is downloaded. |

---

## Build from source

Needs JDK 21 and Maven 3.9 or newer.

```bash
git clone https://github.com/verlind-hetemaj/devassistant-mcp-server.git
cd devassistant-mcp-server
mvn clean package
```

The JAR is created at `target/devassistant-mcp-server-1.0.0-all.jar`.

**Tech stack:** Java 21, Maven, official MCP Java SDK, Apache PDFBox, Apache POI, H2, JUnit 5, Tesseract OCR, Ollama.

## Contributing

Bug reports, suggestions and pull requests are welcome.

## License

[MIT](LICENSE)
